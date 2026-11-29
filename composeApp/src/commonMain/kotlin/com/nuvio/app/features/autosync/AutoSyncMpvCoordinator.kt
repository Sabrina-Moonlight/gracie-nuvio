package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.PlayerEngineController
import com.nuvio.app.features.autosync.bubble.AutoSyncBubbleKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
<<<<<<< GRACIE
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.autosync_toast_failed
import nuvio.composeapp.generated.resources.autosync_toast_failed_no_reference
import nuvio.composeapp.generated.resources.autosync_toast_analyzing
import nuvio.composeapp.generated.resources.autosync_toast_in_sync
import nuvio.composeapp.generated.resources.autosync_toast_synced
import nuvio.composeapp.generated.resources.autosync_toast_synced_replaced
import nuvio.composeapp.generated.resources.autosync_toast_no_fit
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
||||||| NUVIO-1.1.0-beta.2
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.autosync_toast_no_fit
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
=======
>>>>>>> NUVIO-1.1.0-beta.4

internal const val LIBMPV_AUTOSYNC_FILE_PREFIX = "autosync_"

internal interface AutoSyncMpvPlatform {
    val isLiveTv: Boolean get() = false
    suspend fun writeSubtitleFile(fileName: String, stalePrefix: String, content: String): String?
<<<<<<< GRACIE
    fun showMessage(text: String)
    fun showMessage(kind: AutoSyncBubbleKind, text: String) = showMessage(text)
||||||| NUVIO-1.1.0-beta.2

    /** Shows a short message over the player. */
    fun showMessage(text: String)
=======
}

/** Optional audio-based fallback when embedded AutoSync keeps the subtitle's original timing. */
internal interface AutoSyncMpvAudioFallback {
    fun setContent(contentType: String?, videoId: String?) {}
    fun setCandidates(candidates: List<AutoSyncSubtitleCandidate>) {}
    fun setAppliedListener(listener: ((subtitleUrl: String, delayMs: Int) -> Unit)?) {}
    fun arm()
    fun disarm()
    fun takeOver(url: String): Boolean
    /** [restoreOriginalOnMpv]: the subtitle stays on, so mpv shows the original again in place of the retimed copy. */
    fun stop(restoreOriginalOnMpv: Boolean = false)
    fun release()
>>>>>>> NUVIO-1.1.0-beta.4
}

internal class AutoSyncMpvCoordinator(
    private val scope: CoroutineScope,
    private val sourceUrl: String,
    private val sourceHeaders: Map<String, String>,
    private val getSubtitleHeaders: (String) -> Map<String, String>,
    private val getPreferredLanguage: () -> String?,
    private val platform: AutoSyncMpvPlatform,
    private val audioFallbackFactory: (() -> AutoSyncMpvAudioFallback?)? = null,
) {
    private var job: Job? = null
    private var operationToken = 0L
    private var candidates: List<AutoSyncSubtitleCandidate> = emptyList()
    private var contentType: String? = null
    private var videoId: String? = null
    private var appliedListener: ((subtitleUrl: String, delayMs: Int) -> Unit)? = null
<<<<<<< GRACIE
    private var appliedDelayMs: Int? = null
||||||| NUVIO-1.1.0-beta.2
=======
    private var audioFallback: AutoSyncMpvAudioFallback? = null
>>>>>>> NUVIO-1.1.0-beta.4

    /**
     * [replaceExternalSubtitle] loads a local file in place of the external track that was loaded
     * from a URL, keeping that track's label.
     */
    fun wrap(
        controller: PlayerEngineController,
        replaceExternalSubtitle: (replacedUrl: String, path: String) -> Unit,
    ): PlayerEngineController =
        AutoSyncMpvEngineController(controller, this, replaceExternalSubtitle)

    fun setContent(contentType: String?, videoId: String?) {
        this.contentType = contentType
        this.videoId = videoId
        audioFallback?.setContent(contentType, videoId)
    }

    fun setCandidates(value: List<AutoSyncSubtitleCandidate>) {
        candidates = value.distinctBy { it.url }
        audioFallback?.setCandidates(candidates)
    }

    fun setAppliedListener(listener: ((subtitleUrl: String, delayMs: Int) -> Unit)?) {
        appliedListener = listener
        audioFallback?.setAppliedListener(listener)
    }

    fun cancel(restoreAudioSyncOriginal: Boolean = false) {
        operationToken++
        job?.cancel()
        job = null
<<<<<<< GRACIE
        appliedDelayMs = null
    }

    fun onManualSubtitleDelayChanged(delayMs: Int) {
        // The runtime echoes our applied delay back through the controller. That is not a
        // manual adjustment.
        if (appliedDelayMs == delayMs) return
        cancel()
        AutoSyncSyncedSubtitle.clear()
||||||| NUVIO-1.1.0-beta.2
=======
        audioFallback?.stop(restoreOriginalOnMpv = restoreAudioSyncOriginal)
>>>>>>> NUVIO-1.1.0-beta.4
    }

    fun dispose() {
        cancel()
        audioFallback?.release()
        audioFallback = null
        appliedListener = null
        AutoSyncSyncedSubtitle.clear()
    }

<<<<<<< GRACIE
    private fun showMessage(token: Long, kind: AutoSyncBubbleKind, resource: StringResource) {
        scope.launch {
            val text = getString(resource)
            if (operationToken == token) platform.showMessage(kind, text)
||||||| NUVIO-1.1.0-beta.2
    private fun showFailure(token: Long, resource: StringResource) {
        scope.launch {
            val text = getString(resource)
            if (operationToken == token) platform.showMessage(text)
=======
    private fun ensureAudioFallback(): AutoSyncMpvAudioFallback? {
        audioFallback?.let { return it }
        return audioFallbackFactory?.invoke()?.also { fallback ->
            fallback.setContent(contentType, videoId)
            fallback.setCandidates(candidates)
            fallback.setAppliedListener(appliedListener)
            audioFallback = fallback
>>>>>>> NUVIO-1.1.0-beta.4
        }
    }

    private fun showFailure(token: Long, resource: StringResource) =
        showMessage(token, AutoSyncBubbleKind.Failure, resource)

    fun start(
        url: String,
        candidateScope: AutoSyncCandidateScope,
        base: PlayerEngineController,
        replaceExternalSubtitle: (replacedUrl: String, path: String) -> Unit,
    ) {
        cancel()
<<<<<<< GRACIE
||||||| NUVIO-1.1.0-beta.2
        val token = operationToken
=======
        val token = operationToken
        AutoSyncSyncedSubtitle.clear()
>>>>>>> NUVIO-1.1.0-beta.4
        base.setSubtitleUri(url)
        AutoSyncPreferencesRepository.ensureLoaded()
        if (decideAutoSyncStart(AutoSyncPreferencesRepository.preferredSubtitleAutoSyncOnStart.value) ==
            AutoSyncStartAction.ATTACH_ORIGINAL ||
<<<<<<< GRACIE
            platform.isLiveTv ||
            !(sourceUrl.startsWith("https://", true) || sourceUrl.startsWith("http://", true) || sourceUrl.startsWith("file:", true))) {
||||||| NUVIO-1.1.0-beta.2
            !(sourceUrl.startsWith("https://", true) || sourceUrl.startsWith("http://", true))) {
=======
            !(sourceUrl.startsWith("https://", true) || sourceUrl.startsWith("http://", true))
        ) {
>>>>>>> NUVIO-1.1.0-beta.4
            return
        }

        runSync(url, candidateScope, base, replaceExternalSubtitle)
    }

    private fun runSync(
        url: String,
        candidateScope: AutoSyncCandidateScope,
        base: PlayerEngineController,
        replaceExternalSubtitle: (String, String) -> Unit,
    ) {
        val token = operationToken
        val subtitleHeaders = getSubtitleHeaders(url)
        val subtitleLanguage = candidates.firstOrNull { it.url == url }?.language
            ?.takeIf { it.isNotBlank() } ?: getPreferredLanguage()
        EmbeddedSubtitleTimelineLoader.prefetch(scope, sourceUrl, sourceHeaders)

        val fallback = ensureAudioFallback()
        fallback?.arm()
        val statusRun = AutoSyncSyncedSubtitle.start(url)

        job = scope.launch {
            var audioTookOver = false
            try {
                showMessage(token, AutoSyncBubbleKind.Working, Res.string.autosync_toast_analyzing)
                var outcome: AutoSyncAnalysisOutcome? = null
                suspend fun search(searchScope: AutoSyncCandidateScope) =
                    AutomaticSubtitleSync.findTimelineRetime(
                        sourceKey = sourceUrl,
                        sourceHeaders = sourceHeaders,
                        selectedSubtitleUrl = url,
                        selectedSubtitleHeaders = subtitleHeaders,
                        preferredLanguage = subtitleLanguage,
                        alternativeSubtitles = searchScope.alternativeCandidates(candidates),
                        alternativeSubtitlesProvider = if (searchScope.usesAlternativeProvider) {
                            { candidates }
                        } else null,
                        onAnalysisOutcome = { outcome = it },
                        allowLiveReference = false,
                    )
                var resolved = search(candidateScope)
                // The restored subtitle does not fit: look for another one that does.
                if (
                    resolved == null && token == operationToken &&
                    candidateScope.searchAfterSelectedFailed(outcome)
                ) {
                    resolved = search(AutoSyncCandidateScope.STARTUP_SEARCH)
                }
                currentCoroutineContext().ensureActive()
                if (token != operationToken) return@launch
                if (resolved == null) {
<<<<<<< GRACIE
                    showFailure(token, when (outcome) {
                        AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS,
                        AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE -> Res.string.autosync_toast_failed_no_reference
                        AutoSyncAnalysisOutcome.NO_FIT -> Res.string.autosync_toast_no_fit
                        else -> Res.string.autosync_toast_failed
                    })
||||||| NUVIO-1.1.0-beta.2
                    // Only a confirmed no-fit is worth telling; anything else stays silent.
                    if (outcome == AutoSyncAnalysisOutcome.NO_FIT) {
                        showFailure(token, Res.string.autosync_toast_no_fit)
                    }
=======
                    audioTookOver = outcome != AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE &&
                        fallback?.takeOver(url) == true
                    if (!audioTookOver) {
                        AutoSyncSyncedSubtitle.mark(url, outcome.toFailureState())
                    }
>>>>>>> NUVIO-1.1.0-beta.4
                    return@launch
                }

                val chosenUrl = resolved.subtitleUrl
                val tolerance = AutoSyncPreferencesRepository.syncToleranceMs.value
                val withinTolerance = tolerance > 0 && chosenUrl == url &&
                    resolved.timeline.maxAlignmentShiftMs() <= tolerance
                val originalBody = resolved.subtitleBody
                    ?: AutomaticSubtitleSync.downloadSubtitleBody(
                        url = chosenUrl,
                        headers = resolved.subtitleHeaders.ifEmpty { getSubtitleHeaders(chosenUrl) },
                    )
                currentCoroutineContext().ensureActive()
                if (token != operationToken) return@launch
                if (!withinTolerance) {
                    val path = writeRetimedSubtitle(chosenUrl, resolved.copy(subtitleBody = originalBody))
                    currentCoroutineContext().ensureActive()
                    if (token != operationToken) return@launch
<<<<<<< GRACIE
                    if (path == null) {
                        showFailure(token, Res.string.autosync_toast_failed)
                        return@launch
                    }
||||||| NUVIO-1.1.0-beta.2
                    if (path == null) return@launch
=======
                    if (path == null) {
                        AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
                        return@launch
                    }
>>>>>>> NUVIO-1.1.0-beta.4
                    replaceExternalSubtitle(url, path)
                }
                base.setSubtitleDelayMs(0)
                appliedDelayMs = 0
                appliedListener?.invoke(chosenUrl, 0)
<<<<<<< GRACIE
                AutoSyncSyncedSubtitle.mark(chosenUrl)
                showMessage(token, AutoSyncBubbleKind.Success, when {
                    chosenUrl != url -> Res.string.autosync_toast_synced_replaced
                    withinTolerance -> Res.string.autosync_toast_in_sync
                    else -> Res.string.autosync_toast_synced
                })
||||||| NUVIO-1.1.0-beta.2
                AutoSyncSyncedSubtitle.mark(chosenUrl)
=======
                AutoSyncSyncedSubtitle.mark(
                    chosenUrl,
                    if (withinTolerance) AutoSyncState.NOT_NEEDED else AutoSyncState.SYNCED,
                )
>>>>>>> NUVIO-1.1.0-beta.4
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
<<<<<<< GRACIE
                if (token != operationToken) return@launch
                showFailure(token, Res.string.autosync_toast_failed)
||||||| NUVIO-1.1.0-beta.2
                // Technical failures stay silent: the original subtitle keeps its timing.
=======
                if (token == operationToken) {
                    AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
                }
            } finally {
                if (!audioTookOver && currentCoroutineContext().isActive) {
                    fallback?.disarm()
                }
>>>>>>> NUVIO-1.1.0-beta.4
            }
        }.also { activeJob ->
            activeJob.invokeOnCompletion { AutoSyncSyncedSubtitle.end(statusRun) }
        }
    }

    /**
     * Writes the subtitle at [subtitleUrl] with the AutoSync timeline applied, and returns its path,
     * or null when its format cannot be retimed. The name follows the content, so libmpv's `cached`
     * sub-add reuses the track when the same result is applied again.
     */
    private suspend fun writeRetimedSubtitle(
        subtitleUrl: String,
        resolved: AutoSyncResolvedTimeline,
    ): String? {
        val body = resolved.subtitleBody ?: AutomaticSubtitleSync.downloadSubtitleBody(
            url = subtitleUrl,
            headers = resolved.subtitleHeaders.ifEmpty { getSubtitleHeaders(subtitleUrl) },
        )
        val retimed = withContext(Dispatchers.Default) {
            AutoSyncSubtitleTextRetimer.retime(body, resolved.timeline)
        } ?: return null
        val prefix = "$LIBMPV_AUTOSYNC_FILE_PREFIX${subtitleUrl.hashCode().toUInt().toString(16)}_"
        val extension = when {
            retimed.trimStart().startsWith("WEBVTT") -> "vtt"
            retimed.contains("[Events]", ignoreCase = true) -> "ass"
            else -> "srt"
        }
        return platform.writeSubtitleFile("$prefix${retimed.hashCode().toUInt().toString(16)}.$extension", prefix, retimed)
    }
}

/**
 * Nuvio's libmpv controller with AutoSync layered on top. Every call is forwarded to [base]
 * unchanged; subtitle changes first stop any AutoSync run that still targets the old subtitle.
 */
internal open class AutoSyncMpvEngineController(
    private val base: PlayerEngineController,
    private val coordinator: AutoSyncMpvCoordinator,
    private val replaceExternalSubtitle: (replacedUrl: String, path: String) -> Unit,
) : PlayerEngineController by base, AutoSyncPlayerController {
<<<<<<< GRACIE
||||||| NUVIO-1.1.0-beta.2

=======

    override fun setAutoSyncContent(contentType: String?, videoId: String?) =
        coordinator.setContent(contentType, videoId)

>>>>>>> NUVIO-1.1.0-beta.4
    override fun setAutoSyncSubtitleCandidates(candidates: List<AutoSyncSubtitleCandidate>) =
        coordinator.setCandidates(candidates)

    override fun setAutoSyncAppliedListener(
        listener: ((subtitleUrl: String, delayMs: Int) -> Unit)?,
    ) = coordinator.setAppliedListener(listener)

    override fun setSubtitleUri(url: String) {
        coordinator.cancel()
        AutoSyncSyncedSubtitle.clear()
        base.setSubtitleUri(url)
    }

    override fun setSubtitleUriWithAutoSync(url: String) =
        coordinator.start(url, AutoSyncCandidateScope.STARTUP_SEARCH, base, replaceExternalSubtitle)

    override fun setSubtitleUriWithSelectedAutoSync(url: String) =
        coordinator.start(url, AutoSyncCandidateScope.SELECTED_ONLY, base, replaceExternalSubtitle)

    override fun setSubtitleUriWithRestoredAutoSync(url: String) =
        coordinator.start(url, AutoSyncCandidateScope.SELECTED_THEN_SEARCH, base, replaceExternalSubtitle)

    override fun selectSubtitleTrack(index: Int) {
        coordinator.cancel()
        AutoSyncSyncedSubtitle.clear()
        base.selectSubtitleTrack(index)
    }

    override fun clearExternalSubtitle() {
        coordinator.cancel()
        AutoSyncSyncedSubtitle.clear()
        base.clearExternalSubtitle()
    }

    override fun clearExternalSubtitleAndSelect(trackIndex: Int) {
        coordinator.cancel()
        AutoSyncSyncedSubtitle.clear()
        base.clearExternalSubtitleAndSelect(trackIndex)
    }

<<<<<<< GRACIE
    override fun setSubtitleDelayMs(delayMs: Int) {
        coordinator.onManualSubtitleDelayChanged(delayMs)
        base.setSubtitleDelayMs(delayMs)
||||||| NUVIO-1.1.0-beta.2
    override fun cancelForManualSubtitleDelay() {
        coordinator.cancel()
        AutoSyncSyncedSubtitle.clear()
=======
    override fun cancelForManualSubtitleDelay() {
        // The same subtitle stays on with the user's delay, so the audio-synced copy gives way to the original.
        coordinator.cancel(restoreAudioSyncOriginal = true)
        AutoSyncSyncedSubtitle.clear()
>>>>>>> NUVIO-1.1.0-beta.4
    }
}
