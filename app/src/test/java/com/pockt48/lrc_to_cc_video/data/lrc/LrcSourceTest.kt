package com.pockt48.lrc_to_cc_video.data.lrc

import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcSourceTest {
    @Test
    fun importsReplayDanmakuWithAndWithoutIndexHtml() = runTest {
        for (suffix in listOf("/", "/index.html", "")) {
            val requests = mutableListOf<Request>()
            val source = source { request ->
                requests += request
                response(request, if (request.method == "POST") replay() else LRC)
            }
            val progress = mutableListOf<Int>()

            val text = source.fetch("$SHARE_PATH$suffix?id=$LIVE_ID&share=1") { progress += it }

            assertEquals(LRC, text)
            assertEquals(1, Lrc.parse(text).comments.size)
            assertEquals(listOf("POST", "GET"), requests.map { it.method })
            assertEquals("https://pocketapi.48.cn/live/api/v1/live/getLiveOne", requests[0].url.toString())
            val body = Buffer()
            requireNotNull(requests[0].body).writeTo(body)
            assertEquals(LIVE_ID, JSONObject(body.readUtf8()).getString("liveId"))
            assertEquals(LRC_URL, requests[1].url.toString())
            assertEquals(100, progress.last())
        }
    }

    @Test
    fun directLrcLinksStillDownloadWithoutReplayLookup() = runTest {
        val requests = mutableListOf<Request>()
        val source = source { request ->
            requests += request
            response(request, LRC)
        }
        val directUrl = "https://example.com/comments.lrc"

        assertEquals(LRC, source.fetch(directUrl) {})
        assertEquals("GET", requests.single().method)
        assertEquals(directUrl, requests.single().url.toString())
    }

    @Test
    fun invalidShareIdsFailBeforeAnyNetworkRequest() = runTest {
        val source = source { error("无效分享链接不应发起请求") }

        for (query in listOf("", "?id=abc", "?id=$LIVE_ID&id=$LIVE_ID")) {
            val error = runCatching { source.fetch("$SHARE_PATH/$query") {} }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        }
    }

    @Test
    fun invalidReplayDetailsFailBeforeDownloading() = runTest {
        val cases = listOf(
            replay(review = false) to "公开回放尚未生成",
            replay(url = "") to "没有弹幕文件",
            replay(url = "https://example.com/comments.lrc") to "无效的弹幕地址",
            replay(liveId = "123456") to "直播 ID 不一致",
        )
        for ((payload, expectedMessage) in cases) {
            val source = source { request ->
                assertEquals("POST", request.method)
                response(request, payload)
            }

            val error = runCatching { source.fetch("$SHARE_PATH/?id=$LIVE_ID") {} }.exceptionOrNull()
            assertTrue(error is IOException && error.message.orEmpty().contains(expectedMessage))
        }
    }

    private fun source(intercept: (Request) -> Response): LrcSource =
        LrcSource(OkHttpClient.Builder().addInterceptor { intercept(it.request()) }.build())

    private fun response(request: Request, text: String): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(text.toResponseBody())
        .build()

    private fun replay(
        review: Boolean = true,
        url: String = LRC_URL,
        liveId: String = LIVE_ID,
    ): String = JSONObject().put("success", true).put("status", 200).put(
        "content",
        JSONObject().put("liveId", liveId).put("review", review).put("msgFilePath", url),
    ).toString()

    private companion object {
        const val SHARE_PATH = "https://h5.48.cn/2019appshare/memberLiveShare"
        const val LIVE_ID = "1297967327104274432"
        const val LRC_URL = "https://source.48.cn/live/replay.lrc"
        const val LRC = "[00:12.528]昵称\t留言"
    }
}
