package com.campushub.service.quzhi.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QzxyUseCodeParsingTest {

    private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw) as JsonObject

    @Test
    fun useCode_parsesActiveCodeWithQuotaFields() {
        val data = obj(
            """{"useCode":"27389960","useCodeStatus":1,"useCodeRandom":"960",
               "useCodeStartTime":"2026-09-17 18:12:05","useCodeExpiringTime":null,
               "resetAvailability":0,"resetAvailabilityWarMark":"1天只能领取一次使用码"}""",
        )
        val parsed = QzxyUseCodeParsing.parseUseCode(data)
        assertEquals("27389960", parsed.code)
        assertTrue(parsed.enabled)
        assertEquals("960", parsed.randomSuffix)
        assertEquals("2026-09-17 18:12:05", parsed.startTime)
        assertFalse(parsed.canResetToday)
        assertEquals("1天只能领取一次使用码", parsed.resetUnavailableMark)
    }

    @Test
    fun useCode_notClaimedYetKeepsNullCodeAndAllowsReset() {
        val data = obj("""{"useCode":null,"useCodeStatus":0,"resetAvailability":1}""")
        val parsed = QzxyUseCodeParsing.parseUseCode(data)
        assertNull(parsed.code)
        assertFalse(parsed.enabled)
        assertTrue(parsed.canResetToday)
        assertEquals("", parsed.startTime)
    }

    @Test
    fun useCode_missingResetAvailabilityDefaultsToAllowed() {
        val parsed = QzxyUseCodeParsing.parseUseCode(obj("""{"useCode":"12345678","useCodeStatus":1}"""))
        assertTrue(parsed.canResetToday)
    }

    @Test
    fun candidate_parsesCodeAndRemainTimes() {
        val parsed = QzxyUseCodeParsing.parseCandidate(
            obj("""{"useCode":"84663364","remainTimes":15}"""),
        )
        assertEquals("84663364", parsed?.code)
        assertEquals(15, parsed?.remainTimes)
    }

    @Test
    fun candidate_nullWhenCodeMissing() {
        assertNull(QzxyUseCodeParsing.parseCandidate(null))
        assertNull(QzxyUseCodeParsing.parseCandidate(obj("""{"remainTimes":3}""")))
        assertNull(QzxyUseCodeParsing.parseCandidate(obj("""{"useCode":""}""")))
    }
}
