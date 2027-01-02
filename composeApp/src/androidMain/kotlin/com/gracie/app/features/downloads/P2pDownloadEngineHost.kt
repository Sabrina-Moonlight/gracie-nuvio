package com.gracie.app.features.downloads

import android.content.Context
import android.util.Log
import com.gracie.app.features.p2p.P2pSettingsRepository
import com.gracie.app.features.p2p.canonicalP2pInfoHash
import com.nuvio.engine.NuvioEngine
import com.nuvio.engine.NuvioEngineConfig
import com.nuvio.engine.NuvioTorrentProfile
import com.nuvio.engine.NuvioUploadMode
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "NuvioDownloadP2P"

// Gracie: el motor se queda vivo este tiempo despues de la ultima descarga. Asi el siguiente
// capitulo (o la siguiente temporada) no arranca el motor en frio: DHT, peers y metadatos
// se reutilizan, igual que en el streaming.
private const val ENGINE_IDLE_SHUTDOWN_MS = 90_000L

// Gracie: antes no habia limite; un torrent sin peers dejaba la descarga en 0 B para siempre
// y bloqueaba todas las demas. Ahora falla (y se reintenta) en lugar de colgarse.
internal const val P2P_METADATA_TIMEOUT_MS = 90_000L
internal const val P2P_PREPARE_STREAM_TIMEOUT_MS = 90_000L

private const val MIN_DISK_CACHE_BYTES = 2L * 1024L * 1024L * 1024L

/**
 * One long-lived [NuvioEngine] dedicated to downloads (separate from the playback engine).
 *
 * Downloads run one at a time through [run] (the mutex is the queue). Between downloads the
 * engine stays alive for [ENGINE_IDLE_SHUTDOWN_MS] so consecutive episodes start fast. If a
 * download fails (not when it is paused or cancelled) the engine is discarded so the retry
 * starts from a clean one.
 */
internal object P2pDownloadEngineHost {
    private data class ConfigKey(
        val uploadEnabled: Boolean,
        val diskCacheBytes: Long,
    )

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: NuvioEngine? = null
    private var configKey: ConfigKey? = null
    private var idleJob: Job? = null
    private val knownTorrentIds = mutableSetOf<String>()

    suspend fun <T> run(context: Context, block: suspend (NuvioEngine) -> T): T = mutex.withLock {
        idleJob?.cancel()
        idleJob = null
        val active = ensureEngineLocked(context.applicationContext)
        try {
            block(active)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            Log.w(TAG, "download failed, discarding engine: ${error.message}")
            shutdownLocked()
            throw error
        } finally {
            if (engine != null) scheduleIdleShutdownLocked()
        }
    }

    /**
     * Adds the torrent to the engine (or reuses it if the previous download was the same
     * torrent, e.g. another episode of the same season pack). Must be called inside [run].
     */
    suspend fun ensureTorrent(active: NuvioEngine, infoHash: String, magnetUri: String): String {
        val canonical = canonicalP2pInfoHash(infoHash)
        // A different torrent than before: drop the old ones so they stop using peers/bandwidth.
        knownTorrentIds.filter { it != canonical }.forEach { old ->
            runCatching { active.removeTorrent(old) }
            knownTorrentIds.remove(old)
        }
        if (canonical in knownTorrentIds) return canonical
        val id = withTimeoutOrNull(P2P_METADATA_TIMEOUT_MS) { active.addMagnet(magnetUri) }
            ?: throw IOException("Timed out waiting for the torrent metadata (no peers found)")
        knownTorrentIds += id
        return id
    }

    private suspend fun ensureEngineLocked(context: Context): NuvioEngine {
        P2pSettingsRepository.ensureLoaded()
        val settings = P2pSettingsRepository.uiState.value
        val key = ConfigKey(
            uploadEnabled = settings.enableUpload,
            diskCacheBytes = settings.cacheSize.bytes.coerceAtLeast(MIN_DISK_CACHE_BYTES),
        )
        engine?.takeIf { configKey == key }?.let { return it }
        shutdownLocked()

        val stateDirectory = File(context.noBackupFilesDir, "nuvio-engine-downloads/state")
        val cacheDirectory = File(context.cacheDir, "nuvio-engine-downloads")
        check(stateDirectory.mkdirs() || stateDirectory.isDirectory) {
            "Could not create the download torrent state directory"
        }
        check(cacheDirectory.mkdirs() || cacheDirectory.isDirectory) {
            "Could not create the download torrent cache directory"
        }
        Log.i(TAG, "engine create upload=${key.uploadEnabled} diskCacheBytes=${key.diskCacheBytes}")
        val created = withContext(Dispatchers.IO) {
            NuvioEngine.create(
                NuvioEngineConfig(
                    dataDirectory = stateDirectory,
                    cacheDirectory = cacheDirectory,
                    memoryCacheCapacityBytes = 64L * 1024L * 1024L,
                    diskCacheCapacityBytes = key.diskCacheBytes,
                    torrentProfile = NuvioTorrentProfile.Fast,
                    // Igual que el streaming: sigue el ajuste del usuario. Sin subir, los peers dan poca velocidad.
                    uploadMode = if (key.uploadEnabled) NuvioUploadMode.Unlimited else NuvioUploadMode.Disabled,
                    streamInactivityTimeoutMilliseconds = 0,
                ),
            )
        }
        engine = created
        configKey = key
        return created
    }

    private suspend fun shutdownLocked() {
        val target = engine ?: return
        engine = null
        configKey = null
        knownTorrentIds.clear()
        withContext(NonCancellable) {
            runCatching { target.shutdown() }
            runCatching { target.close() }
        }
        Log.i(TAG, "engine shut down")
    }

    /**
     * Gracie: borra de verdad lo que el motor de descargas guardo en disco (piezas del torrent y su
     * estado). Antes, al borrar una descarga el archivo se iba pero la cache del torrent seguia: al
     * volver a descargar salia "instantaneo" y el espacio no se liberaba. Espera su turno en la cola
     * del motor, lo apaga y borra sus dos carpetas (la proxima descarga lo crea limpio).
     */
    fun clearDiskCache(context: Context) {
        val app = context.applicationContext
        scope.launch {
            mutex.withLock {
                idleJob?.cancel()
                idleJob = null
                shutdownLocked()
                runCatching { File(app.cacheDir, "nuvio-engine-downloads").deleteRecursively() }
                runCatching { File(app.noBackupFilesDir, "nuvio-engine-downloads").deleteRecursively() }
                Log.i(TAG, "download engine disk cache cleared")
            }
        }
    }

    private fun scheduleIdleShutdownLocked() {
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(ENGINE_IDLE_SHUTDOWN_MS)
            mutex.withLock { shutdownLocked() }
        }
    }
}
