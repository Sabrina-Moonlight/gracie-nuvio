package com.gracie.app.features.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import com.gracie.app.features.streams.StreamSubtitle

internal fun startupSubtitleConfigurations(
    subtitles: List<StreamSubtitle>,
): List<MediaItem.SubtitleConfiguration> =
    subtitles.mapNotNull { subtitle ->
        // Los de addon guardados en una descarga no se cargan como pista del video: salen en la lista de addons.
        if (!subtitle.url.isLocalSubtitleUri() || subtitle.isAddon) return@mapNotNull null
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
            .setMimeType(PlayerSubtitleUtils.mimeTypeFromUrl(subtitle.url))
            .setLanguage(subtitle.language)
            .setLabel(subtitle.name ?: subtitle.language)
            .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
            .build()
    }
