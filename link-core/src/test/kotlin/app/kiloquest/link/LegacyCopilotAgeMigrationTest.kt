package app.kiloquest.link

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LegacyCopilotAgeMigrationTest {
    private val child = """{"a":"child","n":"Kind","r":"KID","p":0,"g":"MINI","extra":[5]}"""
    private val adult = """{"a":"adult","n":"Beifahrer","r":"COPILOT","p":-1,"g":"PRO","extra":{"x":true}}"""

    @Test
    fun onlyChangesExistingCopilotAgeAndPreservesOtherFields() {
        val raw = "[$child,$adult]"
        val output = assertNotNull(LegacyCopilotAgeMigration.sanitizedDevicesOrNull(raw))
        assertEquals(Json.parseToJsonElement(raw.replace("\"PRO\"", "\"UNKNOWN\"")), Json.parseToJsonElement(output))
        assertNull(LegacyCopilotAgeMigration.sanitizedDevicesOrNull(output))
    }

    @Test
    fun absentChangesKeepEntireOriginalPreference() {
        for (raw in listOf("[]", "[$child]", "[ ${adult.replace("PRO", "UNKNOWN")} ]")) {
            assertNull(LegacyCopilotAgeMigration.sanitizedDevicesOrNull(raw))
        }
    }

    @Test
    fun malformedOrUnrelatedRecordPreventsWholePreferenceRewrite() {
        for (raw in listOf(
            "[${adult.replace("true", "invalid")}]",
            "[$adult,", "[$adult] trailing", "[$adult, null]", """{"devices":[$adult]}""",
            "[$adult,${child.replace("\"MINI\"", "null")}]", "[$adult,${child.replace("\"KID\"", "\"DRIVER\"")}]",
            "[$adult,${child.replace("\"child\"", "\"adult\"")}]", "[$adult,${child.replace("\"p\":0", "\"p\":\"0\"")}]",
            "[${adult.replace("\"p\":-1", "\"p\":0")},$child]",
        )) {
            assertNull(LegacyCopilotAgeMigration.sanitizedDevicesOrNull(raw), raw)
        }
    }
}
