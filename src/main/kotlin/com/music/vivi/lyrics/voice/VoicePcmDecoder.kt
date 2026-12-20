/**
 * vivimusic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.music.vivi.lyrics.voice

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
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodifica una cancion que YA esta guardada en las cachés de audio a mono, 16 kHz, floats -1..1
 * (lo que pide el modelo de voz). Nunca baja nada de internet. Devuelve null si no esta completa
 * en cache, si es demasiado larga o si algo falla.
 * Es una copia adaptada de la lectura de LyricsAudioEnvelopeStore (que no se toca).
 */
@OptIn(UnstableApi::class)
object VoicePcmDecoder {
    const val TARGET_RATE = 16_000
    private const val MAX_SECONDS = 12 * 60
    private const val MAX_DECODE_NANOS = 180_000_000_000L // 3 minutos

    /** Bloquea el hilo: llamar desde un hilo de fondo. */
    fun decode(context: Context, mediaId: String, contentLength: Long): FloatArray? {
        if (contentLength <= 0L) return null
        val cache = findCompleteCache(context, mediaId, contentLength) ?: return null
        val factory = CacheDataSource.Factory()
            .setCache(cache)
            .setCacheWriteDataSinkFactory(null)
        val dataSource = CacheSource(factory, mediaId, contentLength)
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
            var down: Downsampler? = null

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
                        if (down == null) {
                            if (sampleRate <= 0 || channels <= 0) return null
                            down = Downsampler(sampleRate, channels, pcmFloat)
                        }
                        outBuffer.position(info.offset)
                        outBuffer.limit(info.offset + info.size)
                        if (!down.add(outBuffer)) return null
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
                    if (down != null) return null
                }
            }
            return down?.finish()
        } finally {
            try { codec?.stop() } catch (e: Exception) { /* ya estaba detenido */ }
            try { codec?.release() } catch (e: Exception) { /* nada que hacer */ }
            try { extractor.release() } catch (e: Exception) { /* nada que hacer */ }
            try { dataSource.close() } catch (e: Exception) { /* nada que hacer */ }
        }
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

    /** Pasa de cualquier frecuencia/canales a mono 16 kHz promediando (filtro de caja) cada tramo. */
    private class Downsampler(
        sampleRate: Int,
        private val channels: Int,
        private val pcmFloat: Boolean,
    ) {
        private val ratio = sampleRate.toDouble() / TARGET_RATE
        private val maxOut = MAX_SECONDS * TARGET_RATE
        private var out = FloatArray(TARGET_RATE * 60)
        private var count = 0
        private var srcIndex = 0L
        private var nextEdge = ratio
        private var acc = 0.0
        private var n = 0

        fun add(buffer: ByteBuffer): Boolean {
            buffer.order(ByteOrder.nativeOrder())
            if (pcmFloat) {
                val floats = buffer.asFloatBuffer()
                while (floats.remaining() >= channels) {
                    var sum = 0.0
                    for (c in 0 until channels) sum += floats.get()
                    if (!feed(sum / channels)) return false
                }
            } else {
                val shorts = buffer.asShortBuffer()
                while (shorts.remaining() >= channels) {
                    var sum = 0.0
                    for (c in 0 until channels) sum += shorts.get() / 32768.0
                    if (!feed(sum / channels)) return false
                }
            }
            return true
        }

        private fun feed(x: Double): Boolean {
            acc += x
            n++
            srcIndex++
            if (srcIndex >= nextEdge) {
                if (count >= maxOut) return false
                if (count == out.size) out = out.copyOf(out.size * 2)
                out[count++] = (acc / n).toFloat().coerceIn(-1f, 1f)
                acc = 0.0
                n = 0
                nextEdge += ratio
            }
            return true
        }

        fun finish(): FloatArray? = if (count < TARGET_RATE) null else out.copyOf(count)
    }

    private class CacheSource(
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
                        .setUri(Uri.parse("voiceprobe://$key"))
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
}
