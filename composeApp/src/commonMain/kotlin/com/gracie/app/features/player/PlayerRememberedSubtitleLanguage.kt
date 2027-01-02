package com.gracie.app.features.player

/**
 * Último idioma de subtítulo que la persona eligió a mano en el reproductor (de cualquier serie).
 * Se guarda con el mismo almacén de preferencias por contenido, bajo una clave reservada que
 * nunca coincide con un id de película o serie.
 */
private const val RememberedSubtitleLanguageStorageKey = "__last_subtitle_language__"

/** Clave de los idiomas de Ajustes: si ella los cambia, el idioma recordado deja de valer. */
internal fun rememberedSubtitleSettingsKey(settings: PlayerSettingsUiState): String =
    "${settings.preferredSubtitleLanguage}|${settings.secondaryPreferredSubtitleLanguage.orEmpty()}"

internal fun loadRememberedSubtitleLanguage(settingsKey: String): String? {
    val saved = PlayerTrackPreferenceStorage.load(RememberedSubtitleLanguageStorageKey) ?: return null
    if (saved.subtitleName != settingsKey) return null
    return usableRememberedSubtitleLanguage(saved.subtitleLanguage)
}

/** Guarda el idioma de una elección manual. Idiomas vacíos o desconocidos se ignoran (no borran el anterior). */
internal fun rememberSubtitleLanguageChoice(language: String?, settingsKey: String) {
    val usable = usableRememberedSubtitleLanguage(language) ?: return
    PlayerTrackPreferenceStorage.save(
        RememberedSubtitleLanguageStorageKey,
        PersistedPlayerTrackPreference(subtitleLanguage = usable, subtitleName = settingsKey),
    )
}

internal fun usableRememberedSubtitleLanguage(language: String?): String? =
    normalizeLanguageCode(language)?.takeUnless { code ->
        code == "und" || code == "unk" || code == "unknown" ||
            code == SubtitleLanguageOption.NONE ||
            code == SubtitleLanguageOption.FORCED ||
            code == SubtitleLanguageOption.DEVICE ||
            code == AudioLanguageOption.DEFAULT
    }

/** Pone el idioma recordado de primero; el resto de la lista queda igual como respaldo. */
internal fun withRememberedSubtitleLanguage(targets: List<String>, remembered: String?): List<String> {
    val first = usableRememberedSubtitleLanguage(remembered) ?: return targets
    return (listOf(first) + targets).distinctBy { normalizeLanguageCode(it) ?: it }
}
