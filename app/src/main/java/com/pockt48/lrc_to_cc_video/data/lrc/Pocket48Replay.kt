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

    /** 回放媒体（HLS）host 白名单，与 §2.1 实测及后端 `MEDIA_HOSTS` 一致。 */
    private val mediaHosts = setOf("idol-vod.48.cn")

    /** `getLiveOne` 响应中与本项目相关的字段。 */
    data class Content(
        val liveId: String,
        val danmakuAddress: String?,
        val playStreamPath: String?,
        val title: String,
        val streamerName: String,
        val startedAtMs: Long,
    )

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

    /**
     * 解析并校验 `getLiveOne` 响应。
     *
     * 校验项：`success`/`status`、`liveId` 一致、`review == true`。三者任一不满足都不可下载，
     * 避免把未生成或不公开的回放当作可下载内容。
     */
    fun content(response: Response, liveId: String): Content {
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
        val body = envelope.optJSONObject("content")
            ?: throw IOException("口袋48未返回回放信息")
        if (body.optString("liveId") != liveId) throw IOException("口袋48返回的直播 ID 不一致")
        if (!body.optBoolean("review")) throw IOException("这场直播的公开回放尚未生成")
        return Content(
            liveId = liveId,
            danmakuAddress = body.opt("msgFilePath") as? String,
            playStreamPath = body.opt("playStreamPath") as? String,
            title = body.optString("title"),
            streamerName = body.optJSONObject("user")?.optString("userName").orEmpty(),
            startedAtMs = body.optString("ctime").toLongOrNull() ?: 0L,
        )
    }

    fun danmakuUrl(response: Response, liveId: String): HttpUrl {
        val address = content(response, liveId).danmakuAddress
        if (address.isNullOrBlank()) throw IOException("这场回放没有弹幕文件")
        val url = address.toHttpUrlOrNull()
        if (url == null || !url.isHttps || url.host !in danmakuHosts || url.port != 443 ||
            url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null
        ) {
            throw IOException("口袋48返回了无效的弹幕地址")
        }
        return url
    }

    /** 回放媒体地址（HLS media playlist）。用于 10.2 下载层。 */
    fun mediaUrl(response: Response, liveId: String): HttpUrl {
        val address = content(response, liveId).playStreamPath
        if (address.isNullOrBlank()) throw IOException("这场回放没有可下载的视频流")
        val url = address.toHttpUrlOrNull()
        if (url == null || !url.isHttps || url.host !in mediaHosts || url.port != 443 ||
            url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null
        ) {
            throw IOException("口袋48返回了无效的视频地址")
        }
        return url
    }
}
