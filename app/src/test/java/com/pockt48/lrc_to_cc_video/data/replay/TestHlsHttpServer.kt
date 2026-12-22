package com.pockt48.lrc_to_cc_video.data.replay

import java.io.BufferedInputStream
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
 * 可控本地 HTTP/1.1 测试服务：真实 socket 传输（非 OkHttp 拦截应答），
 * 支持请求计数、响应延迟、半截断流、HTTP 错误、Range 续传与请求记录。
 * 仅用于测试，不访问任何真实回放源。
 */
internal class TestHlsHttpServer : Closeable {
    data class Request(
        val method: String,
        val path: String,
        val query: String,
        val headers: Map<String, String>,
    ) {
        val rangeStart: Long?
            get() = headers["range"]?.let { raw ->
                Regex("bytes=(\\d+)-").find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull()
            }
    }

    data class Response(
        val status: Int = 200,
        val body: ByteArray = ByteArray(0),
        val contentType: String = "application/octet-stream",
        val headers: Map<String, String> = emptyMap(),
        /** 只发送这么多响应体字节后立即断开连接，模拟下行断流。 */
        val dropAfterBytes: Int? = null,
        /** 回应前等待，模拟读取超时。 */
        val delayMs: Long = 0L,
        val supportRange: Boolean = true,
    )

    private val server = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "test-hls-http").apply { isDaemon = true }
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
                        // 客户端主动断开或测试关闭连接。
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
        servedBytes.set(0L)
        requests.clear()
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
        writeResponse(socket, request, response)
    }

    private fun readHead(input: InputStream): String? {
        val buffer = java.io.ByteArrayOutputStream()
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

    private fun writeResponse(socket: Socket, request: Request, response: Response) {
        var status = response.status
        var body = response.body
        val extra = response.headers.toMutableMap()
        val rangeStart = request.rangeStart
        if (status == 200 && response.supportRange && rangeStart != null && rangeStart >= 0L) {
            if (rangeStart >= body.size) {
                status = 416
                extra["Content-Range"] = "bytes */${body.size}"
                body = ByteArray(0)
            } else {
                status = 206
                extra["Content-Range"] = "bytes $rangeStart-${response.body.size - 1}/${response.body.size}"
                body = response.body.copyOfRange(rangeStart.toInt(), response.body.size)
            }
        }
        val headerText = buildString {
            append("HTTP/1.1 $status ${reason(status)}\r\n")
            append("Content-Type: ${response.contentType}\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Connection: close\r\n")
            extra.forEach { (key, value) -> append("$key: $value\r\n") }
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
        if (response.dropAfterBytes != null) {
            // 提前关闭连接，让客户端观察到内容被截断。
            runCatching { socket.setSoLinger(true, 0) }
        }
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        206 -> "Partial Content"
        403 -> "Forbidden"
        404 -> "Not Found"
        410 -> "Gone"
        416 -> "Range Not Satisfiable"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        503 -> "Service Unavailable"
        else -> "Status"
    }

    override fun close() {
        running.set(false)
        runCatching { server.close() }
        pool.shutdownNow()
        pool.awaitTermination(1, TimeUnit.SECONDS)
    }

    companion object {
        private const val MAX_HEAD_BYTES = 64 * 1024
    }
}

/**
 * 指向本地测试服务的 OkHttpClient：生产分片 URL 仍保持 `https://idol-vod.48.cn/...`
 * 以通过生产 host 白名单校验，实际连接改写为 127.0.0.1 本地 HTTP socket。
 */
internal fun testHlsClient(
    server: TestHlsHttpServer,
    readTimeoutMs: Long = 1_000L,
    connectTimeoutMs: Long = 1_000L,
): OkHttpClient = OkHttpClient.Builder()
    .retryOnConnectionFailure(false)
    .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
    .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
    .writeTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
    .callTimeout(0, TimeUnit.MILLISECONDS)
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
