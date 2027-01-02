package com.gracie.app.features.addons

import kotlin.test.Test
import kotlin.test.assertEquals

class AddonRestoreTest {
    private val a = "https://a.test/manifest.json"
    private val b = "https://b.test/manifest.json"
    private val c = "https://c.test/manifest.json"

    @Test
    fun restoresAddonsOrderAndFlags() {
        val current = listOf(AddonRow(a), AddonRow(b))
        val restored = current.applyEdits(current.editsToRestore(listOf(c, a), mapOf(a to false)))

        assertEquals(listOf(c, a), restored.map { it.manifestUrl })
        assertEquals(listOf(true, false), restored.map { it.enabled })
    }

    @Test
    fun anEmptyBackupListChangesNothing() {
        assertEquals(emptyList(), listOf(AddonRow(a)).editsToRestore(emptyList(), emptyMap()))
    }
}
