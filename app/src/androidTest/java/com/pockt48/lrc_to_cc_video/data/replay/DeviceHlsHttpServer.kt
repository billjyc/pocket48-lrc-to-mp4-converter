package com.pockt48.lrc_to_cc_video.data.replay

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import okhttp3.OkHttpClient

/**
 * 真机可控本地 HTTP/1.1 测试服务：真实 socket 传输，支持请求计数、延迟、HTTP 错误与 Range。
 * 运行在设备本地回环，仅用于测试，不访问真实回放源，不改动正式服务器或配置。
 */
internal class DeviceHlsHttpServer : Closeable {
    data class Request(
        val method: String,
        val path: String,
        val query: String,
        val headers: Map<String, String>,
    )

    data class Response(
        val status: Int = 200,
        val body: ByteArray = ByteArray(0),
        val contentType: String = "application/octet-stream",
        val dropAfterBytes: Int? = null,
        val delayMs: Long = 0L,
    )

    private val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "device-test-hls").apply { isDaemon = true }
    }
    private val running = AtomicBoolean(true)
    private val counts = ConcurrentHashMap<String, AtomicInteger>()
    private val servedBytes = AtomicLong(0L)

    @Volatile
    var handler: (Request) -> Response = { Response(status = 404) }

    val port: Int get() = server.localPort
    val requests = CopyOnWriteArrayList<Request>()
    val bytesServed: Long get() = servedBytes.get()

    init {
        pool.submit {
            while (running.get()) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                pool.submit {
                    try {
                        serve(socket)
                    } catch (_: Exception) {
                        // 测试客户端断开。
                    } finally {
                        runCatching { socket.close() }
                    }
                }
            }
        }
    }

    fun count(path: String): Int = counts[path]?.get() ?: 0

    fun resetCounters() {
        counts.clear()
        requests.clear()
        servedBytes.set(0L)
    }

    private fun serve(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val head = readHead(input) ?: return
        val lines = head.split("\r\n")
        val requestLine = lines.firstOrNull()?.split(" ") ?: return
        if (requestLine.size < 2) return
        val target = requestLine[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "")
        val headers = LinkedHashMap<String, String>()
        for (line in lines.drop(1)) {
            val separator = line.indexOf(':')
            if (separator <= 0) continue
            headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
        }
        val request = Request(requestLine[0], path, query, headers)
        requests += request
        counts.getOrPut(path) { AtomicInteger(0) }.incrementAndGet()

        val response = handler(request)
        if (response.delayMs > 0L) Thread.sleep(response.delayMs)
        val body = response.body
        val headerText = buildString {
            append("HTTP/1.1 ${response.status} ${reason(response.status)}\r\n")
            append("Content-Type: ${response.contentType}\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        val output = socket.getOutputStream()
        output.write(headerText.toByteArray(Charsets.ISO_8859_1))
        val limit = response.dropAfterBytes?.coerceIn(0, body.size) ?: body.size
        if (limit > 0) {
            output.write(body, 0, limit)
            servedBytes.addAndGet(limit.toLong())
        }
        output.flush()
        if (response.dropAfterBytes != null) runCatching { socket.setSoLinger(true, 0) }
    }

    private fun readHead(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (buffer.size() < MAX_HEAD_BYTES) {
            val next = input.read()
            if (next < 0) return if (buffer.size() == 0) null else buffer.toString(Charsets.ISO_8859_1.name())
            buffer.write(next)
            if (buffer.size() >= 4 && buffer.toString(Charsets.ISO_8859_1.name()).endsWith("\r\n\r\n")) {
                return buffer.toString(Charsets.ISO_8859_1.name()).trimEnd()
            }
        }
        return buffer.toString(Charsets.ISO_8859_1.name())
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        403 -> "Forbidden"
        404 -> "Not Found"
        410 -> "Gone"
        429 -> "Too Many Requests"
        503 -> "Service Unavailable"
        else -> "Status"
    }

    override fun close() {
        running.set(false)
        runCatching { server.close() }
        pool.shutdownNow()
        pool.awaitTermination(1, TimeUnit.SECONDS)
    }

    private companion object {
        const val MAX_HEAD_BYTES = 64 * 1024
    }
}

/** 生产分片 URL 保持 `https://idol-vod.48.cn/...` 通过白名单校验，实际连接改写为设备本地测试服务。 */
internal fun deviceTestHlsClient(
    server: DeviceHlsHttpServer,
    readTimeoutMs: Long = 2_000L,
): OkHttpClient = OkHttpClient.Builder()
    .retryOnConnectionFailure(false)
    .connectTimeout(1_000L, TimeUnit.MILLISECONDS)
    .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
    .writeTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
    .callTimeout(0L, TimeUnit.MILLISECONDS)
    .addInterceptor { chain ->
        val original = chain.request()
        val local = original.url.newBuilder()
            .scheme("http")
            .host("127.0.0.1")
            .port(server.port)
            .build()
        chain.proceed(original.newBuilder().url(local).build())
    }
    .build()
