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
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.autosync_toast_checking_audio
import nuvio.composeapp.generated.resources.autosync_toast_failed
import nuvio.composeapp.generated.resources.autosync_toast_failed_audio_fallback
import nuvio.composeapp.generated.resources.autosync_toast_failed_no_reference
import nuvio.composeapp.generated.resources.autosync_toast_analyzing
import nuvio.composeapp.generated.resources.autosync_toast_in_sync
import nuvio.composeapp.generated.resources.autosync_toast_synced
import nuvio.composeapp.generated.resources.autosync_toast_synced_replaced
import nuvio.composeapp.generated.resources.autosync_toast_no_fit
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

internal const val LIBMPV_AUTOSYNC_FILE_PREFIX = "autosync_"

internal interface AutoSyncMpvPlatform {
    val isLiveTv: Boolean get() = false
    suspend fun writeSubtitleFile(fileName: String, stalePrefix: String, content: String): String?
    fun showMessage(text: String)
    fun showMessage(kind: AutoSyncBubbleKind, text: String) = showMessage(text)
}

/** Optional audio-based fallback when embedded AutoSync keeps the subtitle's original timing. */
internal interface AutoSyncMpvAudioFallback {
    fun setContent(contentType: String?, videoId: String?) {}
    fun setCandidates(candidates: List<AutoSyncSubtitleCandidate>) {}
    fun setAppliedListener(listener: ((subtitleUrl: String, delayMs: Int) -> Unit)?) {}
    fun arm()
    fun disarm()
    fun takeOver(url: String): Boolean
    /**
     * AutoSync applied its own timing to [url]: the audio checks it. [shownBody] is the subtitle text
     * mpv now shows and [shownPath] the file it was loaded from (null when the original is kept).
     * False when the audio cannot check it, so AutoSync reports its own result.
     */
    fun verify(url: String, shownBody: String? = null, shownPath: String? = null): Boolean = false
    /** [restoreOriginalOnMpv]: the subtitle stays on, so mpv shows the original again in place of the retimed copy. */
    fun stop(restoreOriginalOnMpv: Boolean = false)
    fun release()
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
    private var appliedDelayMs: Int? = null
    private var audioFallback: AutoSyncMpvAudioFallback? = null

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
        audioFallback?.setAppliedListener(trackedAppliedListener(listener))
    }

    fun cancel(restoreAudioSyncOriginal: Boolean = false) {
        operationToken++
        job?.cancel()
        job = null
        appliedDelayMs = null
        audioFallback?.stop(restoreOriginalOnMpv = restoreAudioSyncOriginal)
    }

    fun onManualSubtitleDelayChanged(delayMs: Int) {
        // The runtime echoes our applied delay back through the controller. That is not a
        // manual adjustment.
        if (appliedDelayMs == delayMs) return
        cancel(restoreAudioSyncOriginal = true)
        AutoSyncSyncedSubtitle.clear()
    }

    fun dispose() {
        cancel()
        audioFallback?.release()
        audioFallback = null
        appliedListener = null
        AutoSyncSyncedSubtitle.clear()
    }

    /** The audio fallback applies delays too; remember them so the echo is not taken as a manual change. */
    private fun trackedAppliedListener(
        listener: ((subtitleUrl: String, delayMs: Int) -> Unit)?,
    ): ((subtitleUrl: String, delayMs: Int) -> Unit)? =
        listener?.let { target ->
            { subtitleUrl, delayMs ->
                appliedDelayMs = delayMs
                target(subtitleUrl, delayMs)
            }
        }

    private fun ensureAudioFallback(): AutoSyncMpvAudioFallback? {
        audioFallback?.let { return it }
        return audioFallbackFactory?.invoke()?.also { fallback ->
            fallback.setContent(contentType, videoId)
            fallback.setCandidates(candidates)
            fallback.setAppliedListener(trackedAppliedListener(appliedListener))
            audioFallback = fallback
        }
    }

    private fun showMessage(token: Long, kind: AutoSyncBubbleKind, resource: StringResource) {
        scope.launch {
            val text = getString(resource)
            if (operationToken == token) platform.showMessage(kind, text)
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
        AutoSyncSyncedSubtitle.clear()
        base.setSubtitleUri(url)
        AutoSyncPreferencesRepository.ensureLoaded()
        if (decideAutoSyncStart(AutoSyncPreferencesRepository.preferredSubtitleAutoSyncOnStart.value) ==
            AutoSyncStartAction.ATTACH_ORIGINAL ||
            platform.isLiveTv ||
            !(sourceUrl.startsWith("https://", true) || sourceUrl.startsWith("http://", true) || sourceUrl.startsWith("file:", true))) {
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
                    audioTookOver = outcome != AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE &&
                        fallback?.takeOver(url) == true
                    if (audioTookOver) {
                        showMessage(token, AutoSyncBubbleKind.Working, Res.string.autosync_toast_failed_audio_fallback)
                    } else {
                        AutoSyncSyncedSubtitle.mark(url, outcome.toFailureState())
                        showFailure(token, when (outcome) {
                            AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS,
                            AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE -> Res.string.autosync_toast_failed_no_reference
                            AutoSyncAnalysisOutcome.NO_FIT -> Res.string.autosync_toast_no_fit
                            else -> Res.string.autosync_toast_failed
                        })
                    }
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
                var written: RetimedFile? = null
                if (!withinTolerance) {
                    written = writeRetimedSubtitle(chosenUrl, resolved.copy(subtitleBody = originalBody))
                    currentCoroutineContext().ensureActive()
                    if (token != operationToken) return@launch
                    if (written == null) {
                        AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
                        showFailure(token, Res.string.autosync_toast_failed)
                        return@launch
                    }
                    replaceExternalSubtitle(url, written.path)
                }
                base.setSubtitleDelayMs(0)
                appliedDelayMs = 0
                appliedListener?.invoke(chosenUrl, 0)
                // The text comparison alone never says "synced": the audio must confirm the timing first.
                val audioChecks = fallback?.verify(chosenUrl, written?.text ?: originalBody, written?.path) == true
                if (audioChecks) {
                    audioTookOver = true
                } else {
                    AutoSyncSyncedSubtitle.mark(
                        chosenUrl,
                        if (withinTolerance) AutoSyncState.NOT_NEEDED else AutoSyncState.SYNCED,
                    )
                }
                showMessage(
                    token,
                    if (audioChecks) AutoSyncBubbleKind.Working else AutoSyncBubbleKind.Success,
                    when {
                        audioChecks -> Res.string.autosync_toast_checking_audio
                        chosenUrl != url -> Res.string.autosync_toast_synced_replaced
                        withinTolerance -> Res.string.autosync_toast_in_sync
                        else -> Res.string.autosync_toast_synced
                    },
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (token != operationToken) return@launch
                AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
                showFailure(token, Res.string.autosync_toast_failed)
            } finally {
                if (!audioTookOver && currentCoroutineContext().isActive) {
                    fallback?.disarm()
                }
            }
        }.also { activeJob ->
            activeJob.invokeOnCompletion { AutoSyncSyncedSubtitle.end(statusRun) }
        }
    }

    /** The retimed subtitle: its [text] and the [path] of the file written for mpv. */
    private class RetimedFile(val path: String, val text: String)

    /**
     * Writes the subtitle at [subtitleUrl] with the AutoSync timeline applied, and returns it,
     * or null when its format cannot be retimed. The name follows the content, so libmpv's `cached`
     * sub-add reuses the track when the same result is applied again.
     */
    private suspend fun writeRetimedSubtitle(
        subtitleUrl: String,
        resolved: AutoSyncResolvedTimeline,
    ): RetimedFile? {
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
        val path = platform.writeSubtitleFile("$prefix${retimed.hashCode().toUInt().toString(16)}.$extension", prefix, retimed)
            ?: return null
        return RetimedFile(path, retimed)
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

    override fun setAutoSyncContent(contentType: String?, videoId: String?) =
        coordinator.setContent(contentType, videoId)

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

    override fun setSubtitleDelayMs(delayMs: Int) {
        coordinator.onManualSubtitleDelayChanged(delayMs)
        base.setSubtitleDelayMs(delayMs)
    }

    override fun cancelForManualSubtitleDelay() {
        // The same subtitle stays on with the user's delay, so the audio-synced copy gives way to the original.
        coordinator.cancel(restoreAudioSyncOriginal = true)
        AutoSyncSyncedSubtitle.clear()
    }
}
