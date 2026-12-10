package com.pockt48.lrc_to_cc_video.data.lrc

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

internal object Pocket48Replay {
    private const val SHARE_PATH = "/2019appshare/memberLiveShare"
    private const val MAX_RESPONSE_BYTES = 256L * 1024
    private val sharePaths = setOf(SHARE_PATH, "$SHARE_PATH/", "$SHARE_PATH/index.html")
    private val liveIdPattern = Regex("[0-9]{6,30}")
    private val danmakuHosts = setOf("source.48.cn", "source3.48.cn")

    fun liveId(url: HttpUrl): String? {
        if (url.host != "h5.48.cn") return null
        val path = url.encodedPath
        if (path != SHARE_PATH && !path.startsWith("$SHARE_PATH/")) return null
        require(
            path in sharePaths && url.isHttps && url.port == 443 &&
                url.username.isEmpty() && url.password.isEmpty() && url.fragment == null
        ) { "请输入有效的口袋48成员直播分享链接" }
        val id = url.queryParameterValues("id").singleOrNull()
        require(id != null && liveIdPattern.matches(id)) { "分享链接缺少有效的直播 ID" }
        return id
    }

    fun lookupRequest(liveId: String): Request = Request.Builder()
        .url("https://pocketapi.48.cn/live/api/v1/live/getLiveOne")
        .header("Accept", "application/json")
        .header("Origin", "https://h5.48.cn")
        .header("Referer", "https://h5.48.cn/")
        .post(
            JSONObject().put("liveId", liveId).toString()
                .toRequestBody("application/json;charset=UTF-8".toMediaType())
        )
        .build()

    fun danmakuUrl(response: Response, liveId: String): HttpUrl {
        if (!response.isSuccessful) {
            throw IOException("无法查询口袋48回放（HTTP ${response.code}），请重试")
        }
        val payload = response.peekBody(MAX_RESPONSE_BYTES + 1).bytes()
        if (payload.size > MAX_RESPONSE_BYTES) throw IOException("口袋48回放信息超过允许大小")
        val envelope = try {
            JSONObject(payload.toString(Charsets.UTF_8))
        } catch (error: JSONException) {
            throw IOException("无法读取口袋48返回的回放信息", error)
        }
        if (!envelope.optBoolean("success") || envelope.optInt("status") != 200) {
            throw IOException("无法查询口袋48回放，请检查链接或稍后重试")
        }
        val content = envelope.optJSONObject("content")
            ?: throw IOException("口袋48未返回回放信息")
        if (content.optString("liveId") != liveId) throw IOException("口袋48返回的直播 ID 不一致")
        if (!content.optBoolean("review")) throw IOException("这场直播的公开回放尚未生成")

        val address = content.opt("msgFilePath") as? String
        if (address.isNullOrBlank()) throw IOException("这场回放没有弹幕文件")
        val url = address.toHttpUrlOrNull()
        if (url == null || !url.isHttps || url.host !in danmakuHosts || url.port != 443 ||
            url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null
        ) {
            throw IOException("口袋48返回了无效的弹幕地址")
        }
        return url
    }
}
