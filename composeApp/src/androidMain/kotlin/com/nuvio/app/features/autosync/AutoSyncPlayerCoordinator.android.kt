@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.app.features.autosync

import android.content.Context
<<<<<<< GRACIE
import android.util.Log
||||||| NUVIO-1.1.0-beta.2
import android.widget.Toast
=======
>>>>>>> NUVIO-1.1.0-beta.4
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
<<<<<<< GRACIE
import com.nuvio.app.features.autosync.bubble.AutoSyncBubbleKind
import com.nuvio.app.features.autosync.bubble.showAutoSyncMessage
||||||| NUVIO-1.1.0-beta.2
=======
import com.nuvio.app.features.audiosync.AudioSyncFallback
>>>>>>> NUVIO-1.1.0-beta.4
import com.nuvio.app.features.player.PlayerEngineController
import com.nuvio.app.features.player.PlayerSubtitleUtils
import com.nuvio.app.features.player.SidecarSubtitleController
import com.nuvio.app.features.player.audiosync.AudioSyncFallback
import com.nuvio.app.features.reshaped.livetv.LiveTvPlaybackRegistry
import androidx.media3.datasource.DataSource
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.autosync_toast_analyzing
import nuvio.composeapp.generated.resources.autosync_toast_failed
import nuvio.composeapp.generated.resources.autosync_toast_failed_audio_fallback
import nuvio.composeapp.generated.resources.autosync_toast_failed_no_reference
import nuvio.composeapp.generated.resources.autosync_toast_failed_unsupported
import nuvio.composeapp.generated.resources.autosync_toast_in_sync
import nuvio.composeapp.generated.resources.autosync_toast_synced
import nuvio.composeapp.generated.resources.autosync_toast_synced_replaced
import org.jetbrains.compose.resources.getString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.nuvio.app.features.player.addonSubtitleTrackId
import com.nuvio.app.features.player.getAssHandlerCompat
import com.nuvio.tv.libass.media.AssHandler
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.withContext
<<<<<<< GRACIE
import nuvio.composeapp.generated.resources.autosync_toast_no_fit
import kotlinx.coroutines.launch

private const val TAG = "NuvioAutoSyncPlayer"
||||||| NUVIO-1.1.0-beta.2
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.autosync_toast_no_fit
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
=======
>>>>>>> NUVIO-1.1.0-beta.4

internal class AutoSyncPlayerCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val player: ExoPlayer,
    private val sidecar: SidecarSubtitleController,
    private val sourceUrl: String,
    private val sourceHeaders: Map<String, String>,
    private val getSubtitleHeaders: (String) -> Map<String, String>,
    private val getUseLibass: () -> Boolean,
    private val getPreferredLanguage: () -> String?,
    private val getSecondaryLanguage: () -> String?,
    private val onMimeTypeSelected: (String) -> Unit,
    private val onSubtitleDelayChanged: (Int) -> Unit,
    sourceAudioUrl: String? = null,
    dataSourceFactory: DataSource.Factory? = null,
) {
    /**
     * Shows an AutoSync message in the app's language, resolving [message] off the call site: in
     * the glass bubble when it is turned on, else as a toast. [kind] tells the bubble how it ends.
     */
    private fun showToast(kind: AutoSyncBubbleKind, message: suspend () -> String) {
        scope.launch { showAutoSyncMessage(context, kind, message()) }
    }

    private var libassOperationToken = 0L
    private var job: Job? = null
    private var selectedBodyJob: Job? = null
    private var candidates: List<AutoSyncSubtitleCandidate> = emptyList()
    private var contentType: String? = null
    private var videoId: String? = null
    private var appliedListener: ((subtitleUrl: String, delayMs: Int) -> Unit)? = null
<<<<<<< GRACIE
    /** Syncs to the audio when AutoSync keeps a subtitle's original timing. */
    private val audioFallback = AudioSyncFallback(
        context = context,
        scope = scope,
        player = player,
        sidecar = sidecar,
        sourceUrl = sourceUrl,
        sourceAudioUrl = sourceAudioUrl,
        dataSourceFactory = dataSourceFactory,
        getSubtitleHeaders = getSubtitleHeaders,
        onSubtitleReplaced = { url ->
            onMimeTypeSelected(PlayerSubtitleUtils.mimeTypeFromUrl(url))
            onSubtitleDelayChanged(0)
            appliedListener?.invoke(url, 0)
        },
    )

    init {
        // The coordinator is created when the stream opens. Start the embedded index download
        // now so it overlaps player startup instead of beginning when a subtitle is selected.
        AutoSyncPreferencesRepository.ensureLoaded()
        // Live TV channels have no embedded index, and a second connection can get the stream refused.
        if (AutoSyncPreferencesRepository.preferredSubtitleAutoSyncOnStart.value && !LiveTvPlaybackRegistry.isLiveTv(sourceUrl)) {
            EmbeddedSubtitleTimelineLoader.prefetch(scope, sourceUrl, sourceHeaders)
        }
    }
||||||| NUVIO-1.1.0-beta.2
=======
    private var audioFallback: AudioSyncFallback? = null
>>>>>>> NUVIO-1.1.0-beta.4

    fun wrap(controller: PlayerEngineController): PlayerEngineController =
        AutoSyncPlayerEngineController(base = controller, coordinator = this)

    fun setContent(contentType: String?, videoId: String?) {
        this.contentType = contentType
        this.videoId = videoId
        audioFallback?.setContent(contentType, videoId)
    }

    fun setCandidates(value: List<AutoSyncSubtitleCandidate>) {
        candidates = value.distinctBy { it.url }
<<<<<<< GRACIE
        audioFallback.setCandidates(candidates.map { Triple(it.url, it.language, it.name) })
||||||| NUVIO-1.1.0-beta.2
=======
        audioFallback?.setCandidates(candidates)
>>>>>>> NUVIO-1.1.0-beta.4
    }

    fun setContent(type: String, videoId: String) = audioFallback.setContent(type, videoId)

    fun setAppliedListener(
        listener: ((subtitleUrl: String, delayMs: Int) -> Unit)?,
    ) {
        appliedListener = listener
    }

    fun cancel() {
        libassOperationToken++
        audioFallback.stop()
        job?.cancel()
        job = null
        selectedBodyJob?.cancel()
        selectedBodyJob = null
        audioFallback?.stop()
    }

<<<<<<< GRACIE
    /**
     * Attaches [url] through Nuvio's own [attach] without AutoSync. If Nuvio rendered it with the
     * sidecar, records its MIME type; otherwise Nuvio reloads the media item for it, so any
     * previous sidecar subtitle is stopped to keep the two renderers from overlapping.
     */
||||||| NUVIO-1.1.0-beta.2
    fun dispose() {
        cancel()
        forgetLibassCopies()
        appliedListener = null
    }

    /** The subtitle is replaced or cleared: libass must load the original again next time. */
    fun forgetLibassCopies() {
        AutoSyncLibassSubtitles.clear(player.getAssHandlerCompat())
    }

=======
    fun dispose() {
        cancel()
        audioFallback?.release()
        audioFallback = null
        forgetLibassCopies()
        appliedListener = null
    }

    private fun ensureAudioFallback(): AudioSyncFallback? {
        audioFallback?.let { return it }
        return AudioSyncFallback.forExoPlayer(
            context = context,
            scope = scope,
            player = player,
            sidecar = sidecar,
            sourceUrl = sourceUrl,
            sourceHeaders = sourceHeaders,
            getSubtitleHeaders = getSubtitleHeaders,
            onMimeTypeSelected = onMimeTypeSelected,
            onSubtitleDelayChanged = onSubtitleDelayChanged,
            getAppliedListener = { appliedListener },
        )?.also { fallback ->
            fallback.setContent(contentType, videoId)
            fallback.setCandidates(candidates)
            audioFallback = fallback
        }
    }

    /** The subtitle is replaced or cleared: libass must load the original again next time. */
    fun forgetLibassCopies() {
        AutoSyncLibassSubtitles.clear(player.getAssHandlerCompat())
    }

>>>>>>> NUVIO-1.1.0-beta.4
    fun attachWithoutAutoSync(url: String, attach: (String) -> Unit) {
        cancel()
        forgetLibassCopies()
        val generationBefore = sidecar.currentGenerationFor(url)
        attach(url)
        val generationAfter = sidecar.currentGenerationFor(url)
        if (generationAfter != null && generationAfter != generationBefore) {
            onMimeTypeSelected(PlayerSubtitleUtils.mimeTypeFromUrl(url))
        } else {
            sidecar.stopSidecarAddonSubtitle(clearView = true)
        }
    }

<<<<<<< GRACIE
    fun forgetLibassCopies() {
        AutoSyncLibassSubtitles.clear(player.getAssHandlerCompat())
    }

    fun dispose() {
        forgetLibassCopies()
        cancel()
        audioFallback.release()
        appliedListener = null
    }

    fun start(
        url: String,
        candidateScope: AutoSyncCandidateScope,
        fallbackAttach: (String) -> Unit,
    ) {
||||||| NUVIO-1.1.0-beta.2
    private fun showFailure(token: Long, resource: StringResource) {
        scope.launch {
            val text = getString(resource)
            if (operationToken == token) Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    fun start(url: String, candidateScope: AutoSyncCandidateScope, fallbackAttach: (String) -> Unit) {
=======
    fun start(url: String, candidateScope: AutoSyncCandidateScope, fallbackAttach: (String) -> Unit) {
>>>>>>> NUVIO-1.1.0-beta.4
        cancel()
        forgetLibassCopies()
<<<<<<< GRACIE
        if (LiveTvPlaybackRegistry.isLiveTv(sourceUrl) ||
            !(sourceUrl.startsWith("https://", true) || sourceUrl.startsWith("http://", true) || sourceUrl.startsWith("file:", true))) {
||||||| NUVIO-1.1.0-beta.2
        val token = operationToken
        AutoSyncPreferencesRepository.ensureLoaded()
        if (decideAutoSyncStart(AutoSyncPreferencesRepository.preferredSubtitleAutoSyncOnStart.value) ==
            AutoSyncStartAction.ATTACH_ORIGINAL ||
            !(sourceUrl.startsWith("https://", true) || sourceUrl.startsWith("http://", true))) {
=======
        val token = operationToken
        AutoSyncPreferencesRepository.ensureLoaded()
        if (decideAutoSyncStart(AutoSyncPreferencesRepository.preferredSubtitleAutoSyncOnStart.value) ==
            AutoSyncStartAction.ATTACH_ORIGINAL ||
            !(sourceUrl.startsWith("https://", true) || sourceUrl.startsWith("http://", true))
        ) {
>>>>>>> NUVIO-1.1.0-beta.4
            fallbackAttach(url)
            return
        }

        AutoSyncPreferencesRepository.ensureLoaded()
        when (
            decideAutoSyncStart(
                enabled = AutoSyncPreferencesRepository.preferredSubtitleAutoSyncOnStart.value,
            )
        ) {
            AutoSyncStartAction.RUN -> Unit
            AutoSyncStartAction.ATTACH_ORIGINAL -> {
                fallbackAttach(url)
                return
            }
        }

        showToast(AutoSyncBubbleKind.Working) { getString(Res.string.autosync_toast_analyzing) }

        val useLibass = getUseLibass()
        val subtitleHeaders = getSubtitleHeaders(url)
        val assHandler = player.getAssHandlerCompat()
        if (useLibass && assHandler != null && PlayerSubtitleUtils.mimeTypeFromUrl(url) == MimeTypes.TEXT_SSA) {
            val language = candidates.firstOrNull { it.url == url }?.language?.takeIf { it.isNotBlank() } ?: getPreferredLanguage()
            startLibass(libassOperationToken, url, candidateScope, subtitleHeaders, language, assHandler, fallbackAttach)
            return
        }
        if (!sidecar.canAttachAddonSubtitleViaSidecar(url, useLibass)) {
            fallbackAttach(url)
            showToast(AutoSyncBubbleKind.Failure) { getString(Res.string.autosync_toast_failed_unsupported) }
            return
        }

        // One download feeds both the sidecar renderer and the analysis. It completes with null
        // on failure or cancellation so neither side can wait on it forever.
        val selectedSubtitleBodyDeferred = CompletableDeferred<String?>()
        if (
            !sidecar.startSidecarAddonSubtitle(
                url = url,
                headers = subtitleHeaders,
                useLibass = useLibass,
<<<<<<< GRACIE
                rawBodyLoader = {
                    selectedSubtitleBodyDeferred.await()
                        ?: throw IllegalStateException("Subtitle body unavailable")
                },
            )
        ) {
||||||| NUVIO-1.1.0-beta.2
                rawBodyLoader = { bodyDeferred.await() ?: error("Subtitle body unavailable") },
            )) {
=======
                rawBodyLoader = { bodyDeferred.await() ?: error("Subtitle body unavailable") },
            )
        ) {
>>>>>>> NUVIO-1.1.0-beta.4
            fallbackAttach(url)
            showToast(AutoSyncBubbleKind.Failure) { getString(Res.string.autosync_toast_failed) }
            return
        }

        val fallback = ensureAudioFallback()
        fallback?.arm()
        val statusRun = AutoSyncSyncedSubtitle.start(url)

        selectedBodyJob = scope.launch {
            val body = try {
                AutomaticSubtitleSync.downloadSubtitleBody(
                    url = url,
                    headers = subtitleHeaders,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.w(TAG, "selected subtitle download failed url=$url: ${error.message}")
                null
            }
            selectedSubtitleBodyDeferred.complete(body)
        }.also { download ->
            download.invokeOnCompletion { selectedSubtitleBodyDeferred.complete(null) }
        }

        fun restoreOriginalSubtitleIfSidecarFailed() {
            if (
                shouldRestoreOriginalSubtitle(
                    activeSidecarSubtitleKey = sidecar.activeSidecarSubtitleKey,
                )
            ) {
                fallbackAttach(url)
            }
        }

        onMimeTypeSelected(PlayerSubtitleUtils.mimeTypeFromUrl(url))
        audioFallback.arm(url)
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()

        job = scope.launch {
            var analysisOutcome: AutoSyncAnalysisOutcome? = null
            var searchLanguage = getPreferredLanguage()
            var searchScope = candidateScope
            suspend fun searchSelected() = AutomaticSubtitleSync.findTimelineRetime(
                sourceKey = sourceUrl,
                sourceHeaders = sourceHeaders,
                selectedSubtitleUrl = url,
                selectedSubtitleHeaders = subtitleHeaders,
                selectedSubtitleBodyDeferred = selectedSubtitleBodyDeferred,
                preferredLanguage = searchLanguage,
                alternativeSubtitles = searchScope.alternativeCandidates(candidates),
                alternativeSubtitlesProvider = if (searchScope.usesAlternativeProvider) {
                    { candidates }
                } else {
                    null
                },
                onReferenceReady = {},
                onAnalysisOutcome = { outcome -> analysisOutcome = outcome },
            )
            var resolved = searchSelected()
            AutoSyncDebugLog.info {
                "candidateScope=${candidateScope.name}"
            }
            // The restored subtitle does not fit: look for another one that does.
            if (resolved == null && candidateScope.searchAfterSelectedFailed(analysisOutcome)) {
                searchScope = AutoSyncCandidateScope.STARTUP_SEARCH
                resolved = searchSelected()
            }

            // No match in the first language: search the secondary subtitle language before the
            // audio fallback. Only when a subtitle could still match (not without a reference),
            // and never over a subtitle the user picked themselves.
            val secondarySeed =
                if (
                    resolved == null &&
                    searchScope == AutoSyncCandidateScope.STARTUP_SEARCH &&
                    (
                        analysisOutcome == null ||
                            analysisOutcome == AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE ||
                            analysisOutcome == AutoSyncAnalysisOutcome.NO_FIT ||
                            analysisOutcome == AutoSyncAnalysisOutcome.INCONCLUSIVE
                        )
                ) {
                    secondaryLanguageSearchSeed(
                        candidates = candidates,
                        selectedUrl = url,
                        searchedLanguage =
                            candidates.firstOrNull { it.url == url }
                                ?.language
                                ?.takeIf { it.isNotBlank() }
                                ?: searchLanguage,
                        secondaryLanguage = getSecondaryLanguage(),
                    )
                } else {
                    null
                }
<<<<<<< GRACIE
            if (secondarySeed != null) {
                searchLanguage = secondarySeed.language
                resolved = AutomaticSubtitleSync.findTimelineRetime(
                    sourceKey = sourceUrl,
                    sourceHeaders = sourceHeaders,
                    selectedSubtitleUrl = secondarySeed.url,
                    selectedSubtitleHeaders = getSubtitleHeaders(secondarySeed.url),
                    preferredLanguage = searchLanguage,
                    alternativeSubtitles = candidates,
                    alternativeSubtitlesProvider = { candidates },
                    continueDebugSession = true,
                )
                val matched = resolved != null
                val secondaryLanguage = searchLanguage
                AutoSyncDebugLog.info {
                    "secondaryLanguage=$secondaryLanguage matched=$matched"
||||||| NUVIO-1.1.0-beta.2
                currentCoroutineContext().ensureActive()
                if (token != operationToken) return@launch
                if (resolved == null) {
                    restoreOriginalIfRelevant()
                    showNoFit(token, outcome)
                    return@launch
=======
                currentCoroutineContext().ensureActive()
                if (token != operationToken) return@launch
                if (resolved == null) {
                    restoreOriginalIfRelevant()
                    val audioTakesOver = outcome != AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE &&
                        fallback?.takeOver(url) == true
                    if (!audioTakesOver) {
                        fallback?.disarm()
                        AutoSyncSyncedSubtitle.mark(url, outcome.toFailureState())
                    }
                    return@launch
>>>>>>> NUVIO-1.1.0-beta.4
                }
            }

<<<<<<< GRACIE
            if (resolved == null) {
                restoreOriginalSubtitleIfSidecarFailed()
                // Original timing kept: sync it to the audio instead, when AutoSync found nothing
                // to align to or only a weak match (not when the subtitle itself failed to load).
                val audioTakesOver =
                    if (
                        analysisOutcome != AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE &&
                        sidecar.activeSidecarSubtitleKey == url
                    ) {
                        audioFallback.takeOver(url)
                    } else {
                        audioFallback.disarm()
                        false
                    }
                if (AutoSyncDebugLog.ENABLED) {
                    AutoSyncDebugLog.finishAndCopy(
                        context = context,
                        decision = "REJECT V2 - original sidecar timing kept",
||||||| NUVIO-1.1.0-beta.2
                val chosenUrl = resolved.subtitleUrl
                val tolerance = AutoSyncPreferencesRepository.syncToleranceMs.value
                val withinTolerance = tolerance > 0 && chosenUrl == url &&
                    resolved.timeline.maxAlignmentShiftMs() <= tolerance
                val applied = when {
                    withinTolerance -> sidecar.activeSidecarSubtitleKey == url
                    chosenUrl == url -> applyAutoSyncSidecarTimeline(sidecar, url, resolved.timeline)
                    sidecar.activeSidecarSubtitleKey == null && sidecar.startSidecarAddonSubtitle(
                        url = chosenUrl,
                        headers = resolved.subtitleHeaders,
                        useLibass = useLibass,
                        rawBodyLoader = resolved.subtitleBody?.let { body -> suspend { body } },
                    ) -> applyAutoSyncSidecarTimeline(sidecar, chosenUrl, resolved.timeline)
                    else -> replaceAutoSyncSidecarSubtitle(
                        sidecar = sidecar,
                        expectedCurrentUrl = url,
                        url = chosenUrl,
                        headers = resolved.subtitleHeaders,
                        rawBody = resolved.subtitleBody,
                        useLibass = useLibass,
                        timeline = resolved.timeline,
=======
                fallback?.disarm()
                val chosenUrl = resolved.subtitleUrl
                val tolerance = AutoSyncPreferencesRepository.syncToleranceMs.value
                val withinTolerance = tolerance > 0 && chosenUrl == url &&
                    resolved.timeline.maxAlignmentShiftMs() <= tolerance
                val applied = when {
                    withinTolerance -> sidecar.activeSidecarSubtitleKey == url
                    chosenUrl == url -> applyAutoSyncSidecarTimeline(sidecar, url, resolved.timeline)
                    sidecar.activeSidecarSubtitleKey == null && sidecar.startSidecarAddonSubtitle(
                        url = chosenUrl,
                        headers = resolved.subtitleHeaders,
                        useLibass = useLibass,
                        rawBodyLoader = resolved.subtitleBody?.let { body -> suspend { body } },
                    ) -> applyAutoSyncSidecarTimeline(sidecar, chosenUrl, resolved.timeline)
                    else -> replaceAutoSyncSidecarSubtitle(
                        sidecar = sidecar,
                        expectedCurrentUrl = url,
                        url = chosenUrl,
                        headers = resolved.subtitleHeaders,
                        rawBody = resolved.subtitleBody,
                        useLibass = useLibass,
                        timeline = resolved.timeline,
>>>>>>> NUVIO-1.1.0-beta.4
                    )
                }
<<<<<<< GRACIE
                showToast(if (audioTakesOver) AutoSyncBubbleKind.Working else AutoSyncBubbleKind.Failure) {
                    if (audioTakesOver) {
                        getString(Res.string.autosync_toast_failed_audio_fallback)
                    } else {
                        buildAutoSyncFailureToast(analysisOutcome)
                    }
                }
                return@launch
            }

            val chosenUrl = resolved.subtitleUrl
            val timeline = resolved.timeline
            // A confident match whose whole-film correction is within the user's tolerance keeps
            // the selected subtitle's original timing instead of retiming it.
            val toleranceMs = AutoSyncPreferencesRepository.syncToleranceMs.value
            val withinToleranceMs = toleranceMs.takeIf {
                it > 0 && chosenUrl == url && timeline.maxAlignmentShiftMs() <= it
            }
            val applied = if (withinToleranceMs != null) {
                sidecar.activeSidecarSubtitleKey == url
            } else if (chosenUrl == url) {
                applyAutoSyncSidecarTimeline(
                    sidecar = sidecar,
                    url = url,
                    timeline = timeline,
                )
            } else if (
                sidecar.activeSidecarSubtitleKey == null &&
                sidecar.startSidecarAddonSubtitle(
                    url = chosenUrl,
                    headers = resolved.subtitleHeaders,
                    useLibass = useLibass,
                    rawBodyLoader = resolved.subtitleBody?.let { body ->
                        suspend { body }
                    },
                )
            ) {
                AutoSyncDebugLog.info {
                    "replacement sidecar attached after selected subtitle load failure"
                }
                applyAutoSyncSidecarTimeline(
                    sidecar = sidecar,
                    url = chosenUrl,
                    timeline = timeline,
                )
            } else {
                replaceAutoSyncSidecarSubtitle(
                    sidecar = sidecar,
                    expectedCurrentUrl = url,
                    url = chosenUrl,
                    headers = resolved.subtitleHeaders,
                    rawBody = resolved.subtitleBody,
                    useLibass = useLibass,
                    timeline = timeline,
                )
            }

            audioFallback.disarm()
            if (!applied) {
                restoreOriginalSubtitleIfSidecarFailed()
                if (AutoSyncDebugLog.ENABLED) {
                    AutoSyncDebugLog.finishAndCopy(
                        context = context,
                        decision =
                            if (chosenUrl == url) {
                                "REJECT V2 - sidecar changed or was unavailable before apply"
                            } else {
                                "REJECT V2 replacement - original sidecar preserved"
                            },
                    )
||||||| NUVIO-1.1.0-beta.2
                currentCoroutineContext().ensureActive()
                if (token != operationToken) return@launch
                if (!applied) {
                    restoreOriginalIfRelevant()
                    return@launch
=======
                currentCoroutineContext().ensureActive()
                if (token != operationToken) return@launch
                if (!applied) {
                    restoreOriginalIfRelevant()
                    AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
                    return@launch
>>>>>>> NUVIO-1.1.0-beta.4
                }
                showToast(AutoSyncBubbleKind.Failure) { getString(Res.string.autosync_toast_failed) }
                return@launch
            }

            if (chosenUrl != url) {
                onMimeTypeSelected(PlayerSubtitleUtils.mimeTypeFromUrl(chosenUrl))
<<<<<<< GRACIE
||||||| NUVIO-1.1.0-beta.2
                onSubtitleDelayChanged(0)
                appliedListener?.invoke(chosenUrl, 0)
                AutoSyncSyncedSubtitle.mark(chosenUrl)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (token != operationToken) return@launch
                restoreOriginalIfRelevant()
=======
                onSubtitleDelayChanged(0)
                appliedListener?.invoke(chosenUrl, 0)
                AutoSyncSyncedSubtitle.mark(
                    chosenUrl,
                    if (withinTolerance) AutoSyncState.NOT_NEEDED else AutoSyncState.SYNCED,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                fallback?.disarm()
                if (token != operationToken) return@launch
                restoreOriginalIfRelevant()
                AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
>>>>>>> NUVIO-1.1.0-beta.4
            }
<<<<<<< GRACIE
            onSubtitleDelayChanged(0)
            appliedListener?.invoke(chosenUrl, 0)
            AutoSyncSyncedSubtitle.mark(chosenUrl)

            AutoSyncDebugLog.info {
                "AUTO APPLY V2 sidecar=true bufferPreserved=true " +
                    "externalChanged=${chosenUrl != url} groups=${timeline.groups.size} " +
                    "alignment=${timeline.alignmentSource} " +
                    "targetCoverage=${"%.4f".format(timeline.targetCoverage)} " +
                    "referenceCoverage=${"%.4f".format(timeline.referenceCoverage)} finalDelay=0ms " +
                    "maxShift=${"%.1f".format(timeline.maxAlignmentShiftMs())}ms " +
                    "withinTolerance=${withinToleranceMs != null} toleranceMs=$toleranceMs"
            }
            if (AutoSyncDebugLog.ENABLED) {
                AutoSyncDebugLog.finishAndCopy(
                    context = context,
                    decision =
                        if (withinToleranceMs != null) {
                            "WITHIN TOLERANCE ${withinToleranceMs}ms - original timing kept " +
                                "url=$chosenUrl alignment=${timeline.alignmentSource}"
                        } else {
                            "APPLIED V2 sidecar timeline bufferPreserved=true " +
                                "externalChanged=${chosenUrl != url} url=$chosenUrl " +
                                "alignment=${timeline.alignmentSource}"
                        },
                )
            }
||||||| NUVIO-1.1.0-beta.2
        }
    }
=======
        }.also { activeJob ->
            activeJob.invokeOnCompletion { AutoSyncSyncedSubtitle.end(statusRun) }
        }
    }
>>>>>>> NUVIO-1.1.0-beta.4

<<<<<<< GRACIE
            showToast(AutoSyncBubbleKind.Success) {
                getString(
                    when {
                        chosenUrl != url -> Res.string.autosync_toast_synced_replaced
                        withinToleranceMs != null -> Res.string.autosync_toast_in_sync
                        else -> Res.string.autosync_toast_synced
                    },
                )
            }
            Log.i(
                TAG,
                "applied selected=$url chosen=$chosenUrl alignment=${timeline.alignmentSource}",
            )
        }
    }

||||||| NUVIO-1.1.0-beta.2
    /** Only a confirmed no-fit is worth telling the viewer; every other failure stays silent. */
    private fun showNoFit(token: Long, outcome: AutoSyncAnalysisOutcome?) {
        if (outcome == AutoSyncAnalysisOutcome.NO_FIT) showFailure(token, Res.string.autosync_toast_no_fit)
    }

    /**
     * ASS/SSA add-on subtitles drawn by libass. Nuvio loads the original as usual and libass keeps
     * showing it while the analysis runs. A confident result is applied by loading a copy whose
     * timestamps are rewritten into libass's track for it ([AutoSyncLibassSubtitles]), so styling is
     * kept and the media source is not reloaded.
     *
     * The startup search tries ASS/SSA candidates first, so the styling is kept whenever one fits.
     * Only when none does are the other formats tried; a fitting SRT/VTT is then attached through
     * Nuvio's sidecar and retimed there, and the ASS subtitle is put back if that fails. A synced
     * subtitle without styling beats a styled one that is out of sync.
     */
=======
    /**
     * ASS/SSA add-on subtitles drawn by libass. Nuvio loads the original as usual and libass keeps
     * showing it while the analysis runs. A confident result is applied by loading a copy whose
     * timestamps are rewritten into libass's track for it ([AutoSyncLibassSubtitles]), so styling is
     * kept and the media source is not reloaded.
     *
     * The startup search tries ASS/SSA candidates first, so the styling is kept whenever one fits.
     * Only when none does are the other formats tried; a fitting SRT/VTT is then attached through
     * Nuvio's sidecar and retimed there, and the ASS subtitle is put back if that fails. A synced
     * subtitle without styling beats a styled one that is out of sync.
     */
>>>>>>> NUVIO-1.1.0-beta.4
    private fun startLibass(
        token: Long,
        url: String,
        candidateScope: AutoSyncCandidateScope,
        subtitleHeaders: Map<String, String>,
        subtitleLanguage: String?,
        assHandler: AssHandler,
        attach: (String) -> Unit,
    ) {
        attach(url)
        EmbeddedSubtitleTimelineLoader.prefetch(scope, sourceUrl, sourceHeaders)
        fun isAss(candidateUrl: String) =
            PlayerSubtitleUtils.mimeTypeFromUrl(candidateUrl) == MimeTypes.TEXT_SSA

        val statusRun = AutoSyncSyncedSubtitle.start(url)

        job = scope.launch {
            try {
                var outcome: AutoSyncAnalysisOutcome? = null
                var searchScope = candidateScope
                suspend fun search(ass: Boolean): AutoSyncResolvedTimeline? {
                    val pool = { candidates.filter { isAss(it.url) == ass } }
                    return AutomaticSubtitleSync.findTimelineRetime(
                        sourceKey = sourceUrl,
                        sourceHeaders = sourceHeaders,
                        selectedSubtitleUrl = url,
                        selectedSubtitleHeaders = subtitleHeaders,
                        preferredLanguage = subtitleLanguage,
                        alternativeSubtitles = searchScope.alternativeCandidates(pool()),
                        alternativeSubtitlesProvider = if (searchScope.usesAlternativeProvider) pool else null,
                        onAnalysisOutcome = { outcome = it },
                    )
                }
                var resolved = search(ass = true)
                // The restored subtitle does not fit: look for another one that does.
                if (
                    resolved == null && token == libassOperationToken &&
                    candidateScope.searchAfterSelectedFailed(outcome)
                ) {
                    searchScope = AutoSyncCandidateScope.STARTUP_SEARCH
                    resolved = search(ass = true)
                }
                // No ASS/SSA fits: try the other formats, unless the video has nothing to compare with.
                if (
                    resolved == null && searchScope.usesAlternativeProvider &&
                    token == libassOperationToken &&
                    outcome != AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS &&
                    outcome != AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE &&
                    candidates.any { !isAss(it.url) }
                ) {
                    resolved = search(ass = false)
                }
                currentCoroutineContext().ensureActive()
                if (token != libassOperationToken) return@launch
                if (resolved == null) {
<<<<<<< GRACIE
                    showToast(AutoSyncBubbleKind.Failure) { buildAutoSyncFailureToast(outcome) }
||||||| NUVIO-1.1.0-beta.2
                    showNoFit(token, outcome)
=======
                    AutoSyncSyncedSubtitle.mark(url, outcome.toFailureState())
>>>>>>> NUVIO-1.1.0-beta.4
                    return@launch
                }

                val chosenUrl = resolved.subtitleUrl
                if (!isAss(chosenUrl)) {
                    // Nuvio's own switch shows the SRT/VTT through the sidecar; retime it there.
                    attach(chosenUrl)
                    if (!applyAutoSyncSidecarTimeline(sidecar, chosenUrl, resolved.timeline)) {
<<<<<<< GRACIE
                        if (token == libassOperationToken) {
                            attach(url)
                            showToast(AutoSyncBubbleKind.Failure) { getString(Res.string.autosync_toast_failed) }
                        }
||||||| NUVIO-1.1.0-beta.2
                        if (token == operationToken) attach(url)
=======
                        if (token == operationToken) {
                            attach(url)
                            AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
                        }
>>>>>>> NUVIO-1.1.0-beta.4
                        return@launch
                    }
                    onMimeTypeSelected(PlayerSubtitleUtils.mimeTypeFromUrl(chosenUrl))
                    onSubtitleDelayChanged(0)
                    appliedListener?.invoke(chosenUrl, 0)
<<<<<<< GRACIE
                    AutoSyncSyncedSubtitle.mark(chosenUrl)
                    showToast(AutoSyncBubbleKind.Success) { getString(Res.string.autosync_toast_synced_replaced) }
||||||| NUVIO-1.1.0-beta.2
                    AutoSyncSyncedSubtitle.mark(chosenUrl)
=======
                    AutoSyncSyncedSubtitle.mark(chosenUrl, AutoSyncState.SYNCED)
>>>>>>> NUVIO-1.1.0-beta.4
                    return@launch
                }
                val tolerance = AutoSyncPreferencesRepository.syncToleranceMs.value
                val withinTolerance = tolerance > 0 && chosenUrl == url &&
                    resolved.timeline.maxAlignmentShiftMs() <= tolerance
                if (!withinTolerance) {
                    val body = resolved.subtitleBody ?: AutomaticSubtitleSync.downloadSubtitleBody(
                        url = chosenUrl,
                        headers = resolved.subtitleHeaders.ifEmpty { getSubtitleHeaders(chosenUrl) },
                        languageHint = subtitleLanguage,
                    )
                    val retimed = withContext(autoSyncCpuDispatcher) {
                        AutoSyncSubtitleTextRetimer.retime(body, resolved.timeline)
<<<<<<< GRACIE
                    } ?: run {
                        showToast(AutoSyncBubbleKind.Failure) { getString(Res.string.autosync_toast_failed) }
                        return@launch
                    }
||||||| NUVIO-1.1.0-beta.2
                    } ?: return@launch
=======
                    } ?: run {
                        if (token == operationToken) AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
                        return@launch
                    }
>>>>>>> NUVIO-1.1.0-beta.4
                    currentCoroutineContext().ensureActive()
                    if (token != libassOperationToken) return@launch
                    val trackId = addonSubtitleTrackId(chosenUrl)
                    if (chosenUrl == url) {
                        AutoSyncLibassSubtitles.apply(assHandler, trackId, retimed)
                    } else {
                        // Nuvio's own switch loads the chosen subtitle; libass gets the synced copy.
                        AutoSyncLibassSubtitles.remember(assHandler, trackId, retimed)
                        attach(chosenUrl)
                    }
                }
                onSubtitleDelayChanged(0)
                appliedListener?.invoke(chosenUrl, 0)
<<<<<<< GRACIE
                AutoSyncSyncedSubtitle.mark(chosenUrl)
                showToast(AutoSyncBubbleKind.Success) { getString(Res.string.autosync_toast_synced) }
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
                if (token == libassOperationToken) showToast(AutoSyncBubbleKind.Failure) { getString(Res.string.autosync_toast_failed) }
||||||| NUVIO-1.1.0-beta.2
                // Technical failures stay silent: libass keeps showing the original subtitle.
=======
                if (token == operationToken) AutoSyncSyncedSubtitle.mark(url, AutoSyncState.FAILED)
>>>>>>> NUVIO-1.1.0-beta.4
            }
        }.also { activeJob ->
            activeJob.invokeOnCompletion { AutoSyncSyncedSubtitle.end(statusRun) }
        }
    }
}

/** Why AutoSync kept the original timing, in the fewest words that still help the viewer. */
private suspend fun buildAutoSyncFailureToast(analysisOutcome: AutoSyncAnalysisOutcome?): String =
    getString(
        when (analysisOutcome) {
            AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS,
            AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE,
            -> Res.string.autosync_toast_failed_no_reference
            AutoSyncAnalysisOutcome.NO_FIT -> Res.string.autosync_toast_no_fit
            AutoSyncAnalysisOutcome.INCONCLUSIVE,
            AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE,
            null,
            -> Res.string.autosync_toast_failed
        },
    )
