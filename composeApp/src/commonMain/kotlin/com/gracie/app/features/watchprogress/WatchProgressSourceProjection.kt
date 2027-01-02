package com.gracie.app.features.watchprogress

import com.gracie.app.features.player.UnfinishedScrobbleMaxPercent
import com.gracie.app.features.tracking.WatchProgressSource
import kotlin.math.abs

/** Cuánto más nuevo puede ser el dato del servidor y seguir siendo la misma reproducción. */
private const val SameViewingToleranceMs = 10 * 60 * 1_000L

internal fun projectWatchProgressSourceEntries(
    source: WatchProgressSource,
    nuvioEntries: Collection<WatchProgressEntry>,
    providerEntries: Collection<WatchProgressEntry>,
    showIdSiblings: Map<String, Set<String>> = emptyMap(),
): List<WatchProgressEntry> = if (source.providerId == null) {
    nuvioEntries.toList()
} else {
    providerEntries.map { it.withUncappedLocalPosition(nuvioEntries, showIdSiblings) }
}

/**
 * Gracie: a Trakt, Simkl y MDBList nunca se les manda más de 79 % si el video no terminó, para que no
 * lo marquen como visto. Al leerlo de vuelta la app se quedaba en 79 %. Si este dispositivo guardó una
 * posición más avanzada de esa misma reproducción, se muestra y se reanuda desde la guardada aquí.
 */
private fun WatchProgressEntry.withUncappedLocalPosition(
    localEntries: Collection<WatchProgressEntry>,
    showIdSiblings: Map<String, Set<String>>,
): WatchProgressEntry {
    val providerPercent = progressFraction * 100f
    if (isCompleted || abs(providerPercent - UnfinishedScrobbleMaxPercent) > 0.5f) return this
    val contentIds = showIdSiblings[parentMetaId].orEmpty() + parentMetaId
    val local = localEntries
        .filter {
            it.seasonNumber == seasonNumber &&
                it.episodeNumber == episodeNumber &&
                (it.parentMetaId in contentIds || it.videoId == videoId)
        }
        .maxByOrNull { it.lastUpdatedEpochMs }
        ?: return this
    val localPercent = local.progressFraction * 100f
    if (
        local.isCompleted ||
        local.durationMs <= 0L ||
        localPercent <= providerPercent + 0.5f ||
        lastUpdatedEpochMs - local.lastUpdatedEpochMs > SameViewingToleranceMs
    ) {
        return this
    }
    return copy(
        lastPositionMs = local.lastPositionMs,
        durationMs = local.durationMs,
        progressPercent = localPercent,
    )
}
