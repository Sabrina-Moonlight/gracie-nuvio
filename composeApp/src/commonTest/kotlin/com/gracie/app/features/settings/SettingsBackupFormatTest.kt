package com.gracie.app.features.settings

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsBackupFormatTest {
    private fun check(raw: String) = isSettingsBackup(Json.parseToJsonElement(raw))

    @Test
    fun onlyBackupsAreAccepted() {
        assertTrue(check("""{"version":2,"features":{"addons":{}}}"""))
        assertFalse(check("{}"))
        assertFalse(check("[]"))
        assertFalse(check("""{"version":2,"features":{}}"""))
        assertFalse(check("""{"name":"other file"}"""))
    }
}
