/**
 * vivimusic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.music.vivi.lyrics.voice

import android.content.Context
import android.os.Process
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.music.vivi.db.entities.LyricsEntity
import com.music.vivi.lyrics.LyricsUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

data class VoiceProbeState(
    val running: Boolean = false,
    val stage: String = "",
    val report: String? = null,
)

/** Una palabra con su inicio en segundos. */
data class TimedWord(val text: String, val start: Double)

/**
 * Prueba (v09): escucha la cancion guardada con el modelo de voz y la compara con los tiempos de la
 * letra. NO guarda nada ni cambia las letras: solo produce un informe de texto para decidir si el
 * camino sirve. Corre en un hilo de prioridad baja.
 */
object VoiceProbe {
    private const val CHUNK_SECONDS = 20
    private const val MAX_LCS_WORDS = 1500

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(
            {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                r.run()
            },
            "VoiceProbe",
        ).apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var job: Job? = null

    private val _state = MutableStateFlow(VoiceProbeState())
    val state: StateFlow<VoiceProbeState> = _state

    fun cancel() {
        job?.cancel()
    }

    fun run(context: Context, mediaId: String, title: String, contentLength: Long?, lyricsText: String?) {
        val ctx = context.applicationContext
        if (job?.isActive == true) return
        _state.value = VoiceProbeState(running = true, stage = "Leyendo el audio…")
        job = scope.launch {
            val report = try {
                build(ctx, mediaId, title, contentLength, lyricsText)
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.value = VoiceProbeState(running = false, report = "Cancelado.")
                throw e
            } catch (e: Throwable) {
                Timber.w(e, "VoiceProbe fallo")
                "La prueba falló: ${e.message ?: e.javaClass.simpleName}"
            }
            _state.value = VoiceProbeState(running = false, report = report)
        }
    }

    private fun stage(text: String) = _state.update { it.copy(stage = text) }

    private fun CoroutineScope.build(
        ctx: Context,
        mediaId: String,
        title: String,
        contentLength: Long?,
        lyricsText: String?,
    ): String {
        if (!VoiceModel.isReady(ctx)) return "Primero descarga el modelo."
        if (contentLength == null || contentLength <= 0L) {
            return "No hay una canción sonando (o no se conoce su tamaño)."
        }
        val t0 = System.nanoTime()
        val samples = VoicePcmDecoder.decode(ctx, mediaId, contentLength)
            ?: return "La canción no está completa en la caché de audio (descárgala o escúchala entera), es demasiado larga o no se pudo leer."
        ensureActive()
        val decodeMs = (System.nanoTime() - t0) / 1_000_000
        val seconds = samples.size.toDouble() / VoicePcmDecoder.TARGET_RATE

        val dir = VoiceModel.directory(ctx)
        val tLoad = System.nanoTime()
        val recognizer = OfflineRecognizer(
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = VoicePcmDecoder.TARGET_RATE, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = File(dir, VoiceModel.ENCODER).absolutePath,
                        decoder = File(dir, VoiceModel.DECODER).absolutePath,
                        joiner = File(dir, VoiceModel.JOINER).absolutePath,
                    ),
                    tokens = File(dir, VoiceModel.TOKENS).absolutePath,
                    numThreads = 2,
                    modelType = "transducer",
                ),
                decodingMethod = "greedy_search",
            ),
        )
        val loadMs = (System.nanoTime() - tLoad) / 1_000_000
        val heard = ArrayList<TimedWord>()
        val tListen = System.nanoTime()
        try {
            val chunk = CHUNK_SECONDS * VoicePcmDecoder.TARGET_RATE
            var pos = 0
            while (pos < samples.size) {
                ensureActive()
                val end = minOf(samples.size, pos + chunk)
                if (end - pos >= VoicePcmDecoder.TARGET_RATE / 4) {
                    stage("Escuchando… ${(pos * 100L / samples.size)}%")
                    val offset = pos.toDouble() / VoicePcmDecoder.TARGET_RATE
                    val stream = recognizer.createStream()
                    try {
                        stream.acceptWaveform(samples.copyOfRange(pos, end), VoicePcmDecoder.TARGET_RATE)
                        recognizer.decode(stream)
                        val result = recognizer.getResult(stream)
                        heard += mergeTokens(result.tokens, result.timestamps, offset)
                    } finally {
                        stream.release()
                    }
                }
                pos = end
            }
        } finally {
            recognizer.release()
        }
        val listenMs = (System.nanoTime() - tListen) / 1_000_000
        stage("Comparando con la letra…")

        val lyricWords = providerWords(lyricsText)
        return report(title, seconds, decodeMs, loadMs, listenMs, heard, lyricWords)
    }

    /** Las piezas que empiezan con «▁» abren palabra; el tiempo de la palabra es el de su primera pieza. */
    internal fun mergeTokens(tokens: Array<String>, timestamps: FloatArray, offset: Double): List<TimedWord> {
        val words = ArrayList<TimedWord>()
        val current = StringBuilder()
        var start = 0.0
        for (i in tokens.indices) {
            val token = tokens[i]
            val startsWord = token.startsWith('▁') || token.startsWith(' ') || current.isEmpty()
            if (startsWord) {
                if (current.isNotEmpty()) words += TimedWord(current.toString(), start)
                current.setLength(0)
                start = offset + timestamps.getOrElse(i) { 0f }.toDouble()
            }
            current.append(token.trimStart('▁', ' '))
        }
        if (current.isNotEmpty()) words += TimedWord(current.toString(), start)
        return words
    }

    /** Palabras de la letra con su inicio, o lista vacia si la letra no trae tiempo por palabra. */
    internal fun providerWords(lyricsText: String?): List<TimedWord> {
        if (lyricsText.isNullOrBlank() || lyricsText == LyricsEntity.LYRICS_NOT_FOUND) return emptyList()
        val entries = try {
            LyricsUtils.parseLyrics(lyricsText)
        } catch (e: Exception) {
            return emptyList()
        }
        val result = ArrayList<TimedWord>()
        for (entry in entries) {
            val words = entry.words ?: continue
            // Las sílabas de una misma palabra no llevan espacio al final: se unen.
            val text = StringBuilder()
            var start = 0.0
            for (w in words) {
                if (text.isEmpty()) start = w.startTime
                text.append(w.text)
                if (w.hasTrailingSpace) {
                    if (text.isNotBlank()) result += TimedWord(text.toString().trim(), start)
                    text.setLength(0)
                }
            }
            if (text.isNotBlank()) result += TimedWord(text.toString().trim(), start)
        }
        return result
    }

    internal fun norm(s: String): String = s.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }

    /** Pares (indice oido, indice letra) de la subsecuencia comun mas larga de palabras iguales. */
    internal fun match(heard: List<String>, lyrics: List<String>): List<Pair<Int, Int>> {
        val n = heard.size
        val m = lyrics.size
        if (n == 0 || m == 0) return emptyList()
        val w = m + 1
        val dp = IntArray((n + 1) * w)
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i * w + j] = if (heard[i] == lyrics[j]) {
                    dp[(i + 1) * w + j + 1] + 1
                } else {
                    maxOf(dp[(i + 1) * w + j], dp[i * w + j + 1])
                }
            }
        }
        val pairs = ArrayList<Pair<Int, Int>>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            if (heard[i] == lyrics[j]) {
                pairs += i to j
                i++
                j++
            } else if (dp[(i + 1) * w + j] >= dp[i * w + j + 1]) {
                i++
            } else {
                j++
            }
        }
        return pairs
    }

    private fun f(x: Double) = String.format(Locale.US, "%.2f", x)

    private fun report(
        title: String,
        seconds: Double,
        decodeMs: Long,
        loadMs: Long,
        listenMs: Long,
        heard: List<TimedWord>,
        lyricWords: List<TimedWord>,
    ): String {
        val sb = StringBuilder()
        sb.appendLine(title)
        sb.appendLine("Duración: ${f(seconds)} s")
        sb.appendLine("Tiempos: leer audio ${decodeMs} ms, cargar modelo ${loadMs} ms, escuchar ${listenMs} ms")
        if (seconds > 0) sb.appendLine("Escuchar tardó ${f(listenMs / 1000.0 / seconds)} veces la duración de la canción")
        sb.appendLine("Palabras oídas: ${heard.size}")
        if (lyricWords.isEmpty()) {
            sb.appendLine("La letra de esta canción no trae tiempo por palabra (o no hay letra): no se puede comparar.")
            sb.appendLine()
            sb.appendLine("Lo que oyó:")
            sb.appendLine(heard.take(80).joinToString(" ") { it.text.lowercase() })
            return sb.toString().trimEnd()
        }
        sb.appendLine("Palabras en la letra: ${lyricWords.size}")
        val h = heard.take(MAX_LCS_WORDS)
        val l = lyricWords.take(MAX_LCS_WORDS)
        val pairs = match(h.map { norm(it.text) }, l.map { norm(it.text) })
            .filter { norm(h[it.first].text).isNotEmpty() }
        sb.appendLine("Coinciden (mismas palabras en orden): ${pairs.size} (${pairs.size * 100 / maxOf(1, l.size)}% de la letra)")
        if (pairs.size < 5) {
            sb.appendLine("Casi no coincide: el modelo oye poco con esta música (o la letra no es en inglés).")
            sb.appendLine()
            sb.appendLine("Lo que oyó:")
            sb.appendLine(heard.take(80).joinToString(" ") { it.text.lowercase() })
            return sb.toString().trimEnd()
        }
        val diffs = pairs.map { h[it.first].start - l[it.second].start }
        val sorted = diffs.sorted()
        val median = sorted[sorted.size / 2]
        val dev = diffs.map { abs(it - median) }.sorted()
        sb.appendLine("Desfase típico (oído − letra): ${f(median)} s")
        sb.appendLine("Error típico tras quitar el desfase: ${f(dev[dev.size / 2])} s; el 90% de las palabras está dentro de ${f(dev[(dev.size * 9) / 10])} s")
        sb.appendLine()
        sb.appendLine("palabra | oído | letra | dif")
        for ((i, j) in pairs.take(60)) {
            sb.appendLine("${l[j].text} | ${f(h[i].start)} | ${f(l[j].start)} | ${f(h[i].start - l[j].start)}")
        }
        if (pairs.size > 60) sb.appendLine("… (${pairs.size - 60} más)")
        return sb.toString().trimEnd()
    }
}
