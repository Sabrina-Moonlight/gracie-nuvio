package com.gracie.app.features.notifications

import kotlin.test.Test
import kotlin.test.assertEquals

class EpisodeReleaseNotificationDueTest {
    private val today = "episode-release-1-10-20-2026-12-30"
    private val tomorrow = "episode-release-1-10-21-2026-12-31"

    @Test
    fun keepsTodaysNotificationOnlyOnceItsTimeHasCome() {
        val ids = setOf(today, tomorrow)
        assertEquals(setOf(today), dueTodayNotificationIds(ids, "2026-12-30", isPastNotificationTime = true))
        assertEquals(emptySet(), dueTodayNotificationIds(ids, "2026-12-30", isPastNotificationTime = false))
    }
}
