package com.gracie.app.features.watchprogress

import com.gracie.app.features.tracking.WatchProgressSource
import kotlin.test.Test
import kotlin.test.assertEquals

class WatchProgressSourceProjectionTest {
    @Test
    fun `remote source excludes every Nuvio progress entry`() {
        val nuvioEntries = listOf(
            entry(parentMetaId = "shared", updatedAt = 200L),
            entry(parentMetaId = "nuvio-only", updatedAt = 300L),
        )
        val providerEntries = listOf(
            entry(parentMetaId = "shared", updatedAt = 100L),
        )

        listOf(WatchProgressSource.TRAKT, WatchProgressSource.SIMKL).forEach { source ->
            val projected = projectWatchProgressSourceEntries(
                source = source,
                nuvioEntries = nuvioEntries,
                providerEntries = providerEntries,
            )

            assertEquals(providerEntries, projected)
        }
    }

    @Test
    fun `Nuvio source excludes every provider progress entry`() {
        val nuvioEntries = listOf(entry(parentMetaId = "nuvio"))
        val providerEntries = listOf(entry(parentMetaId = "provider"))

        val projected = projectWatchProgressSourceEntries(
            source = WatchProgressSource.NUVIO_SYNC,
            nuvioEntries = nuvioEntries,
            providerEntries = providerEntries,
        )

        assertEquals(nuvioEntries, projected)
    }

    @Test
    fun `provider position held at the cap takes the further local position`() {
        val local = entry(parentMetaId = "show", updatedAt = 1_000L).copy(lastPositionMs = 93L)
        val provider = entry(parentMetaId = "show", updatedAt = 2_000L)
            .copy(lastPositionMs = 0L, durationMs = 0L, progressPercent = 79f)

        val projected = projectWatchProgressSourceEntries(
            source = WatchProgressSource.TRAKT,
            nuvioEntries = listOf(local),
            providerEntries = listOf(provider),
        ).single()

        assertEquals(93L, projected.lastPositionMs)
        assertEquals(100L, projected.durationMs)
    }

    @Test
    fun `newer provider position at the cap stays as it is`() {
        val local = entry(parentMetaId = "show", updatedAt = 1_000L).copy(lastPositionMs = 93L)
        val provider = entry(parentMetaId = "show", updatedAt = 3_600_000L).copy(progressPercent = 79f)

        val projected = projectWatchProgressSourceEntries(
            source = WatchProgressSource.SIMKL,
            nuvioEntries = listOf(local),
            providerEntries = listOf(provider),
        ).single()

        assertEquals(provider, projected)
    }

    private fun entry(
        parentMetaId: String,
        updatedAt: Long = 1L,
    ): WatchProgressEntry = WatchProgressEntry(
        contentType = "series",
        parentMetaId = parentMetaId,
        parentMetaType = "series",
        videoId = "$parentMetaId:1:1",
        title = parentMetaId,
        seasonNumber = 1,
        episodeNumber = 1,
        lastPositionMs = 10L,
        durationMs = 100L,
        lastUpdatedEpochMs = updatedAt,
    )
}
