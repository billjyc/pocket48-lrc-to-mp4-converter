package com.pockt48.lrc_to_cc_video.data.settings

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android 内置 org.json 运行时严格解析验证（B-02-B）：
 * - 记录文本解析后的实际数值运行时类型；
 * - 数据解析与业务合法性分离；
 * - 非法类型/超范围返回 null 并产生诊断，不静默转换。
 */
@RunWith(AndroidJUnit4::class)
class FrameRateJsonAndroidTest {

    private fun runtimeTypeOf(json: String): String {
        val raw = JSONObject(json).opt("frameRateFps")
        return when (raw) {
            null -> "null"
            JSONObject.NULL -> "JSONObject.NULL"
            else -> raw.javaClass.name
        }
    }

    private fun recordRuntime(source: String, json: String): String {
        val type = runtimeTypeOf(json)
        Log.i(TAG, "$source runtimeType=$type")
        println("B02BFpsRuntime $source=$type")
        return type
    }

    @Test
    fun androidOrgJsonIntegerLiteralsParseStrictlyAndRuntimeTypesAreRecorded() {
        val thirty = """{"frameRateFps":30}"""
        val thirtyType = recordRuntime("integer-30", thirty)
        assertTrue(
            "Android org.json 整数字面量应为 Int 或 Long，实际为 $thirtyType",
            thirtyType == "java.lang.Integer" || thirtyType == "java.lang.Long",
        )
        assertEquals(30, parseFrameRateFps(JSONObject(thirty)))

        val sixty = """{"frameRateFps":60}"""
        val sixtyType = recordRuntime("integer-60", sixty)
        assertTrue(sixtyType == "java.lang.Integer" || sixtyType == "java.lang.Long")
        assertEquals(60, parseFrameRateFps(JSONObject(sixty)))

        val twentyFour = """{"frameRateFps":24}"""
        recordRuntime("integer-24", twentyFour)
        assertEquals(24, parseFrameRateFps(JSONObject(twentyFour)))
    }

    @Test
    fun missingFieldAndJsonNullReturnNullWithoutDiagnostics() {
        val warnings = mutableListOf<String>()
        assertNull(parseFrameRateFps(JSONObject("{}"), warnings::add))
        assertTrue(warnings.isEmpty())

        val nullJson = """{"frameRateFps":null}"""
        val type = recordRuntime("json-null", nullJson)
        assertEquals("JSONObject.NULL", type)
        val record = JSONObject(nullJson)
        assertTrue(record.has("frameRateFps"))
        assertTrue(record.isNull("frameRateFps"))
        assertNull(parseFrameRateFps(record, warnings::add))
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun longBoundaryValuesAreRejectedWhenOutsideIntRange() {
        val intMaxPlusOne = """{"frameRateFps":2147483648}"""
        val longType = recordRuntime("long-int-max-plus-one", intMaxPlusOne)
        Log.i(TAG, "2147483648 Android runtimeType=$longType")
        val warnings = mutableListOf<String>()
        assertNull(parseFrameRateFps(JSONObject(intMaxPlusOne), warnings::add))
        assertTrue(warnings.isNotEmpty())

        val intMinMinusOne = """{"frameRateFps":-2147483649}"""
        recordRuntime("long-int-min-minus-one", intMinMinusOne)
        assertNull(parseFrameRateFps(JSONObject(intMinMinusOne), warnings::add))

        val longMax = """{"frameRateFps":9223372036854775807}"""
        recordRuntime("long-max", longMax)
        assertNull(parseFrameRateFps(JSONObject(longMax), warnings::add))

        val beyondLong = """{"frameRateFps":9223372036854775808}"""
        recordRuntime("beyond-long", beyondLong)
        assertNull(parseFrameRateFps(JSONObject(beyondLong), warnings::add))
    }

    @Test
    fun longWithinIntRangeTextValueIsConvertedSafely() {
        val json = """{"frameRateFps":30}"""
        val record = JSONObject(json)
        // Android 文本解析实际类型可能为 Integer 或 Long；若为 Long 也必须在 Int 范围内安全转换。
        val raw = record.opt("frameRateFps")
        Log.i(TAG, "int-range literal runtimeType=${raw?.javaClass?.name}")
        assertEquals(30, parseFrameRateFps(record))

        val explicitLong = JSONObject().put("frameRateFps", 30L)
        assertEquals(30, parseFrameRateFps(explicitLong))
    }

    @Test
    fun stringDecimalExponentAndIllegalTypesAreRejectedWithDiagnostics() {
        val cases = listOf(
            "string" to """{"frameRateFps":"30"}""",
            "decimal" to """{"frameRateFps":30.0}""",
            "exponent-lower" to """{"frameRateFps":1e2}""",
            "exponent-upper" to """{"frameRateFps":3.0E1}""",
            "boolean" to """{"frameRateFps":true}""",
            "object" to """{"frameRateFps":{"fps":30}}""",
            "array" to """{"frameRateFps":[30]}""",
        )
        for ((label, json) in cases) {
            val type = recordRuntime(label, json)
            assertTrue("$label 应被识别为非整数类型，实际 $type", type != "java.lang.Integer" && type != "java.lang.Long")
            val warnings = mutableListOf<String>()
            assertNull(parseFrameRateFps(JSONObject(json), warnings::add))
            assertEquals("$label 应记录诊断 warning", 1, warnings.size)
        }
    }

    @Test
    fun validFrameRateRoundTripsThroughAndroidOrgJsonText() {
        for (fps in OutputPresets.FRAME_RATES) {
            val stored = JSONObject().put("frameRateFps", fps)
            val text = stored.toString()
            val reparsed = JSONObject(text)
            assertEquals(fps, parseFrameRateFps(reparsed))
            val runtime = reparsed.opt("frameRateFps")?.javaClass?.name
            Log.i(TAG, "roundtrip fps=$fps runtimeType=$runtime")
        }
    }

    @Test
    fun dataParsingAcceptsIntegerRejectedByBusinessRulesSeparately() {
        val json = """{"frameRateFps":29}"""
        val record = JSONObject(json)
        val warnings = mutableListOf<String>()

        val parsed = parseFrameRateFps(record, warnings::add)

        assertEquals("第一层数据类型解析必须返回实际整数", 29, parsed)
        assertTrue("合法整数类型解析不应产生类型错误诊断", warnings.isEmpty())
        assertFalse("业务合法性由独立层判定", parsed in OutputPresets.FRAME_RATES)
    }

    private companion object {
        const val TAG = "B02BFpsRuntime"
    }
}
