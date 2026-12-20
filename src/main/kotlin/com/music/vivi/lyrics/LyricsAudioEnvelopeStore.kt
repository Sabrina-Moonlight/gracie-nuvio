/**
 * vivimusic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.music.vivi.lyrics

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import com.music.vivi.di.AudioCacheEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Resultado de pedir la curva de volumen de una canción. */
sealed interface AudioEnvelopeLoad {
    data class Ready(val envelope: AudioEnvelope) : AudioEnvelopeLoad

    /** El audio todavía no está completo en la caché: conviene volver a preguntar más tarde. */
    data object NotReady : AudioEnvelopeLoad

    /** No se pudo leer ni decodificar este audio: no vale la pena insistir. */
    data object Failed : AudioEnvelopeLoad
}

/**
 * Saca de la caché de audio (la de descargas o la de canciones oídas) la curva de volumen de la
 * voz de una canción: decodifica el audio una sola vez y guarda el resultado en disco.
 * Nunca descarga nada de internet: si la canción no está completa en caché, devuelve NotReady.
 */
@OptIn(UnstableApi::class)
object LyricsAudioEnvelopeStore {
    private const val DIR = "lyrics_env"
    private const val MAX_FILES = 200
    private const val FRAME_SECONDS = 0.01
    private const val MAX_FRAMES = 20 * 60 * 100 // 20 minutos
    private const val MAX_DECODE_NANOS = 300_000_000_000L // 5 minutos (corre con prioridad baja)

    // Banda de la voz: se quita lo grave (bajo, bombo) y lo muy agudo (platillos)
    private const val HIGH_PASS_HZ = 250.0
    private const val LOW_PASS_HZ = 3000.0

    private val decodeMutex = Mutex()

    private class Memo(val length: Long, val envelope: AudioEnvelope)

    /** Las últimas 3 canciones leídas, en memoria (la actual, la anterior y la siguiente). */
    private val memos = object : LinkedHashMap<String, Memo>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Memo>?): Boolean = size > 3
    }

    /** La curva de una canción leída hace poco, si sigue en memoria. Instantáneo, sin tocar el disco. */
    fun peek(mediaId: String): AudioEnvelope? = synchronized(memos) { memos[mediaId]?.envelope }

    suspend fun load(context: Context, mediaId: String, contentLength: Long?): AudioEnvelopeLoad =
        withContext(Dispatchers.IO) {
            try {
                if (contentLength == null || contentLength <= 0L) return@withContext AudioEnvelopeLoad.NotReady

                val memo = synchronized(memos) { memos[mediaId] }
                if (memo != null && memo.length == contentLength) {
                    return@withContext AudioEnvelopeLoad.Ready(memo.envelope)
                }

                val dir = File(context.cacheDir, DIR)
                val name = safeName(mediaId)
                val envFile = File(dir, "$name.env")
                val failFile = File(dir, "$name.fail")

                if (envFile.isFile) {
                    val saved = AudioEnvelope.fromBytes(envFile.readBytes(), contentLength)
                    if (saved != null) {
                        remember(mediaId, contentLength, saved)
                        return@withContext AudioEnvelopeLoad.Ready(saved)
                    }
                }
                if (failFile.isFile && failFile.readText().trim() == contentLength.toString()) {
                    return@withContext AudioEnvelopeLoad.Failed
                }

                val cache = findCompleteCache(context, mediaId, contentLength)
                    ?: return@withContext AudioEnvelopeLoad.NotReady

                // Una sola canción se analiza a la vez. Si mientras esperaba turno otra llamada ya la
                // analizó (la precarga del reproductor y la pantalla de letras piden lo mismo), se reutiliza.
                var alreadyDone = false
                var alreadyFailed = false
                val envelope = decodeMutex.withLock {
                    val saved = if (envFile.isFile) AudioEnvelope.fromBytes(envFile.readBytes(), contentLength) else null
                    if (saved != null) {
                        alreadyDone = true
                        saved
                    } else if (failFile.isFile && failFile.readText().trim() == contentLength.toString()) {
                        alreadyFailed = true
                        null
                    } else {
                        decodeWithLowPriority(cache, mediaId, contentLength)
                    }
                }
                if (alreadyFailed) return@withContext AudioEnvelopeLoad.Failed
                dir.mkdirs()
                if (envelope == null) {
                    failFile.writeText(contentLength.toString())
                    return@withContext AudioEnvelopeLoad.Failed
                }
                if (!alreadyDone) {
                    envFile.writeBytes(envelope.toBytes(contentLength))
                    prune(dir)
                }
                remember(mediaId, contentLength, envelope)
                AudioEnvelopeLoad.Ready(envelope)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AudioEnvelopeLoad.Failed
            }
        }

    private fun remember(mediaId: String, contentLength: Long, envelope: AudioEnvelope) {
        synchronized(memos) { memos[mediaId] = Memo(contentLength, envelope) }
    }

    /** El análisis gasta procesador: va con prioridad baja para no molestar a la música ni a la pantalla. */
    private fun decodeWithLowPriority(cache: Cache, mediaId: String, length: Long): AudioEnvelope? {
        val tid = android.os.Process.myTid()
        val oldPriority = android.os.Process.getThreadPriority(tid)
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        val started = System.nanoTime()
        var result: AudioEnvelope? = null
        try {
            result = decode(cache, mediaId, length)
            return result
        } finally {
            android.os.Process.setThreadPriority(oldPriority)
            Timber.tag("LyricsEnv").d("análisis de %s: %d ms, ok=%s", mediaId, (System.nanoTime() - started) / 1_000_000L, result != null)
        }
    }

    private fun safeName(mediaId: String): String =
        mediaId.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }
            .joinToString("")
            .take(64)

    private fun prune(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES).forEach { it.delete() }
    }

    private fun findCompleteCache(context: Context, mediaId: String, length: Long): Cache? {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            AudioCacheEntryPoint::class.java,
        )
        val download = entryPoint.downloadCache()
        if (download.isCached(mediaId, 0, length)) return download
        val player = entryPoint.playerCache()
        if (player.isCached(mediaId, 0, length)) return player
        return null
    }

    /** Lee de la caché, sin escribir ni bajar nada, los bytes que pide MediaExtractor. */
    private class CacheMediaDataSource(
        private val factory: DataSource.Factory,
        private val key: String,
        private val length: Long,
    ) : MediaDataSource() {
        private var source: DataSource? = null
        private var nextPosition = -1L

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= length) return -1
            if (size == 0) return 0
            var current = source
            if (current == null || nextPosition != position) {
                current?.close()
                source = null
                val fresh = factory.createDataSource()
                fresh.open(
                    DataSpec.Builder()
                        .setUri(Uri.parse("lyricsenv://$key"))
                        .setKey(key)
                        .setPosition(position)
                        .setLength(length - position)
                        .build(),
                )
                source = fresh
                current = fresh
                nextPosition = position
            }
            val read = current.read(buffer, offset, size)
            if (read == C.RESULT_END_OF_INPUT) return -1
            nextPosition += read
            return read
        }

        override fun getSize(): Long = length

        override fun close() {
            try {
                source?.close()
            } finally {
                source = null
            }
        }
    }

    /** Decodifica el audio completo y devuelve su curva de volumen. Null si algo no se pudo. */
    private fun decode(cache: Cache, mediaId: String, length: Long): AudioEnvelope? {
        val factory = CacheDataSource.Factory()
            .setCache(cache)
            .setCacheWriteDataSinkFactory(null)
        val dataSource = CacheMediaDataSource(factory, mediaId, length)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(dataSource)
            var track = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    inputFormat = f
                    break
                }
            }
            val format = inputFormat ?: return null
            if (track < 0) return null
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0
            var pcmFloat = false
            var builder: EnvelopeBuilder? = null

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = System.nanoTime() + MAX_DECODE_NANOS
            while (!outputDone) {
                if (System.nanoTime() > deadline) return null
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuffer = decoder.getInputBuffer(inIndex)
                        val size = if (inBuffer != null) extractor.readSampleData(inBuffer, 0) else -1
                        if (size < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, 10_000)
                if (outIndex >= 0) {
                    val outBuffer = decoder.getOutputBuffer(outIndex)
                    if (outBuffer != null && info.size > 0) {
                        if (builder == null) {
                            if (sampleRate <= 0 || channels <= 0) return null
                            builder = EnvelopeBuilder(sampleRate, channels, pcmFloat, info.presentationTimeUs)
                        }
                        outBuffer.position(info.offset)
                        outBuffer.limit(info.offset + info.size)
                        if (!builder.add(outBuffer)) return null
                    }
                    decoder.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = decoder.outputFormat
                    if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        when (out.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            AudioFormat.ENCODING_PCM_16BIT -> pcmFloat = false
                            AudioFormat.ENCODING_PCM_FLOAT -> pcmFloat = true
                            else -> return null
                        }
                    }
                    // Si ya se estaba midiendo y cambió el formato, no se mezcla: se descarta
                    if (builder != null) return null
                }
            }
            return builder?.finish()
        } finally {
            try {
                codec?.stop()
            } catch (e: Exception) {
                // ya estaba detenido
            }
            try {
                codec?.release()
            } catch (e: Exception) {
                // nada que hacer
            }
            try {
                extractor.release()
            } catch (e: Exception) {
                // nada que hacer
            }
            try {
                dataSource.close()
            } catch (e: Exception) {
                // nada que hacer
            }
        }
    }

    /**
     * Va recibiendo audio decodificado (PCM) y calcula el volumen en la banda de la voz,
     * un valor cada 10 ms (decibelios respecto al máximo posible).
     */
    private class EnvelopeBuilder(
        sampleRate: Int,
        private val channels: Int,
        private val pcmFloat: Boolean,
        firstPtsUs: Long,
    ) {
        private val hop = sampleRate * FRAME_SECONDS
        private val aHigh = 1.0 / (1.0 + 2.0 * PI * HIGH_PASS_HZ / sampleRate)
        private val aLow = 1.0 - exp(-2.0 * PI * LOW_PASS_HZ / sampleRate)

        private var hp1x = 0.0
        private var hp1y = 0.0
        private var hp2x = 0.0
        private var hp2y = 0.0
        private var lp1 = 0.0
        private var lp2 = 0.0

        private var sumSquares = 0.0
        private var inFrame = 0
        private var totalSamples = 0L
        private var nextEdge = hop

        private var levels = FloatArray(8192)
        private var count = 0

        init {
            // Si el audio decodificado no empieza en el segundo 0, se rellena con silencio
            val pad = (firstPtsUs / 1_000_000.0 / FRAME_SECONDS).roundToInt()
            if (pad in 1..500) {
                repeat(pad) { push(-100f) }
            }
        }

        /** Procesa un bloque de PCM. Devuelve false si la canción es demasiado larga. */
        fun add(buffer: ByteBuffer): Boolean {
            buffer.order(ByteOrder.nativeOrder())
            if (pcmFloat) {
                val floats = buffer.asFloatBuffer()
                while (floats.remaining() >= channels) {
                    var sum = 0.0
                    for (c in 0 until channels) sum += floats.get() * 32768.0
                    sample(sum / channels)
                    if (count > MAX_FRAMES) return false
                }
            } else {
                val shorts = buffer.asShortBuffer()
                while (shorts.remaining() >= channels) {
                    var sum = 0.0
                    for (c in 0 until channels) sum += shorts.get().toDouble()
                    sample(sum / channels)
                    if (count > MAX_FRAMES) return false
                }
            }
            return true
        }

        private fun sample(x: Double) {
            val h1 = aHigh * (hp1y + x - hp1x)
            hp1x = x
            hp1y = h1
            val h2 = aHigh * (hp2y + h1 - hp2x)
            hp2x = h1
            hp2y = h2
            lp1 += aLow * (h2 - lp1)
            lp2 += aLow * (lp1 - lp2)
            sumSquares += lp2 * lp2
            inFrame++
            totalSamples++
            if (totalSamples >= nextEdge) {
                emit()
                nextEdge += hop
            }
        }

        private fun emit() {
            val rms = if (inFrame > 0) sqrt(sumSquares / inFrame) else 0.0
            val db = 20.0 * log10(rms / 32768.0 + 1e-6)
            push(db.toFloat().coerceIn(-100f, 0f))
            sumSquares = 0.0
            inFrame = 0
        }

        private fun push(value: Float) {
            if (count == levels.size) levels = levels.copyOf(levels.size * 2)
            levels[count++] = value
        }

        fun finish(): AudioEnvelope? {
            if (inFrame > hop / 2) emit()
            if (count < 100) return null // menos de 1 segundo de audio: no sirve
            return AudioEnvelope(FRAME_SECONDS, levels.copyOf(count))
        }
    }
}
