package com.gracie.app.features.tracking

import co.touchlab.kermit.Logger
import com.gracie.app.features.mdblist.MdbListApiException
import com.gracie.app.features.profiles.ProfileRepository
import com.gracie.app.features.simkl.SimklApiException
import com.gracie.app.features.watchprogress.WatchProgressStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** El seguimiento no se pudo contactar (sin internet o servidor caído): se puede reintentar. */
class TrackingSendUnavailableException(message: String) : Exception(message)

@Serializable
internal data class PendingScrobble(
    val providerId: String,
    val action: TrackingScrobbleAction,
    val event: TrackingScrobbleEvent,
    val savedAtMs: Long,
)

@Serializable
internal data class PendingScrobbleList(val items: List<PendingScrobble> = emptyList())

/**
 * Pausas y salidas pendientes de llegar a Trakt/Simkl/MDBList. Cada una se anota en el teléfono antes
 * de enviarla (una por video y seguimiento, la más nueva) y se borra al llegar. Lo que no sale por
 * falta de conexión se reintenta cada minuto, al volver a la app y tras el siguiente aviso.
 */
internal object PendingScrobbleQueue {
    private const val RETRY_EVERY_MS = 60_000L
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_ITEMS = 50

    private val log = Logger.withTag("PendingScrobble")
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Las que se están enviando ahora mismo: el reintento no debe repetirlas. */
    private val inFlight = mutableSetOf<PendingScrobble>()

    /** Videos con un "start" en camino: lo pendiente de ellos espera a saber si llegó. */
    private val starting = mutableSetOf<String>()

    private val worker by lazy {
        scope.launch {
            while (true) {
                val left = try {
                    flush()
                } catch (error: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    true
                } catch (error: Throwable) {
                    log.w(error) { "flush failed" }
                    true
                }
                if (left) withTimeoutOrNull(RETRY_EVERY_MS) { wake.receive() } else wake.receive()
            }
        }
    }

    fun flushSoon() {
        wake.trySend(Unit)
        worker.start()
    }

    /** Anota la pausa o salida antes de enviarla, por si la app se cierra mientras lo intenta. */
    suspend fun beforeSend(
        profileId: Int,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
        providers: List<TrackingProviderId>,
        sentAtMs: Long,
    ) {
        lock.withLock {
            if (action == TrackingScrobbleAction.START) {
                providers.forEach { starting += "${it.storageId}|${event.videoKey()}" }
                return@withLock
            }
            var items = load(profileId)
            providers.forEach { provider ->
                val pending = pendingFor(provider, action, event, sentAtMs)
                inFlight += pending
                items = items.withPending(pending, MAX_ITEMS)
            }
            save(profileId, items)
        }
    }

    suspend fun afterSend(
        profileId: Int,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
        providers: List<TrackingProviderId>,
        failures: List<TrackingScrobbleFailure>,
        sentAtMs: Long,
    ) {
        if (providers.isEmpty()) return
        lock.withLock {
            var items = load(profileId)
            providers.forEach { provider ->
                if (action == TrackingScrobbleAction.START) starting -= "${provider.storageId}|${event.videoKey()}"
                inFlight -= pendingFor(provider, action, event, sentAtMs)
                val failure = failures.firstOrNull { it.providerId == provider }
                // Llegó: ya no vale nada anterior de este video. Rechazado sin remedio: se descarta.
                if (failure == null || (action != TrackingScrobbleAction.START && isPermanent(failure.cause))) {
                    items = items.filterNot {
                        it.providerId == provider.storageId && it.savedAtMs <= sentAtMs &&
                            it.event.videoKey() == event.videoKey()
                    }
                }
            }
            save(profileId, items)
        }
        flushSoon()
    }

    /**
     * El envío se cortó a medias (se salió del reproductor o cambió la cuenta): lo anotado sigue
     * guardado y vuelve a poder reintentarse. Sin esto quedaba bloqueado hasta reiniciar la app.
     */
    suspend fun abandonSend(
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
        providers: List<TrackingProviderId>,
        sentAtMs: Long,
    ) {
        lock.withLock {
            providers.forEach { provider ->
                if (action == TrackingScrobbleAction.START) starting -= "${provider.storageId}|${event.videoKey()}"
                inFlight -= pendingFor(provider, action, event, sentAtMs)
            }
        }
        flushSoon()
    }

    /** Al desconectar una cuenta: lo pendiente no debe acabar en la que se conecte después. */
    fun discard(providerId: TrackingProviderId) {
        val profileId = ProfileRepository.activeProfileId
        scope.launch {
            lock.withLock {
                save(profileId, load(profileId).filterNot { it.providerId == providerId.storageId })
            }
        }
    }

    // El número de reproducción no vale tras reiniciar la app: se guarda a cero.
    private fun pendingFor(
        provider: TrackingProviderId,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
        sentAtMs: Long,
    ) = PendingScrobble(provider.storageId, action, event.copy(playbackId = 0L), sentAtMs)

    /** Devuelve true si aún queda algo por enviar en el perfil activo. */
    private suspend fun flush(): Boolean {
        val profileId = ProfileRepository.activeProfileId
        if (read(profileId).isEmpty()) return false
        TrackingProviderRegistry.ensureLoaded()
        val scrobblers = TrackingProviderRegistry.connectedScrobblers().associateBy { it.providerId.storageId }
        val unreachable = mutableSetOf<String>()
        for (item in read(profileId).sortedBy { it.savedAtMs }) {
            if (profileId != ProfileRepository.activeProfileId) break
            if (nowMs() - item.savedAtMs > MAX_AGE_MS) {
                remove(profileId, item)
                continue
            }
            val scrobbler = scrobblers[item.providerId] ?: continue
            if (item.providerId in unreachable) continue
            // Puede que mientras tanto haya salido o la haya sustituido una más nueva.
            if (!lock.withLock { item in load(profileId) && item !in inFlight &&
                    "${item.providerId}|${item.event.videoKey()}" !in starting }) continue
            try {
                scrobbler.scrobble(profileId, item.action, item.event)
                remove(profileId, item)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                log.w(error) { "${item.providerId} pending ${item.action.wireValue} failed" }
                if (isPermanent(error)) remove(profileId, item) else unreachable += item.providerId
            }
        }
        return read(profileId).isNotEmpty()
    }

    /** El servidor contestó que no; sin conexión, servidor caído o límite de peticiones no cuentan. */
    private fun isPermanent(error: Throwable): Boolean = when (error) {
        is MdbListApiException -> error.code != "transport_failure" && error.status != null &&
            error.status != 429 && error.status !in 500..599
        is SimklApiException -> error.errorCode != "transport_failure" && error.status != null &&
            error.status != 429 && error.status !in 500..599
        is IllegalArgumentException -> true
        else -> false
    }

    private suspend fun remove(profileId: Int, item: PendingScrobble) =
        lock.withLock { save(profileId, load(profileId) - item) }

    private suspend fun read(profileId: Int): List<PendingScrobble> = lock.withLock { load(profileId) }

    private fun save(profileId: Int, items: List<PendingScrobble>) {
        if (items == load(profileId)) return
        WatchProgressStorage.savePendingScrobbles(
            profileId,
            json.encodeToString(PendingScrobbleList.serializer(), PendingScrobbleList(items)),
        )
    }

    private fun load(profileId: Int): List<PendingScrobble> {
        val payload = WatchProgressStorage.loadPendingScrobbles(profileId) ?: return emptyList()
        return runCatching { json.decodeFromString(PendingScrobbleList.serializer(), payload).items }
            .getOrDefault(emptyList())
    }

    private fun nowMs(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
}

/** El mismo capítulo o película, aunque cambien otros datos del aviso. */
internal fun TrackingScrobbleEvent.videoKey(): String =
    "${media.catalog?.contentId ?: media.stableKey}:${media.episode?.season}:${media.episode?.number}"

/** Deja una sola entrada por video y seguimiento: la más nueva. */
internal fun List<PendingScrobble>.withPending(pending: PendingScrobble, maxItems: Int): List<PendingScrobble> {
    fun same(other: PendingScrobble) =
        other.providerId == pending.providerId && other.event.videoKey() == pending.event.videoKey()
    if (any { same(it) && it.savedAtMs > pending.savedAtMs }) return this
    return (filterNot(::same) + pending).sortedBy { it.savedAtMs }.takeLast(maxItems)
}
