package com.gracie.app.features.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

object SubtitleForwarder {

    /**
     * Fetches addon subtitles for the given content and filters them by the user's
     * preferred and secondary language. Returns null on failure or timeout for
     * graceful degradation (external player launches without subtitles).
     *
     * Note: this path does **not** trigger lazy hash computation. The caller passes
     * whatever extras are already available (from [StreamBehaviorHints]). Computing
     * the hash would add latency that is unacceptable for the external-player launch
     * flow, which is already bounded by [timeoutMs].
     */
    suspend fun fetchForExternalPlayer(
        type: String,
        videoId: String,
        preferredLanguage: String,
        secondaryLanguage: String?,
        extras: SubtitleRequestExtras? = null,
        timeoutMs: Long = 10_000L,
    ): List<SubtitleInput>? {
        return try {
            SubtitleRepository.fetchAddonSubtitles(type, videoId, extras)

            // Si un add-on tarda demasiado, se usan los subtítulos que ya llegaron de los demás.
            withTimeoutOrNull(timeoutMs) {
                SubtitleRepository.isLoading.first { !it }
            }

            val allSubtitles = SubtitleRepository.addonSubtitles.value

            val filtered = allSubtitles.filter { subtitle ->
                languageMatchesPreference(subtitle.language, preferredLanguage) ||
                    (secondaryLanguage != null &&
                        languageMatchesPreference(subtitle.language, secondaryLanguage))
            }

            filtered.map { subtitle ->
                SubtitleInput(
                    url = subtitle.url,
                    name = subtitle.display,
                    lang = subtitle.language,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }
}
