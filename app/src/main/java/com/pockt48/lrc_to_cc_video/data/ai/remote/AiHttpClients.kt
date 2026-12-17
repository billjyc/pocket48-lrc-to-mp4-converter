package com.pockt48.lrc_to_cc_video.data.ai.remote

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** 业务 API 与 OSS 各自独立的 OkHttpClient，不共享认证拦截器或连接重定向策略。 */
internal object AiHttpClients {
    fun business(): OkHttpClient = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    fun oss(): OkHttpClient = OkHttpClient.Builder()
        // 大文件直传总耗时不确定，不设整体 callTimeout；连接/读/写超时仍保留。
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()
}
