package com.gracie.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RememberedSubtitleLanguageTest {
    @Test
    fun rememberedLanguageGoesFirstAndKeepsFallbacks() {
        assertEquals(listOf("es", "en"), withRememberedSubtitleLanguage(listOf("en"), "spa"))
        assertEquals(listOf("es", "en"), withRememberedSubtitleLanguage(listOf("en", "es"), "es"))
    }

    @Test
    fun noRememberedLanguageLeavesTargetsAlone() {
        assertEquals(listOf("en"), withRememberedSubtitleLanguage(listOf("en"), null))
        assertEquals(listOf("en"), withRememberedSubtitleLanguage(listOf("en"), "und"))
    }

    @Test
    fun unusableLanguagesAreIgnored() {
        assertNull(usableRememberedSubtitleLanguage(null))
        assertNull(usableRememberedSubtitleLanguage(" "))
        assertNull(usableRememberedSubtitleLanguage("none"))
        assertNull(usableRememberedSubtitleLanguage("forced"))
        assertEquals("es", usableRememberedSubtitleLanguage("spa"))
    }
}
