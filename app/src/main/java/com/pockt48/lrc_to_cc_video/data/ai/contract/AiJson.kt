package com.pockt48.lrc_to_cc_video.data.ai.contract

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class AiContractException(message: String) : Exception(message)

/**
 * 严格 JSON 契约辅助：OpenAPI 的 additionalProperties=false、必填字段、类型、常量、
 * 枚举与长度/范围约束都在这里统一校验，避免宽松 `optString` 掩盖契约漂移。
 */
internal object AiJson {
    private val SHA256 = Regex("^[0-9a-f]{64}$")
    private val CONTENT_MD5 = Regex("^[A-Za-z0-9+/]{22}==$")

    fun parseObject(text: String): JSONObject {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw AiContractException("JSON 为空")
        return try {
            JSONObject(trimmed)
        } catch (error: JSONException) {
            throw AiContractException("JSON 格式错误")
        }
    }

    fun checkKeys(obj: JSONObject, required: Set<String>, optional: Set<String> = emptySet()) {
        val allowed = required + optional
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key !in allowed) throw AiContractException("未知字段 $key")
        }
        for (key in required) {
            if (!obj.has(key)) throw AiContractException("缺少字段 $key")
        }
    }

    fun string(obj: JSONObject, name: String): String {
        val value = obj.opt(name)
        if (value !is String) throw AiContractException("字段 $name 必须为字符串")
        return value
    }

    fun nullableString(obj: JSONObject, name: String): String? {
        val value = obj.opt(name)
        if (value === JSONObject.NULL) return null
        if (value !is String) throw AiContractException("字段 $name 必须为字符串或 null")
        return value
    }

    fun int(obj: JSONObject, name: String): Int {
        val value = obj.opt(name)
        return when (value) {
            is Int -> value
            is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else {
                throw AiContractException("字段 $name 超出整数范围")
            }
            else -> throw AiContractException("字段 $name 必须为整数")
        }
    }

    fun long(obj: JSONObject, name: String): Long {
        val value = obj.opt(name)
        return when (value) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw AiContractException("字段 $name 必须为整数")
        }
    }

    fun nullableInt(obj: JSONObject, name: String): Int? {
        val value = obj.opt(name)
        if (value === JSONObject.NULL) return null
        return when (value) {
            is Int -> value
            is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else {
                throw AiContractException("字段 $name 超出整数范围")
            }
            else -> throw AiContractException("字段 $name 必须为整数或 null")
        }
    }

    fun nullableLong(obj: JSONObject, name: String): Long? {
        val value = obj.opt(name)
        if (value === JSONObject.NULL) return null
        return when (value) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw AiContractException("字段 $name 必须为整数或 null")
        }
    }

    fun boolean(obj: JSONObject, name: String): Boolean {
        val value = obj.opt(name)
        if (value !is Boolean) throw AiContractException("字段 $name 必须为布尔值")
        return value
    }

    fun objectValue(obj: JSONObject, name: String): JSONObject {
        val value = obj.opt(name)
        if (value !is JSONObject) throw AiContractException("字段 $name 必须为对象")
        return value
    }

    fun nullableObject(obj: JSONObject, name: String): JSONObject? {
        val value = obj.opt(name)
        if (value === JSONObject.NULL) return null
        if (value !is JSONObject) throw AiContractException("字段 $name 必须为对象或 null")
        return value
    }

    fun array(obj: JSONObject, name: String): JSONArray {
        val value = obj.opt(name)
        if (value !is JSONArray) throw AiContractException("字段 $name 必须为数组")
        return value
    }

    fun stringList(array: JSONArray, name: String): List<String> {
        val result = ArrayList<String>(array.length())
        for (index in 0 until array.length()) {
            val item = array.opt(index)
            if (item !is String) throw AiContractException("字段 $name[$index] 必须为字符串")
            result += item
        }
        return result
    }

    fun stringMap(obj: JSONObject, name: String): Map<String, String> {
        val source = objectValue(obj, name)
        val result = LinkedHashMap<String, String>()
        val keys = source.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = source.opt(key)
            if (value !is String) throw AiContractException("字段 $name.$key 必须为字符串")
            result[key] = value
        }
        return result
    }

    fun stringArray(values: List<String>): JSONArray {
        val array = JSONArray()
        values.forEach { array.put(it) }
        return array
    }

    fun optString(obj: JSONObject, name: String): String? {
        if (!obj.has(name) || obj.isNull(name)) return null
        return string(obj, name)
    }

    fun requireLength(value: String, min: Int, max: Int, name: String) {
        val length = value.codePointCount(0, value.length)
        if (length < min || length > max) throw AiContractException("字段 $name 长度必须在 $min..$max 之间")
    }

    fun requireRange(value: Long, min: Long?, max: Long?, name: String) {
        if (min != null && value < min) throw AiContractException("字段 $name 不能小于 $min")
        if (max != null && value > max) throw AiContractException("字段 $name 不能大于 $max")
    }

    fun requireIntRange(value: Int, min: Int?, max: Int?, name: String) {
        if (min != null && value < min) throw AiContractException("字段 $name 不能小于 $min")
        if (max != null && value > max) throw AiContractException("字段 $name 不能大于 $max")
    }

    fun requireSha256(value: String, name: String) {
        if (!SHA256.matches(value)) throw AiContractException("字段 $name 必须为小写十六进制 SHA-256")
    }

    fun requireContentMd5(value: String, name: String) {
        if (!CONTENT_MD5.matches(value)) throw AiContractException("字段 $name 必须为标准 Base64 MD5")
    }

    fun requireHttps(value: String, name: String) {
        if (!value.startsWith("https://") || value.length <= "https://".length) {
            throw AiContractException("字段 $name 必须为 https URL")
        }
    }

    fun requireMaxItems(size: Int, max: Int, name: String) {
        if (size > max) throw AiContractException("字段 $name 条目数不能超过 $max")
    }

    fun requireUniqueIds(items: List<String>, name: String) {
        if (items.size != items.toSet().size) throw AiContractException("字段 $name 存在重复 id")
    }

    fun jsonText(value: Any?): String = when (value) {
        null -> "null"
        is JSONObject, is JSONArray -> value.toString()
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }
}
