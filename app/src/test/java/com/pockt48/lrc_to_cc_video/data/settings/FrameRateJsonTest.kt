package com.pockt48.lrc_to_cc_video.data.settings

import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** parseFrameRateFps 只做严格类型/范围解析，不混入业务校验；旧草稿缺字段回落 null。 */
class FrameRateJsonTest {

    @Test
    fun missingFieldFallsBackToNull() {
        assertNull(parseFrameRateFps(JSONObject()))
    }

    @Test
    fun jsonNullFallsBackToNull() {
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", JSONObject.NULL)))
    }

    @Test
    fun intValueIsReadAsIs() {
        assertEquals(30, parseFrameRateFps(JSONObject().put("frameRateFps", 30)))
        assertEquals(60, parseFrameRateFps(JSONObject().put("frameRateFps", 60)))
    }

    @Test
    fun intBoundaryValuesAreAcceptedByTypeParsing() {
        assertEquals(Int.MAX_VALUE, parseFrameRateFps(JSONObject().put("frameRateFps", Int.MAX_VALUE)))
        assertEquals(Int.MIN_VALUE, parseFrameRateFps(JSONObject().put("frameRateFps", Int.MIN_VALUE)))
    }

    @Test
    fun longValueWithinIntRangeIsConvertedSafely() {
        assertEquals(30, parseFrameRateFps(JSONObject().put("frameRateFps", 30L)))
        assertEquals(
            Int.MAX_VALUE,
            parseFrameRateFps(JSONObject().put("frameRateFps", Int.MAX_VALUE.toLong())),
        )
        assertEquals(
            Int.MIN_VALUE,
            parseFrameRateFps(JSONObject().put("frameRateFps", Int.MIN_VALUE.toLong())),
        )
    }

    @Test
    fun longValueOutsideIntRangeIsRejected() {
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", Int.MAX_VALUE + 1L)))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", Int.MIN_VALUE - 1L)))
    }

    @Test
    fun nonIntegerTypesAreRejected() {
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", "30")))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", 30.0)))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", 30.0f)))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", true)))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", JSONObject())))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", JSONArray())))
    }

    @Test
    fun invalidTypeAndOutOfRangeRecordDiagnostics() {
        val warnings = mutableListOf<String>()

        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", "30"), warnings::add))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", 30.0), warnings::add))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", Int.MAX_VALUE + 1L), warnings::add))

        assertEquals(3, warnings.size)
        assertTrue(warnings.all { it.isNotBlank() })
    }

    @Test
    fun missingJsonNullAndValidValuesDoNotRecordDiagnostics() {
        val warnings = mutableListOf<String>()

        assertNull(parseFrameRateFps(JSONObject(), warnings::add))
        assertNull(parseFrameRateFps(JSONObject().put("frameRateFps", JSONObject.NULL), warnings::add))
        assertEquals(30, parseFrameRateFps(JSONObject().put("frameRateFps", 30), warnings::add))
        assertEquals(30, parseFrameRateFps(JSONObject().put("frameRateFps", 30L), warnings::add))

        assertTrue(warnings.isEmpty())
    }

    @Test
    fun dataParsingAcceptsAnIntegerThatBusinessRulesMayReject() {
        val parsed = parseFrameRateFps(JSONObject().put("frameRateFps", 29))

        assertEquals(29, parsed)
        assertFalse(parsed in OutputPresets.FRAME_RATES)
    }

    @Test
    fun validFrameRateRoundTripsThroughJson() {
        val stored = JSONObject().put("frameRateFps", 60)

        assertEquals(60, parseFrameRateFps(stored))
    }

    @Test
    fun realJsonTextIntegerIsParsedStrictly() {
        val record = JSONObject("""{"frameRateFps":30}""")

        assertEquals(30, parseFrameRateFps(record))
        assertEquals(29, parseFrameRateFps(JSONObject("""{"frameRateFps":29}""")))
    }

    @Test
    fun realJsonTextOutOfIntRangeNumbersAreRejected() {
        val warnings = mutableListOf<String>()

        assertNull(parseFrameRateFps(JSONObject("""{"frameRateFps":2147483648}"""), warnings::add))
        assertNull(parseFrameRateFps(JSONObject("""{"frameRateFps":-2147483649}"""), warnings::add))
        assertNull(parseFrameRateFps(JSONObject("""{"frameRateFps":9223372036854775808}"""), warnings::add))
        assertTrue(warnings.isNotEmpty())
    }

    @Test
    fun realJsonTextStringDecimalAndExponentAreRejected() {
        val warnings = mutableListOf<String>()

        assertNull(parseFrameRateFps(JSONObject("""{"frameRateFps":"30"}"""), warnings::add))
        assertNull(parseFrameRateFps(JSONObject("""{"frameRateFps":30.0}"""), warnings::add))
        assertNull(parseFrameRateFps(JSONObject("""{"frameRateFps":1e2}"""), warnings::add))
        assertNull(parseFrameRateFps(JSONObject("""{"frameRateFps":3.0E1}"""), warnings::add))

        assertEquals(4, warnings.size)
    }

    @Test
    fun storeFrameRateWritesValidValueAndRemovesOnNull() {
        val record = JSONObject()

        record.storeFrameRateFps(60)
        assertEquals(60, parseFrameRateFps(record))
        assertTrue(record.has("frameRateFps"))

        record.storeFrameRateFps(null)
        assertFalse(record.has("frameRateFps"))
        assertNull(parseFrameRateFps(record))
    }
}
