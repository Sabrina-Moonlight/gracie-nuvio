package com.nuvio.app.features.player

import com.nuvio.app.features.subtitlesync.AutoSyncPlayerController
import com.nuvio.app.features.subtitlesync.AutoSyncSubtitleCandidate

internal fun PlayerEngineController.setAutoSyncContent(
    contentType: String?,
    videoId: String?,
    filename: String? = null,
) {
<<<<<<< GRACIE
    val autoSync = this as? AutoSyncPlayerController ?: return
    if (contentType != null && videoId != null) autoSync.setAutoSyncContent(contentType, videoId)
||||||| NUVIO-1.1.0-beta.11
    (this as? AutoSyncPlayerController)?.setAutoSyncContent(contentType, videoId)
=======
    (this as? AutoSyncPlayerController)?.setAutoSyncContent(contentType, videoId, filename)
>>>>>>> NUVIO-1.1.0-beta.12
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
