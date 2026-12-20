/**
 * vivimusic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.music.vivi.lyrics.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Estado del modelo de voz, tal como lo ve la pantalla de Ajustes. */
data class VoiceModelState(
    val downloaded: Boolean = false,
    val downloading: Boolean = false,
    /** 0f..1f mientras descarga. */
    val progress: Float = 0f,
    val error: String? = null,
    val testing: Boolean = false,
    /** Resultado de la ultima prueba: texto corto para mostrar. */
    val testResult: String? = null,
    val testOk: Boolean = false,
)

/**
 * Modelo de reconocimiento de voz (ingles, ~74 MB) guardado en el almacenamiento privado de la app.
 * Se baja solo cuando ella lo pide. Todavia no se usa para alinear letras (eso llega en v09/v10).
 * Codigo propio; solo se tomaron como guia los nombres y tamanos de archivos del modelo publico.
 */
object VoiceModel {
    const val ENCODER = "encoder.int8.onnx"
    const val DECODER = "decoder.int8.onnx"
    const val JOINER = "joiner.int8.onnx"
    const val TOKENS = "tokens.txt"
    const val DOWNLOAD_MB = 74

    private const val VERSION = "gigaspeech-2023-12-12"
    private const val BASE_URL =
        "https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-gigaspeech-2023-12-12/resolve/main/"

    /** Nombre local, nombre en el servidor y tamano exacto esperado en bytes. */
    private class Piece(val local: String, val remote: String, val size: Long)

    private val PIECES = listOf(
        Piece(ENCODER, "encoder-epoch-30-avg-1.int8.onnx", 72_850_738L),
        Piece(DECODER, "decoder-epoch-30-avg-1.int8.onnx", 540_688L),
        Piece(JOINER, "joiner-epoch-30-avg-1.int8.onnx", 259_417L),
        Piece(TOKENS, "tokens.txt", 5_020L),
    )
    private val TOTAL_BYTES = PIECES.sumOf { it.size }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(VoiceModelState())
    val state: StateFlow<VoiceModelState> = _state

    fun directory(context: Context): File =
        File(context.applicationContext.filesDir, "voice_model/$VERSION")

    fun isReady(context: Context): Boolean {
        val dir = directory(context)
        return PIECES.all { File(dir, it.local).length() == it.size }
    }

    /** Lee el disco y actualiza el estado. Llamar al abrir la pantalla. */
    fun refresh(context: Context) {
        val ready = isReady(context)
        _state.update { it.copy(downloaded = ready) }
    }

    fun download(context: Context) {
        val ctx = context.applicationContext
        if (downloadJob?.isActive == true) return
        if (isReady(ctx)) {
            refresh(ctx)
            return
        }
        _state.update {
            it.copy(downloading = true, progress = 0f, error = null, downloaded = false, testResult = null)
        }
        downloadJob = scope.launch {
            var failure: String? = null
            try {
                val dir = directory(ctx).apply { mkdirs() }
                var doneBytes = 0L
                for (piece in PIECES) {
                    val target = File(dir, piece.local)
                    if (target.length() != piece.size) {
                        failure = fetch(BASE_URL + piece.remote, target, piece.size) { bytes ->
                            _state.update { it.copy(progress = (doneBytes + bytes).toFloat() / TOTAL_BYTES) }
                        }
                        if (failure != null) break
                    }
                    doneBytes += piece.size
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                failure = "cancelled"
                throw e
            } catch (e: Exception) {
                Timber.w(e, "VoiceModel: descarga fallo")
                failure = e.message ?: e.javaClass.simpleName
            } finally {
                val ready = isReady(ctx)
                _state.update {
                    it.copy(
                        downloading = false,
                        progress = if (ready) 1f else 0f,
                        downloaded = ready,
                        // Una cancelacion hecha por ella no es un error que mostrar.
                        error = if (ready || failure == "cancelled") null else failure ?: "incomplete",
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    fun delete(context: Context) {
        val ctx = context.applicationContext
        if (downloadJob?.isActive == true) return
        directory(ctx).deleteRecursively()
        _state.update { VoiceModelState(downloaded = false) }
    }

    /**
     * Carga el modelo con la libreria sherpa y le pasa 1 segundo de silencio. No transcribe nada util:
     * solo confirma que la libreria nativa y los archivos funcionan en este telefono.
     */
    fun test(context: Context) {
        val ctx = context.applicationContext
        if (_state.value.testing || _state.value.downloading) return
        if (!isReady(ctx)) {
            _state.update { it.copy(testOk = false, testResult = "no_model") }
            return
        }
        _state.update { it.copy(testing = true, testResult = null) }
        scope.launch {
            var ok = false
            var text: String
            try {
                val t0 = System.nanoTime()
                val millis = withContext(Dispatchers.Default) {
                    val dir = directory(ctx)
                    val recognizer = OfflineRecognizer(
                        config = OfflineRecognizerConfig(
                            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                            modelConfig = OfflineModelConfig(
                                transducer = OfflineTransducerModelConfig(
                                    encoder = File(dir, ENCODER).absolutePath,
                                    decoder = File(dir, DECODER).absolutePath,
                                    joiner = File(dir, JOINER).absolutePath,
                                ),
                                tokens = File(dir, TOKENS).absolutePath,
                                numThreads = 2,
                                modelType = "transducer",
                            ),
                            decodingMethod = "greedy_search",
                        ),
                    )
                    try {
                        val loaded = (System.nanoTime() - t0) / 1_000_000
                        val stream = recognizer.createStream()
                        try {
                            stream.acceptWaveform(FloatArray(SAMPLE_RATE), SAMPLE_RATE)
                            recognizer.decode(stream)
                            recognizer.getResult(stream)
                        } finally {
                            stream.release()
                        }
                        val total = (System.nanoTime() - t0) / 1_000_000
                        "$loaded/$total"
                    } finally {
                        recognizer.release()
                    }
                }
                ok = true
                text = millis
            } catch (e: Throwable) {
                // Throwable: si falta la libreria nativa salta UnsatisfiedLinkError, que no es Exception.
                Timber.w(e, "VoiceModel: prueba fallo")
                text = e.message ?: e.javaClass.simpleName
            }
            _state.update { it.copy(testing = false, testOk = ok, testResult = text) }
        }
    }

    /** Devuelve null si todo salio bien; si no, un motivo corto. */
    private suspend fun fetch(url: String, target: File, expectedSize: Long, onBytes: (Long) -> Unit): String? {
        val partial = File(target.path + ".part")
        var connection: HttpURLConnection? = null
        return try {
            var current = URL(url)
            var redirects = 0
            while (true) {
                connection = (current.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                }
                val code = connection.responseCode
                if (code in 300..399 && redirects < 5) {
                    val location = connection.getHeaderField("Location") ?: return "HTTP $code"
                    connection.disconnect()
                    current = URL(current, location)
                    redirects++
                    continue
                }
                if (code != 200) return "HTTP $code"
                break
            }
            var written = 0L
            var lastReport = 0L
            connection!!.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (written - lastReport >= 512 * 1024) {
                            lastReport = written
                            onBytes(written)
                        }
                    }
                }
            }
            if (partial.length() != expectedSize) {
                val got = partial.length()
                partial.delete()
                return "size $got != $expectedSize"
            }
            if (!partial.renameTo(target)) return "could not save file"
            null
        } finally {
            connection?.disconnect()
            if (partial.exists()) partial.delete()
        }
    }

    private const val SAMPLE_RATE = 16_000
}
