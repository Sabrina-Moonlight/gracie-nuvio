@file:OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)

package com.gracie.app.features.downloads

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.gracie.app.features.p2p.P2pStreamingEngine
import com.gracie.app.features.p2p.buildP2pMagnetUri
import com.nuvio.engine.NuvioEngine
import com.nuvio.engine.NuvioStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

internal val downloadHttpClient = OkHttpClient.Builder()
    .connectTimeout(60, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

private val CONTENT_RANGE_REGEX = Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)")

internal class DownloadHttpException(val statusCode: Int) : IOException("Download failed: HTTP $statusCode")

internal suspend fun transferAndroidDownload(
    item: DownloadItem,
    directory: File,
    validator: String?,
    client: OkHttpClient = downloadHttpClient,
    onHeaders: (totalBytes: Long?, validator: String?) -> Unit,
    onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
): File = coroutineScope {
    val activeCall = AtomicReference<Call?>()
    val transfer = async(Dispatchers.IO) {
        try {
            require(File(item.fileName).name == item.fileName && item.fileName.isNotBlank())
            check(directory.isDirectory || directory.mkdirs()) { "Cannot create downloads directory" }
            val partial = File(directory, "${item.fileName}.part")
            var offset = partial.takeIf(File::isFile)?.length() ?: 0L
            var restarted = false

            while (true) {
                ensureActive()
                val request = Request.Builder().url(item.sourceUrl).apply {
                    item.sourceHeaders.forEach { (key, value) ->
                        if (!key.equals("Range", true) && !key.equals("If-Range", true) &&
                            !key.equals("Accept-Encoding", true)) header(key, value)
                    }
                    header("Accept-Encoding", "identity")
                    if (offset > 0L) {
                        header("Range", "bytes=$offset-")
                        validator?.let { header("If-Range", it) }
                    }
                }.build()
                val call = client.newCall(request)
                activeCall.set(call)
                ensureActive()
                call.execute().use { response ->
                    if (response.code == 416 && offset > 0L && !restarted) {
                        // Gracie: si el servidor dice que el archivo mide justo lo ya bajado, está completo.
                        if (response.header("Content-Range")?.trim() == "bytes */$offset") {
                            onHeaders(offset, validator)
                            onProgress(offset, offset)
                            return@async partial
                        }
                        offset = 0L
                        restarted = true
                        return@use
                    }
                    if (!response.isSuccessful) throw DownloadHttpException(response.code)
                    val range = response.header("Content-Range")?.let(::parseDownloadContentRange)
                    val resumed = response.code == 206
                    if (resumed && (range == null || range.first != offset)) {
                        throw IOException("Server returned an invalid download range")
                    }
                    val startingBytes = if (resumed) offset else 0L
                    val body = response.body ?: throw IOException("Download response is empty")
                    val contentLength = body.contentLength().takeIf { it >= 0L }
                    val totalBytes = range?.second ?: contentLength?.let { startingBytes + it }
                    val responseValidator = response.header("ETag")?.takeUnless { it.startsWith("W/") }
                        ?: response.header("Last-Modified")
                    onHeaders(totalBytes, responseValidator)
                    var downloaded = startingBytes
                    onProgress(downloaded, totalBytes)
                    body.byteStream().use { input ->
                        FileOutputStream(partial, resumed && offset > 0L).use { output ->
                            val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                            while (true) {
                                ensureActive()
                                val size = input.read(buffer)
                                if (size == -1) break
                                output.write(buffer, 0, size)
                                downloaded += size
                                onProgress(downloaded, totalBytes)
                            }
                            output.fd.sync()
                        }
                    }
                    ensureActive()
                    if (totalBytes != null && downloaded != totalBytes) {
                        throw IOException("Download ended before all bytes were received")
                    }
                    return@async partial
                }
            }
            @Suppress("UNREACHABLE_CODE")
            partial
        } catch (error: Exception) {
            // Closing a cancelled HTTP call throws IOException from its blocking read.
            ensureActive()
            throw error
        }
    }
    try {
        transfer.await()
    } finally {
        activeCall.get()?.cancel()
    }
}

internal fun parseDownloadContentRange(value: String): Pair<Long, Long?>? {
    val match = CONTENT_RANGE_REGEX.matchEntire(value.trim()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val total = match.groupValues[3].toLongOrNull()
    if (end < start || (total != null && end >= total)) return null
    return start to total
}

private const val TAG = "NuvioDownloadP2P"
private const val DOWNLOAD_BUFFER_BYTES = 256 * 1024
private const val P2P_DOWNLOAD_STALL_TIMEOUT_MS = 4 * 60 * 1_000L
// Gracie: si no llegan datos en este tiempo, se reconecta (y cada 2 veces se pide un stream nuevo).
private const val P2P_DOWNLOAD_RECONNECT_AFTER_MS = 45_000L
private const val P2P_DOWNLOAD_MAX_RECONNECTS = 12

/**
 * Downloads a torrent through the shared download engine ([P2pDownloadEngineHost]), which is
 * separate from the playback engine and stays warm between consecutive downloads.
 *
 * Always uses the Fast torrent profile. Upload follows the user's P2P setting (as in streaming).
 * Downloads run one at a time; each step that waits for peers has a time limit so a dead
 * torrent fails (and is retried) instead of blocking the whole queue at 0 B.
 */
internal suspend fun transferAndroidP2pDownload(
    context: Context,
    item: DownloadItem,
    directory: File,
    onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
): File = withContext(Dispatchers.IO) {
    val infoHash = item.p2pInfoHash?.trim()?.takeIf { it.isNotBlank() }
        ?: throw IOException("Missing torrent info hash for P2P download")
    require(File(item.fileName).name == item.fileName && item.fileName.isNotBlank())
    check(directory.isDirectory || directory.mkdirs()) { "Cannot create downloads directory" }
    P2pDownloadEngineHost.run(context) { engine ->
        transferAndroidP2pDownloadOnEngine(engine, item, directory, infoHash, onProgress)
    }
}

private suspend fun prepareDownloadStream(
    engine: NuvioEngine,
    torrentId: String,
    item: DownloadItem,
): NuvioStream = withTimeoutOrNull(P2P_PREPARE_STREAM_TIMEOUT_MS) {
    engine.prepareStream(
        torrentId = torrentId,
        fileIndex = item.p2pFileIdx,
        filenameHint = item.p2pFilenameHint,
    )
} ?: throw IOException("Timed out preparing the torrent file (no peers found)")

private suspend fun transferAndroidP2pDownloadOnEngine(
    engine: NuvioEngine,
    item: DownloadItem,
    directory: File,
    infoHash: String,
    onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
): File = withContext(Dispatchers.IO) {
    val startedAtMs = SystemClock.elapsedRealtime()
    var streamId: String? = null
    try {
        // Igual que el streaming: se añaden los trackers por defecto, si no casi no hay peers.
        val magnet = buildP2pMagnetUri(
            infoHash,
            (P2pStreamingEngine.DEFAULT_TRACKERS + item.p2pTrackers).distinct(),
        )
        Log.i(TAG, "download=${item.id} metadata begin hash=${infoHash.take(12)} fileIdx=${item.p2pFileIdx ?: -1}")
        val torrentId = P2pDownloadEngineHost.ensureTorrent(engine, infoHash, magnet)
        ensureActive()
        Log.i(TAG, "download=${item.id} metadata ready elapsedMs=${SystemClock.elapsedRealtime() - startedAtMs}")

        val stream = prepareDownloadStream(engine, torrentId, item)
        streamId = stream.id
        var localUrl = stream.url
        Log.i(
            TAG,
            "download=${item.id} stream ready elapsedMs=${SystemClock.elapsedRealtime() - startedAtMs} " +
                "selectedFile=${stream.fileIndex} fileBytes=${stream.fileSize}",
        )

        // El motor es de streaming: solo descarga lo que alguien lee. Por eso se lee el archivo
        // desde el principio y se guarda mientras llega (si solo se esperara, se frena a medias).
        val knownTotal: Long? = stream.fileSize.takeIf { it > 0L }
        val partial = File(directory, "${item.fileName}.part")
        val client = downloadHttpClient.newBuilder()
            .readTimeout(P2P_DOWNLOAD_STALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
        // Si ya hay una parte descargada, se pide solo el resto (no se empieza de cero).
        var offset = if (partial.isFile) partial.length() else 0L
        if (knownTotal != null && offset > knownTotal) { partial.delete(); offset = 0L }
        if (knownTotal != null && offset == knownTotal) {
            onProgress(offset, knownTotal)
            return@withContext partial
        }
        var restarted = false
        var call = client.newCall(
            Request.Builder().url(localUrl).header("Accept-Encoding", "identity")
                .apply { if (offset > 0L) header("Range", "bytes=$offset-") }.build(),
        )
        // Si se pausa o cancela, se corta la lectura bloqueada al momento.
        val cancelHook = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion(onCancelling = true) { call.cancel() }
        val lastDataAt = AtomicLong(System.currentTimeMillis())
        val copiedSoFar = AtomicLong(offset)
        val stalled = AtomicBoolean(false)
        var reconnects = 0
        val watchdog = launch {
            while (isActive) {
                delay(5_000L)
                val stats = engine.stats.value
                Log.i(
                    TAG,
                    "download=${item.id} copied=${copiedSoFar.get()} peers=${stats.connectedPeers} " +
                        "seeds=${stats.connectedSeeds} downBps=${stats.downloadRateBytesPerSecond} " +
                        "idleMs=${System.currentTimeMillis() - lastDataAt.get()}",
                )
                if (System.currentTimeMillis() - lastDataAt.get() > P2P_DOWNLOAD_RECONNECT_AFTER_MS) {
                    stalled.set(true)
                    call.cancel()
                    lastDataAt.set(System.currentTimeMillis())
                }
            }
        }
        try {
            while (true) {
                var retryFromZero = false
                try {
                ensureActive()
                call.execute().use { response ->
                    if (response.code == 416 && offset > 0L && !restarted) {
                        retryFromZero = true
                        return@use
                    }
                    if (!response.isSuccessful) {
                        throw IOException("Could not read torrent file (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IOException("Empty torrent payload")
                    val range = response.header("Content-Range")?.let(::parseDownloadContentRange)
                    val resumed = response.code == 206 && range != null && range.first == offset
                    if (response.code == 206 && !resumed) {
                        throw IOException("Torrent returned an invalid range")
                    }
                    val startingBytes = if (resumed) offset else 0L
                    val contentLength = body.contentLength().takeIf { it >= 0L }
                    val total = knownTotal ?: range?.second ?: contentLength?.let { startingBytes + it }
                    var copied = startingBytes
                    copiedSoFar.set(copied)
                    onProgress(copied, total)
                    body.byteStream().use { input ->
                        FileOutputStream(partial, resumed).use { output ->
                            val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                            var loggedFirstData = false
                            while (true) {
                                ensureActive()
                                val size = input.read(buffer)
                                if (size == -1) break
                                output.write(buffer, 0, size)
                                copied += size
                                copiedSoFar.set(copied)
                                lastDataAt.set(System.currentTimeMillis())
                                reconnects = 0
                                if (!loggedFirstData) {
                                    loggedFirstData = true
                                    Log.i(
                                        TAG,
                                        "download=${item.id} first data elapsedMs=${SystemClock.elapsedRealtime() - startedAtMs}",
                                    )
                                }
                                onProgress(copied, total)
                            }
                            output.fd.sync()
                        }
                    }
                    val expected = total ?: contentLength?.let { startingBytes + it }
                    if (expected != null && copied != expected) {
                        throw IOException("Torrent download ended before all bytes were received")
                    }
                }
                } catch (error: IOException) {
                    ensureActive()
                    if (!stalled.get()) throw error
                    stalled.set(false)
                    reconnects++
                    Log.w(TAG, "download=${item.id} stalled, reconnect #$reconnects")
                    if (reconnects > P2P_DOWNLOAD_MAX_RECONNECTS) {
                        throw IOException("Torrent download stalled", error)
                    }
                    if (reconnects % 2 == 0) {
                        streamId?.let { id -> runCatching { engine.stopStream(id) } }
                        val fresh = prepareDownloadStream(engine, torrentId, item)
                        streamId = fresh.id
                        localUrl = fresh.url
                    }
                    offset = if (partial.isFile) partial.length() else 0L
                    lastDataAt.set(System.currentTimeMillis())
                    call = client.newCall(
                        Request.Builder().url(localUrl).header("Accept-Encoding", "identity")
                            .apply { if (offset > 0L) header("Range", "bytes=$offset-") }.build(),
                    )
                    continue
                }
                if (!retryFromZero) break
                restarted = true
                offset = 0L
                partial.delete()
                call = client.newCall(
                    Request.Builder().url(localUrl).header("Accept-Encoding", "identity").build(),
                )
            }
        } finally {
            watchdog.cancel()
            cancelHook?.dispose()
        }
        Log.i(TAG, "download=${item.id} finished bytes=${copiedSoFar.get()} elapsedMs=${SystemClock.elapsedRealtime() - startedAtMs}")
        partial
    } catch (error: Exception) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        throw IOException(error.message ?: "Torrent download failed", error)
    } finally {
        // El motor se queda vivo para la siguiente descarga: solo se cierra la lectura de este archivo.
        withContext(NonCancellable) {
            streamId?.let { id -> runCatching { engine.stopStream(id) } }
        }
    }
}
