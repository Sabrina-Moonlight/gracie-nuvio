package com.gracie.app.features.mdblist

import com.gracie.app.core.build.AppVersionConfig
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.gracie.app.features.tracking.TrackingScrobbleAction
import com.gracie.app.features.tracking.TrackingScrobbleEvent

class MdbListScrobbleService(
    private val api: MdbListApiClient,
    private val sync: MdbListSyncRepository
) {
    suspend fun scrobble(
        scope: MdbListAuthScope,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
        completionThresholdPercent: Int = MdbListProgressProjection.COMPLETION_PERCENT.toInt(),
    ) {
        if (!event.progressPercent.isFinite() || event.media.ids.toMdbListIds() == null) return
        sync.write(scope, setOf(MdbListSyncBucket.WATCHED, MdbListSyncBucket.PLAYBACK)) { snapshot ->
            val target = snapshot.mutationTarget(event.media) ?: return@write snapshot to Unit
            if (target.type == MdbListItemType.SHOW || !target.scrobbleCoordinatesResolved) return@write snapshot to Unit
            val progress = event.progressPercent.coerceIn(0.0, 100.0)
            val nowEpochMs = kotlin.time.Clock.System.now().toEpochMilliseconds()
            val response = try {
                retryingSave(action) {
                    api.post(
                        "/v2/scrobble/${action.wireValue}",
                        target.scrobbleBody(progress).withScrobbleApp().toString(),
                        scope,
                        query = mapOf(MDBLIST_MIN_PROGRESS_QUERY_KEY to completionThresholdPercent.toString())
                    )
                }
            } catch (error: MdbListApiException) {
                if (error.status != 409 || action != TrackingScrobbleAction.STOP) throw error
                val receipt = MdbListScrobbleReceipt(
                    target = target,
                    action = action,
                    progress = progress.toFloat(),
                    timestamp = kotlin.time.Instant.fromEpochMilliseconds(nowEpochMs).toString(),
                    playbackId = null,
                    completionPercent = completionThresholdPercent.toFloat(),
                    serverAction = "scrobble"
                )
                return@write snapshot.applyScrobble(receipt) to Unit
            }
            val receipt = decodeMdbListScrobbleReceipt(
                response, target, action, nowEpochMs,
                completionThresholdPercent.toFloat()
            )
            snapshot.applyScrobble(receipt) to Unit
        }
    }

    /*
     * La pausa y la salida son las que guardan la posición: un corte de red o un fallo del servidor se
     * reintenta. Repetirlas no hace daño (un "stop" repetido responde 409, que ya se toma por bueno).
     * El "start" no se reintenta, y el límite de peticiones (429) tampoco.
     */
    private suspend fun <T> retryingSave(action: TrackingScrobbleAction, send: suspend () -> T): T {
        var attempt = 1
        while (true) {
            try {
                return send()
            } catch (error: MdbListApiException) {
                val temporary = error.code == "transport_failure" || (error.status ?: 0) in 500..599
                if (action == TrackingScrobbleAction.START || !temporary || attempt >= MDBLIST_SAVE_ATTEMPTS) {
                    throw error
                }
                delay(MDBLIST_SAVE_RETRY_DELAY_MS * attempt)
                attempt++
            }
        }
    }

    suspend fun clear(scope: MdbListAuthScope, contentId: String, season: Int?, episode: Int?) {
        sync.ensureLoaded()
        val sessions = sync.currentSnapshot()?.playback.orEmpty().filter { session ->
            contentId in session.media.ids.aliases() &&
                (season == null || episode == null || session.season == season && session.episode == episode)
        }
        for (session in sessions) {
            sync.write(scope, setOf(MdbListSyncBucket.PLAYBACK)) { snapshot ->
                val target = MdbListMutationTarget(session.type, session.media, session.season, session.episode)
                try {
                    val response = api.post("/scrobble/clear", target.scrobbleBody().toString(), scope)
                    val body = mdbListResponseElement(response.body).objectValue()
                    if (body.text("action") != "clear" || body.flag("deleted") == null) throw MdbListDecodingException()
                } catch (error: MdbListApiException) {
                    if (error.status != 404) throw error
                }
                snapshot.copy(playback = snapshot.playback.filterNot(target::matches)) to Unit
            }
        }
    }
}

private const val MDBLIST_SAVE_ATTEMPTS = 3
private const val MDBLIST_SAVE_RETRY_DELAY_MS = 1_500L

internal const val MDBLIST_MIN_PROGRESS_QUERY_KEY = "min_progress"
internal const val MDBLIST_SCROBBLE_APP_NAME = "NuvioMobile"

private fun JsonObject.withScrobbleApp(): JsonObject = JsonObject(
    this + mapOf(
        "app_name" to JsonPrimitive(MDBLIST_SCROBBLE_APP_NAME),
        "app_version" to JsonPrimitive(AppVersionConfig.VERSION_NAME.ifBlank { "dev" })
    )
)
