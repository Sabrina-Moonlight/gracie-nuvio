package com.gracie.app.features.player

import com.gracie.app.features.subtitlesync.AutoSyncPlayerController
import com.gracie.app.features.subtitlesync.AutoSyncSubtitleCandidate

internal fun PlayerEngineController.setAutoSyncContent(
    contentType: String?,
    videoId: String?,
    filename: String? = null,
) {
    val autoSync = this as? AutoSyncPlayerController ?: return
    // filename lo trae Nuvio 1.1.0-beta.12; el núcleo AutoSync de Gracie aún no lo usa.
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
