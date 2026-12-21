package com.nuvio.app.features.player

import com.nuvio.app.features.subtitlesync.AutoSyncOverride
import com.nuvio.app.features.subtitlesync.AutoSyncPlayerController
import com.nuvio.app.features.subtitlesync.AutoSyncSubtitleCandidate

internal fun PlayerEngineController.setAutoSyncContent(
    contentType: String?,
    videoId: String?,
) {
    val autoSync = this as? AutoSyncPlayerController ?: return
    if (contentType != null && videoId != null) autoSync.setAutoSyncContent(contentType, videoId)
}

internal fun PlayerEngineController.setAutoSyncSubtitleCandidates(
    candidates: List<AutoSyncSubtitleCandidate>,
) {
    (this as? AutoSyncPlayerController)?.setAutoSyncSubtitleCandidates(candidates)
}

internal fun PlayerEngineController.setSubtitleUriWithAutoSync(url: String) {
    val autoSync = this as? AutoSyncPlayerController
    if (autoSync != null) {
        autoSync.setSubtitleUriWithAutoSync(url)
    } else {
        setSubtitleUri(url)
    }
}

internal fun PlayerEngineController.setSubtitleUriWithSelectedAutoSync(url: String) {
    val autoSync = this as? AutoSyncPlayerController
    if (autoSync != null) {
        autoSync.setSubtitleUriWithSelectedAutoSync(url)
    } else {
        setSubtitleUri(url)
    }
}

internal fun PlayerEngineController.setAutoSyncAppliedListener(
    listener: ((subtitleUrl: String, delayMs: Int) -> Unit)?,
) {
    (this as? AutoSyncPlayerController)?.setAutoSyncAppliedListener(listener)
}

internal fun PlayerEngineController.setAutoSyncOverrides(overrides: Map<String, AutoSyncOverride>) {
    (this as? AutoSyncPlayerController)?.setAutoSyncOverrides(overrides)
}
