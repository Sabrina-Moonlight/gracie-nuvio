package com.gracie.app.features.player

import co.touchlab.kermit.Logger
import com.gracie.app.features.addons.AddonRepository
import com.gracie.app.features.addons.enabledAddons
import com.gracie.app.features.debrid.DebridSettingsRepository
import com.gracie.app.features.debrid.DirectDebridPlayableResult
import com.gracie.app.features.debrid.DirectDebridPlaybackResolver
import com.gracie.app.features.streams.StreamAutoPlaySelector
import com.gracie.app.core.ui.NuvioToastController
import com.gracie.app.features.streams.StreamItem
import com.gracie.app.features.usenet.UsenetPlayback
import com.gracie.app.isIos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val SOURCE_FALLBACK_POLL_COUNT = 30
private const val SOURCE_FALLBACK_POLL_INTERVAL_MS = 500L
/** Cuántos enlaces más del mismo add-on se prueban antes de mostrar el error. */
private const val ADDON_LINK_FALLBACK_MAX = 5

private val log = Logger.withTag("PlayerSourceFallback")

/**
 * Plays [stream] at [url] in place of the current source. Before playback has started the
 * pending resume position is kept, otherwise playback continues from the current position.
 */
internal fun PlayerScreenRuntime.playReplacementSource(stream: StreamItem, url: String, videoId: String) {
    if (playerSettingsUiState.streamReuseLastLinkEnabled) {
        saveDirectStreamForReuse(stream, url, videoId, activeSeasonNumber, activeEpisodeNumber)
    }
    if (activeSourceUrl == autoSelectedSourceUrl) autoSelectedSourceUrl = url
    continueFrom(reachedPositionMs())
    flushWatchProgress()
    stopActiveP2pStream()
    // A newer engine session has already replaced it; otherwise the source it played is left.
    UsenetPlayback.release(activeSourceUrl)
    externalSubtitles = stream.externalSubtitles
    activeSourceUrl = url
    activeSourceAudioUrl = null
    activeSourceHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request)
    activeSourceResponseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response)
    activeStreamType = stream.streamType
    activeSourceIdentityKey = stream.playerSourceIdentityKey() ?: activeSourceIdentityKey
    activeSourceFilename = stream.behaviorHints.filename
    activeStreamTitle = stream.streamLabel
    activeStreamSubtitle = stream.streamSubtitle
    activeStreamFilename = streamPlaybackFilename(stream, url)
    activeProviderName = stream.addonName
    activeProviderAddonId = stream.addonId
    activeStream = stream
    currentStreamBingeGroup = stream.behaviorHints.bingeGroup
    activeSubtitleExtras = SubtitleRequestExtras.from(stream.behaviorHints, url)
    currentStreamFilename = stream.behaviorHints.filename
    currentStreamInfoHash = stream.infoHash
    showSourcesPanel = false
    controlsVisible = true
}

/** Shows [message] as the playback error unless the next matching source is tried instead. */
internal fun PlayerScreenRuntime.showErrorUnlessSourceFallback(message: String?) {
    if (tryNextUsenetReleaseAfterError(message)) return
    if (tryFallbackToNextSourceAfterError(message)) return
    if (tryNextAddonLinkAfterError(message)) return
    errorMessage = message
    controlsVisible = !playerControlsLocked
}

/**
 * Gracie: al cambiar de fuente o episodio se detiene la búsqueda automática del video anterior.
 * Si siguiera viva, pisaría la elección o se tragaría el error de la fuente nueva.
 */
internal fun PlayerScreenRuntime.cancelSourceFallbacks() {
    sourceFallbackJob?.cancel()
    usenetFallbackJob?.cancel()
}

/**
 * When the engine gave up on the Usenet release playing now, plays the next release of its
 * automatic Usenet fallback, from the current position. It applies to releases the user picked
 * too, and only while Automatic Usenet fallback is on.
 *
 * Returns `true` when a fallback was started and the error must not be shown yet.
 */
internal fun PlayerScreenRuntime.tryNextUsenetReleaseAfterError(message: String?): Boolean {
    if (usenetFallbackJob?.isActive == true) return true
    val failedUrl = activeSourceUrl
    if (!UsenetPlayback.failedForGood(failedUrl)) return false
    val session = usenetFallbackSession?.takeIf { it.ownsPlayback(failedUrl) }
        ?: UsenetPlayback.takeFallback(failedUrl)?.also { usenetFallbackSession = it }
        ?: return false
    if (!session.canFallbackFrom(failedUrl)) return false
    val videoId = activeVideoId ?: return false
    val season = activeSeasonNumber
    val episode = activeEpisodeNumber
    session.playbackFailed()
    errorMessage = null

    usenetFallbackJob = scope.launch {
        val next = session.resolveNext { candidate, attempt ->
            NuvioToastController.show(UsenetPlayback.nextReleaseMessage(attempt, session.lastFailureReason))
            UsenetPlayback.prepare(candidate, season, episode)
        }
        // The user switched source or left meanwhile; that choice wins.
        if (activeSourceUrl != failedUrl || usenetFallbackSession !== session) return@launch
        val url = next?.playableDirectUrl
        if (next == null || url.isNullOrBlank()) {
            errorMessage = UsenetPlayback.exhaustedMessage(session, otherwise = message)
            controlsVisible = !playerControlsLocked
            return@launch
        }
        log.i { "Usenet release failed, falling back to the next release from ${next.addonName}" }
        playReplacementSource(next, url, videoId)
    }
    return true
}

/**
 * When the auto-selected source fails before playback starts, quietly plays the next source that
 * auto source selection would pick, up to the configured number of further sources. It never
 * applies to a source the user picked, and it excludes the engine switch on error.
 *
 * Returns `true` when a fallback was started and the error must not be shown yet.
 */
internal fun PlayerScreenRuntime.tryFallbackToNextSourceAfterError(message: String?): Boolean {
    if (sourceFallbackJob?.isActive == true) return true
    val settings = playerSettingsUiState
    if (!settings.streamAutoPlayFallbackActive) return false
    if (!isIos && settings.autoSwitchPlaybackEngineOnError) return false
    if (initialLoadCompleted) return false
    val failedUrl = activeSourceUrl
    if (failedUrl.isBlank() || failedUrl != autoSelectedSourceUrl) return false
    if (sourceFallbackAttempts >= settings.streamAutoPlayFallbackMaxSources) return false
    val videoId = activeVideoId ?: return false

    activeStream?.playerSourceIdentityKey()?.let(sourceFallbackTriedKeys::add)
    val failedInfoHash = activeStream?.p2pInfoHash ?: currentStreamInfoHash
    val failedAddonId = activeProviderAddonId
    val season = activeSeasonNumber
    val episode = activeEpisodeNumber
    errorMessage = null

    sourceFallbackJob = scope.launch {
        try {
            // Joins the shared source search, so results the stream screen already found are reused.
            PlayerStreamsRepository.loadSources(
                type = contentType ?: parentMetaType,
                parentMetaId = parentMetaId,
                videoId = videoId,
                season = season,
                episode = episode,
            )
            var polls = 0
            while (sourceFallbackAttempts < playerSettingsUiState.streamAutoPlayFallbackMaxSources) {
                val state = PlayerStreamsRepository.sourceState.value
                val next = nextSourceFallbackCandidate(
                    streams = state.groups.flatMap { it.streams },
                    settings = playerSettingsUiState,
                    triedKeys = sourceFallbackTriedKeys,
                    failedAddonId = failedAddonId,
                    failedInfoHash = failedInfoHash,
                )
                if (next == null) {
                    val searchDone = state.emptyStateReason != null || (!state.isAnyLoading && state.groups.isNotEmpty())
                    if (searchDone || polls >= SOURCE_FALLBACK_POLL_COUNT) break
                    delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
                    polls++
                    continue
                }
                next.playerSourceIdentityKey()?.let(sourceFallbackTriedKeys::add)
                sourceFallbackAttempts++

                val playable = if (next.needsUsenetPreparation) {
                    try {
                        UsenetPlayback.prepare(next, season, episode)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // The engine remembered a release that cannot play; the next one is tried.
                        null
                    }
                } else {
                    when (val resolved = DirectDebridPlaybackResolver.resolveToPlayableStream(next, season, episode)) {
                        is DirectDebridPlayableResult.Success -> resolved.stream
                        else -> null
                    }
                }
                // Gracie: si mientras tanto se eligió otra fuente, gana esa elección.
                ensureActive()
                if (activeSourceUrl != failedUrl) return@launch
                val url = playable?.playableDirectUrl
                if (playable == null || url.isNullOrBlank() || url == failedUrl) {
                    log.d { "Fallback source from ${next.addonName} has no playable link, trying the next one" }
                    continue
                }
                log.i { "Source failed to start, falling back to ${playable.streamLabel} from ${playable.addonName}" }
                playReplacementSource(playable, url, videoId)
                return@launch
            }
        } finally {
            PlayerStreamsRepository.stopSourcesLoading()
        }
        if (activeSourceUrl != failedUrl) return@launch
        // The last source that failed may have been saved for reuse.
        removeFailedStreamFromCache()
        errorMessage = message
        controlsVisible = !playerControlsLocked
    }
    return true
}

/**
 * Gracie: si un enlace http(s) de un add-on da error de reproducción (elegido a mano o no, antes o
 * durante el video), sigue con el siguiente enlace de ese add-on desde la misma posición.
 *
 * Devuelve `true` si se está probando otro y el error todavía no se debe mostrar.
 */
internal fun PlayerScreenRuntime.tryNextAddonLinkAfterError(message: String?): Boolean {
    if (sourceFallbackJob?.isActive == true) return true
    val failedUrl = activeSourceUrl
    if (!failedUrl.startsWith("http", ignoreCase = true) || activeTorrentInfoHash != null) return false
    if (sourceFallbackAttempts >= ADDON_LINK_FALLBACK_MAX) return false
    val addonId = activeProviderAddonId?.takeIf { it.isNotBlank() } ?: return false
    val videoId = activeVideoId ?: return false
    val season = activeSeasonNumber
    val episode = activeEpisodeNumber
    val failedKey = activeStream?.playerSourceIdentityKey()
    val failedTitle = activeStreamTitle
    val failedSubtitle = activeStreamSubtitle
    failedKey?.let(sourceFallbackTriedKeys::add)
    removeFailedStreamFromCache()
    errorMessage = null

    sourceFallbackJob = scope.launch {
        var next: StreamItem? = null
        try {
            PlayerStreamsRepository.loadSources(
                type = contentType ?: parentMetaType,
                parentMetaId = parentMetaId,
                videoId = videoId,
                season = season,
                episode = episode,
            )
            var polls = 0
            while (true) {
                val state = PlayerStreamsRepository.sourceState.value
                val group = state.groups.filter { it.addonId == addonId }
                next = nextAddonLinkCandidate(
                    streams = group.flatMap { it.streams },
                    failedUrl = failedUrl,
                    failedKey = failedKey,
                    failedTitle = failedTitle,
                    failedSubtitle = failedSubtitle,
                    triedKeys = sourceFallbackTriedKeys,
                )
                val searchDone = state.emptyStateReason != null ||
                    (group.isNotEmpty() && group.none { it.isLoading }) ||
                    (!state.isAnyLoading && state.groups.isNotEmpty())
                if (next != null || searchDone || polls >= SOURCE_FALLBACK_POLL_COUNT) break
                delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
                polls++
            }
        } finally {
            PlayerStreamsRepository.stopSourcesLoading()
        }
        // Si mientras tanto se eligió otra fuente, gana esa elección.
        if (activeSourceUrl != failedUrl) return@launch
        val stream = next
        val url = stream?.playableDirectUrl
        if (stream == null || url == null) {
            errorMessage = message
            controlsVisible = !playerControlsLocked
            return@launch
        }
        stream.playerSourceIdentityKey()?.let(sourceFallbackTriedKeys::add)
        sourceFallbackAttempts++
        log.i { "Link failed, trying the next one from ${stream.addonName}" }
        playReplacementSource(stream, url, videoId)
    }
    return true
}

/**
 * El enlace http(s) que sigue al que falló en la lista del add-on; al llegar al final vuelve a los
 * de arriba que no se hayan probado. El que falló se reconoce por dirección, identidad o nombre
 * (el add-on puede dar una dirección nueva cada vez que se le pregunta).
 */
internal fun nextAddonLinkCandidate(
    streams: List<StreamItem>,
    failedUrl: String,
    failedKey: String?,
    failedTitle: String?,
    failedSubtitle: String?,
    triedKeys: Set<String>,
): StreamItem? {
    var failedIndex = streams.indexOfFirst {
        it.playableDirectUrl == failedUrl || (failedKey != null && it.playerSourceIdentityKey() == failedKey)
    }
    if (failedIndex < 0) {
        failedIndex = streams.indexOfFirst { it.streamLabel == failedTitle && it.streamSubtitle == failedSubtitle }
    }
    val ordered = if (failedIndex < 0) {
        streams
    } else {
        streams.drop(failedIndex + 1) + streams.take(failedIndex)
    }
    return ordered.firstOrNull { stream ->
        val url = stream.playableDirectUrl
        val key = stream.playerSourceIdentityKey()
        url != null && url.startsWith("http", ignoreCase = true) && url != failedUrl &&
            !stream.needsUsenetPreparation && (key == null || key !in triedKeys)
    }
}

/**
 * The best stream auto source selection would pick from [streams], leaving out the sources
 * already tried and other copies of the torrent that failed.
 */
internal fun nextSourceFallbackCandidate(
    streams: List<StreamItem>,
    settings: PlayerSettingsUiState,
    triedKeys: Set<String>,
    failedAddonId: String? = null,
    failedInfoHash: String? = null,
    installedAddonNames: Set<String> = AddonRepository.uiState.value.addons.enabledAddons().map { it.displayTitle }.toSet() +
        UsenetPlayback.autoPlayAddonNames(),
    debridEnabled: Boolean = DebridSettingsRepository.snapshot().canResolvePlayableLinks,
    activeResolverProviderId: String? = DebridSettingsRepository.snapshot().activeResolverProviderId,
): StreamItem? {
    val untried = streams.filterNot { stream ->
        val key = stream.playerSourceIdentityKey()
        (key != null && key in triedKeys) ||
            (failedInfoHash != null && stream.addonId == failedAddonId &&
                stream.p2pInfoHash.equals(failedInfoHash, ignoreCase = true))
    }
    return StreamAutoPlaySelector.evaluateAutoPlayStream(
        streams = untried,
        mode = settings.streamAutoPlayMode,
        regexPattern = settings.streamAutoPlayRegex,
        source = settings.streamAutoPlaySource,
        installedAddonNames = installedAddonNames,
        selectedAddons = settings.streamAutoPlaySelectedAddons,
        selectedPlugins = settings.streamAutoPlaySelectedPlugins,
        debridEnabled = debridEnabled,
        activeResolverProviderId = activeResolverProviderId,
    ).readyStreams.firstOrNull()
}
