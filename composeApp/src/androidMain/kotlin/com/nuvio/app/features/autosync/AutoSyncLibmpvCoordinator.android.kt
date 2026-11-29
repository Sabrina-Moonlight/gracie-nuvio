package com.nuvio.app.features.autosync

import android.content.Context
<<<<<<< GRACIE
import com.nuvio.app.features.autosync.bubble.AutoSyncBubbleKind
import com.nuvio.app.features.autosync.bubble.showAutoSyncMessage
import com.nuvio.app.features.reshaped.livetv.LiveTvPlaybackRegistry
||||||| NUVIO-1.1.0-beta.2
import android.widget.Toast
=======
>>>>>>> NUVIO-1.1.0-beta.4
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.nuvio.app.features.audiosync.AudioSyncFallback
import com.nuvio.app.features.audiosync.MpvAudioSyncHost
import com.nuvio.app.features.streams.StreamSubtitle
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Creates the AutoSync coordinator for one libmpv source and disposes it with that source.
 * Pass the libmpv controller through [AutoSyncMpvCoordinator.wrap] before `onControllerReady`.
 */
@Composable
internal fun rememberLibmpvAutoSyncCoordinator(
    scope: CoroutineScope,
    sourceUrl: String,
    sourceHeaders: Map<String, String>,
    externalSubtitles: List<StreamSubtitle>,
    preferredSubtitleLanguage: String?,
    getMpvHost: () -> MpvAudioSyncHost?,
    onSubtitleDelayChanged: (Int) -> Unit,
): AutoSyncMpvCoordinator {
    val context = LocalContext.current
    val latestExternalSubtitles = rememberUpdatedState(externalSubtitles)
    val latestPreferredLanguage = rememberUpdatedState(preferredSubtitleLanguage)
    val latestGetMpvHost = rememberUpdatedState(getMpvHost)
    val latestOnSubtitleDelayChanged = rememberUpdatedState(onSubtitleDelayChanged)
    val coordinator = remember(sourceUrl, sourceHeaders, scope) {
        val subtitleHeaders: (String) -> Map<String, String> = { subtitleUrl ->
            latestExternalSubtitles.value
                .firstOrNull { it.url == subtitleUrl }
                ?.headers
                .orEmpty()
        }
        AutoSyncMpvCoordinator(
            scope = scope,
            sourceUrl = sourceUrl,
            sourceHeaders = sourceHeaders,
            getSubtitleHeaders = subtitleHeaders,
            getPreferredLanguage = { latestPreferredLanguage.value },
<<<<<<< GRACIE
            platform = AndroidAutoSyncMpvPlatform(context.applicationContext, sourceUrl),
||||||| NUVIO-1.1.0-beta.2
            platform = AndroidAutoSyncMpvPlatform(context.applicationContext),
=======
            platform = AndroidAutoSyncMpvPlatform(context.applicationContext),
            audioFallbackFactory = {
                latestGetMpvHost.value()?.let { host ->
                    AudioSyncFallback.forMpv(
                        context = context.applicationContext,
                        scope = scope,
                        mpvHost = host,
                        sourceUrl = sourceUrl,
                        sourceHeaders = sourceHeaders,
                        getSubtitleHeaders = subtitleHeaders,
                        onSubtitleDelayChanged = { delayMs -> latestOnSubtitleDelayChanged.value(delayMs) },
                    )
                }
            },
>>>>>>> NUVIO-1.1.0-beta.4
        )
    }
    DisposableEffect(coordinator) {
        onDispose { coordinator.dispose() }
    }
    return coordinator
}

private class AndroidAutoSyncMpvPlatform(private val context: Context, private val sourceUrl: String) : AutoSyncMpvPlatform {
    override val isLiveTv: Boolean get() = LiveTvPlaybackRegistry.isLiveTv(sourceUrl)
    override suspend fun writeSubtitleFile(fileName: String, stalePrefix: String, content: String): String? =
        withContext(Dispatchers.IO) {
            val cacheDir = File(context.cacheDir, "subtitles").also { it.mkdirs() }
            val file = File(cacheDir, fileName)
            cacheDir.listFiles { candidate -> candidate.name.startsWith(stalePrefix) && candidate != file }
                ?.forEach { it.delete() }
            file.writeText(content, Charsets.UTF_8)
            file.absolutePath
        }
<<<<<<< GRACIE

    override fun showMessage(kind: AutoSyncBubbleKind, text: String) {
        showAutoSyncMessage(context, kind, text)
    }

    override fun showMessage(text: String) {
        showAutoSyncMessage(context, AutoSyncBubbleKind.Failure, text)
    }
||||||| NUVIO-1.1.0-beta.2

    override fun showMessage(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
=======
>>>>>>> NUVIO-1.1.0-beta.4
}
