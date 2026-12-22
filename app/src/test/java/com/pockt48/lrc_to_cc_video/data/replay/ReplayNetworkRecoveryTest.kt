package com.pockt48.lrc_to_cc_video.data.replay

import com.pockt48.lrc_to_cc_video.data.replay.hls.HlsMediaPlaylist
import com.pockt48.lrc_to_cc_video.data.replay.hls.ReplaySegmentDownloader
import com.pockt48.lrc_to_cc_video.data.replay.hls.SegmentProgressTracker
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import com.pockt48.lrc_to_cc_video.domain.model.ReplayPlaylist
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * D3-04 专项 A：使用真实本地 HTTP/1.1 服务（真实 socket 传输，非 OkHttp 拦截应答）
 * 验证 HLS 分片下载网络异常、断流续传、分片复用/重下、来源身份变化、Range 续传、并发与取消。
 * 分片 URL 保持生产白名单 `https://idol-vod.48.cn/...`，仅由测试客户端改写到本地 socket。
 */
class ReplayNetworkRecoveryTest {
    private val playlistBase = "https://idol-vod.48.cn/vod/live/1/index.m3u8"

    private fun tsPackets(packets: Int, seed: Int): ByteArray =
        ByteArray(188 * packets).also { bytes ->
            var offset = 0
            while (offset < bytes.size) {
                bytes[offset] = 0x47
                bytes[offset + 1] = (seed and 0xFF).toByte()
                bytes[offset + 2] = ((seed shr 8) and 0xFF).toByte()
                offset += 188
            }
        }

    private fun playlistText(
        count: Int,
        mediaSequence: Long = 0L,
        directory: String = "/vod/live/1",
        tokenFor: (Int) -> String = { "v1" },
    ): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-TARGETDURATION:2")
        appendLine("#EXT-X-MEDIA-SEQUENCE:$mediaSequence")
        repeat(count) { index ->
            appendLine("#EXTINF:1.0,")
            appendLine("$directory/${index.toString().padStart(3, '0')}.ts?token=${tokenFor(index)}")
        }
        appendLine("#EXT-X-ENDLIST")
    }

    private fun parsePlaylist(
        count: Int,
        mediaSequence: Long = 0L,
        directory: String = "/vod/live/1",
        tokenFor: (Int) -> String = { "v1" },
    ): ReplayPlaylist = HlsMediaPlaylist.parse(
        playlistText(count, mediaSequence, directory, tokenFor),
        playlistBase,
    )

    private fun segmentPath(index: Int, directory: String = "/vod/live/1"): String =
        "$directory/${index.toString().padStart(3, '0')}.ts"

    private fun indexOf(request: TestHlsHttpServer.Request): Int? =
        request.path.substringAfterLast('/').substringBefore('.').toIntOrNull()

    private fun newSegmentsDir(): File =
        File(Files.createTempDirectory("replay-http").toFile(), "segments").apply { mkdirs() }

    private fun proofsOf(directory: File, playlist: ReplayPlaylist): ConcurrentHashMap<Int, ReplaySegmentProof> {
        val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
        playlist.segments.forEach { segment ->
            val file = File(directory, "${segment.index}.ts")
            ReplaySegmentManifest.proofFor(file, segment)?.let { proofs[segment.index] = it }
        }
        return proofs
    }

    private fun pathServing(payloads: List<ByteArray>): (TestHlsHttpServer.Request) -> TestHlsHttpServer.Response =
        { request ->
            val index = indexOf(request)
            if (index != null && index in payloads.indices && request.path.endsWith(".ts")) {
                TestHlsHttpServer.Response(body = payloads[index], contentType = "video/mp2t")
            } else {
                TestHlsHttpServer.Response(status = 404)
            }
        }

    @Test
    fun normalDownloadRequestsEachSegmentOnceAndStoresValidProofs() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..2).map { tsPackets(2, it + 1) }
            server.handler = pathServing(payloads)
            val playlist = parsePlaylist(3)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            val tracker = SegmentProgressTracker(playlist.totalDurationMs)
            val targets = ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = tracker,
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target -> ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index]) },
            )

            assertEquals(3, targets.size)
            payloads.indices.forEach { index ->
                val file = File(dir, "$index.ts")
                assertTrue(file.isFile)
                assertEquals(payloads[index].toList(), file.readBytes().toList())
                assertEquals(1, server.count(segmentPath(index)))
                assertTrue(ReplaySegmentReuse.canReuse(file, playlist.segments[index], proofs[index]))
            }
            assertEquals(payloads.sumOf { it.size.toLong() }, server.bytesServed)
            assertEquals(3, tracker.snapshot().completedSegments)
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun midSegmentNetworkDropFailsAndResumeOnlyRedownloadsFailedSegment() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..3).map { tsPackets(2, it + 1) }
            val playlist = parsePlaylist(4)
            // 分片 2 下载到一半后连接断开（三次重试都断流），其余分片正常。
            server.handler = { request ->
                val index = indexOf(request)
                if (index == 2) {
                    TestHlsHttpServer.Response(
                        body = payloads[2],
                        contentType = "video/mp2t",
                        dropAfterBytes = 100,
                    )
                } else {
                    pathServing(payloads)(request)
                }
            }
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            val failed = runCatching {
                ReplaySegmentDownloader(testHlsClient(server), dir).download(
                    playlist = playlist,
                    tracker = SegmentProgressTracker(playlist.totalDurationMs),
                    onSegmentReady = { segment, target ->
                        proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                    },
                    reusableExisting = { segment, target ->
                        ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                    },
                )
            }
            assertTrue("断流后必须失败而不是静默降级", failed.isFailure)
            assertEquals(3, server.count(segmentPath(2)))
            listOf(0, 1, 3).forEach { index ->
                assertTrue("已完整下载的分片应保留：$index", File(dir, "$index.ts").isFile)
                assertTrue(proofs.containsKey(index))
            }
            assertFalse(File(dir, "2.ts").exists())
            assertFalse("断流残片不得留作可复用分片", File(dir, "2.ts.part").exists())

            // 网络恢复后再次下载：只重新请求失败分片，已完成分片按权威证明复用。
            server.resetCounters()
            server.handler = pathServing(payloads)
            val resumed = ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target ->
                    ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                },
            )
            assertEquals(4, resumed.size)
            assertEquals(setOf(segmentPath(2)), server.requests.map { it.path }.toSet())
            assertEquals(1, server.count(segmentPath(2)))
            payloads.indices.forEach { index ->
                assertTrue(ReplaySegmentReuse.canReuse(File(dir, "$index.ts"), playlist.segments[index], proofs[index]))
            }
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun networkDropAtThirtyAndSeventyPercentResumesOnlyFailedSegment() = runBlocking {
        listOf(3 to "30%", 7 to "70%").forEach { (failIndex, label) ->
            val server = TestHlsHttpServer()
            val dir = newSegmentsDir()
            try {
                val payloads = (0 until 10).map { tsPackets(2, it + 51) }
                val playlist = parsePlaylist(10)
                server.handler = { request ->
                    val index = indexOf(request)
                    if (index == failIndex) {
                        TestHlsHttpServer.Response(body = payloads[failIndex], dropAfterBytes = 60)
                    } else {
                        pathServing(payloads)(request)
                    }
                }
                val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
                val failed = runCatching {
                    ReplaySegmentDownloader(testHlsClient(server), dir).download(
                        playlist = playlist,
                        tracker = SegmentProgressTracker(playlist.totalDurationMs),
                        onSegmentReady = { segment, target ->
                            proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                        },
                        reusableExisting = { segment, target ->
                            ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                        },
                    )
                }
                assertTrue("$label 处断流应失败", failed.isFailure)
                assertEquals("$label 失败分片按上限重试", 3, server.count(segmentPath(failIndex)))
                assertFalse(File(dir, "$failIndex.ts").exists())
                assertTrue(
                    "$label 应保留其他已完成分片",
                    (0 until 10).any { it != failIndex && File(dir, "$it.ts").isFile },
                )

                server.resetCounters()
                server.handler = pathServing(payloads)
                ReplaySegmentDownloader(testHlsClient(server), dir).download(
                    playlist = playlist,
                    tracker = SegmentProgressTracker(playlist.totalDurationMs),
                    onSegmentReady = { segment, target ->
                        proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                    },
                    reusableExisting = { segment, target ->
                        ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                    },
                )
                assertEquals(
                    "$label 恢复后只重下失败分片",
                    setOf(segmentPath(failIndex)),
                    server.requests.map { it.path }.toSet(),
                )
                assertEquals(1, server.requests.size)
            } finally {
                server.close()
                dir.parentFile?.deleteRecursively()
            }
        }
    }

    @Test
    fun rateLimitAndServerErrorsRetryThenSucceed() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payload = tsPackets(2, 9)
            val playlist = parsePlaylist(1)
            val attempts = java.util.concurrent.atomic.AtomicInteger(0)
            server.handler = { request ->
                when (attempts.incrementAndGet()) {
                    1 -> TestHlsHttpServer.Response(status = 429)
                    2 -> TestHlsHttpServer.Response(status = 503)
                    else -> pathServing(listOf(payload))(request)
                }
            }
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            val targets = ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target -> ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index]) },
            )
            assertEquals(1, targets.size)
            assertEquals(3, attempts.get())
            assertEquals(payload.toList(), File(dir, "0.ts").readBytes().toList())
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun forbiddenNotFoundAndGoneFailWithoutLeavingTargetOrPartial() = runBlocking {
        listOf(403, 404, 410).forEach { status ->
            val server = TestHlsHttpServer()
            val dir = newSegmentsDir()
            try {
                val playlist = parsePlaylist(1)
                server.handler = { TestHlsHttpServer.Response(status = status) }
                val result = runCatching {
                    ReplaySegmentDownloader(testHlsClient(server), dir).download(
                        playlist = playlist,
                        tracker = SegmentProgressTracker(playlist.totalDurationMs),
                        reusableExisting = { _, _ -> false },
                    )
                }
                val error = result.exceptionOrNull()
                assertTrue("HTTP $status 应失败", error is ReplayDownloadException)
                assertTrue(error!!.message.orEmpty().contains("HTTP $status"))
                assertEquals("HTTP $status 按上限重试 3 次", 3, server.count(segmentPath(0)))
                assertFalse(File(dir, "0.ts").exists())
                assertFalse(File(dir, "0.ts.part").exists())
                assertTrue(
                    "不得残留 .ts.part 残片：${dir.listFiles()?.map { it.name }}",
                    dir.listFiles().orEmpty().none { it.name.endsWith(".ts.part") },
                )
            } finally {
                server.close()
                dir.parentFile?.deleteRecursively()
            }
        }
    }

    @Test
    fun readTimeoutFailsAfterBoundedRetriesWithoutResidue() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val playlist = parsePlaylist(1)
            server.handler = { TestHlsHttpServer.Response(body = tsPackets(1, 1), delayMs = 600L) }
            val result = runCatching {
                ReplaySegmentDownloader(testHlsClient(server, readTimeoutMs = 150L), dir).download(
                    playlist = playlist,
                    tracker = SegmentProgressTracker(playlist.totalDurationMs),
                    reusableExisting = { _, _ -> false },
                )
            }
            assertTrue(result.isFailure)
            assertEquals(3, server.count(segmentPath(0)))
            assertFalse(File(dir, "0.ts").exists())
            assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".ts.part") })
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun missingTruncatedAndCorruptSegmentsAreRedownloadedNotReused() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..3).map { tsPackets(2, it + 1) }
            val playlist = parsePlaylist(4)
            server.handler = pathServing(payloads)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { _, _ -> false },
            )
            // A06 缺失：删除分片文件。
            assertTrue(File(dir, "1.ts").delete())
            // A08 截断：长度不再是整 TS 包。
            File(dir, "2.ts").writeBytes(payloads[2].copyOfRange(0, 188))
            // A07 损坏：长度正确但第二个 TS 包同步字节被破坏。
            val corrupt = payloads[3].copyOf()
            corrupt[188] = 0x00
            File(dir, "3.ts").writeBytes(corrupt)

            server.resetCounters()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target ->
                    ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                },
            )

            // 0 未变化可复用；1/2/3 分别因缺失/截断/损坏重新下载。
            assertEquals(
                setOf(segmentPath(1), segmentPath(2), segmentPath(3)),
                server.requests.map { it.path }.toSet(),
            )
            assertEquals(0, server.count(segmentPath(0)))
            payloads.indices.forEach { index ->
                assertEquals(payloads[index].toList(), File(dir, "$index.ts").readBytes().toList())
                assertTrue(ReplaySegmentReuse.canReuse(File(dir, "$index.ts"), playlist.segments[index], proofs[index]))
            }
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun legacyManifestWithoutSourceIdentityIsRejectedAndRedownloads() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..1).map { tsPackets(2, it + 3) }
            val playlist = parsePlaylist(2)
            server.handler = pathServing(payloads)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { _, _ -> false },
            )
            // 历史格式：只有 index/bytes/sha256，没有来源身份与 media sequence。
            val legacy = proofs.values.joinToString(",", "[", "]") { proof ->
                """{"index":${proof.index},"bytes":${proof.bytes},"sha256":"${proof.sha256}"}"""
            }
            val decoded = ReplaySegmentManifest.decode(legacy)
            assertTrue("缺少来源身份的历史条目必须丢弃", decoded.isEmpty())

            server.resetCounters()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target -> ReplaySegmentReuse.canReuse(target, segment, decoded[segment.index]) },
            )
            assertEquals(setOf(segmentPath(0), segmentPath(1)), server.requests.map { it.path }.toSet())
            assertEquals(2, server.requests.size)
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun queryParameterChangeRedownloadsOnlyChangedSegment() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..1).map { tsPackets(2, it + 5) }
            server.handler = pathServing(payloads)
            val oldPlaylist = parsePlaylist(2, tokenFor = { "v1" })
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = oldPlaylist,
                tracker = SegmentProgressTracker(oldPlaylist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { _, _ -> false },
            )
            // 新播放列表：index 0 URL 不变，index 1 查询参数（签名）变化但内容字节相同。
            val newPlaylist = parsePlaylist(2, tokenFor = { index -> if (index == 0) "v1" else "v2" })
            server.resetCounters()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = newPlaylist,
                tracker = SegmentProgressTracker(newPlaylist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target ->
                    ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                },
            )
            assertEquals(listOf(segmentPath(1)), server.requests.map { it.path })
            assertTrue(server.requests.single().query.contains("token=v2"))
            assertTrue(ReplaySegmentIdentity.matchesSource(requireNotNull(proofs[1]), newPlaylist.segments[1]))
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun mediaSequenceChangeInvalidatesAllReuse() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..1).map { tsPackets(2, it + 7) }
            server.handler = pathServing(payloads)
            val oldPlaylist = parsePlaylist(2, mediaSequence = 0L)
            val proofs = proofsOf(dir, oldPlaylist)
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = oldPlaylist,
                tracker = SegmentProgressTracker(oldPlaylist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { _, _ -> false },
            )
            val newPlaylist = parsePlaylist(2, mediaSequence = 100L)
            server.resetCounters()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = newPlaylist,
                tracker = SegmentProgressTracker(newPlaylist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target ->
                    ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                },
            )
            assertEquals(setOf(segmentPath(0), segmentPath(1)), server.requests.map { it.path }.toSet())
            assertEquals(2, server.requests.size)
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun playlistSegmentCountChangeReusesUnchangedAndDropsStaleSegments() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..3).map { tsPackets(2, it + 11) }
            server.handler = pathServing(payloads)
            val oldPlaylist = parsePlaylist(4)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = oldPlaylist,
                tracker = SegmentProgressTracker(oldPlaylist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { _, _ -> false },
            )
            // A18 分片数减少：不存在的分片文件必须清理，仍存在的有效分片复用。
            val shrunk = parsePlaylist(2)
            server.resetCounters()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = shrunk,
                tracker = SegmentProgressTracker(shrunk.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { segment, target ->
                    ReplaySegmentReuse.canReuse(target, segment, proofs[segment.index])
                },
            )
            assertTrue("过期分片文件应删除", !File(dir, "2.ts").exists() && !File(dir, "3.ts").exists())
            assertTrue(server.requests.isEmpty())
            assertTrue(File(dir, "0.ts").isFile && File(dir, "1.ts").isFile)
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun partialWithMatchingIdentityResumesWithRangeAndForeignPartialIsRemoved() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val playlist = parsePlaylist(1)
            val segment = playlist.segments.single()
            val payload = tsPackets(3, 21)
            val split = 100
            val partial = File(
                dir,
                "${segment.index}.${segment.sourceFingerprint.lowercase()}.${segment.mediaSequence}.ts.part",
            )
            partial.writeBytes(payload.copyOfRange(0, split))
            val foreign = File(dir, "${segment.index}.${"a".repeat(64)}.${segment.mediaSequence}.ts.part")
            foreign.writeBytes(ByteArray(10))

            server.handler = { request ->
                val range = request.rangeStart
                assertNotNull("应携带 Range 续传请求头", range)
                TestHlsHttpServer.Response(
                    status = 206,
                    body = payload.copyOfRange(split, payload.size),
                    contentType = "video/mp2t",
                    headers = mapOf("Content-Range" to "bytes $split-${payload.size - 1}/${payload.size}"),
                    supportRange = false,
                )
            }
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                reusableExisting = { _, _ -> false },
            )
            val target = File(dir, "0.ts")
            assertEquals(payload.toList(), target.readBytes().toList())
            assertEquals("bytes=$split-", server.requests.single().headers["range"])
            assertEquals(1, server.count(segmentPath(0)))
            assertFalse("其他来源身份残片必须清理", foreign.exists())
            assertFalse(partial.exists())
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun concurrentSegmentCompletionsMergeAllProofs() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..3).map { tsPackets(2, it + 31) }
            server.handler = pathServing(payloads)
            val playlist = parsePlaylist(4)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            val merged = CopyOnWriteArrayList<Int>()
            ReplaySegmentDownloader(testHlsClient(server), dir).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    val proof = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                    synchronized(proofs) {
                        val latest = ReplaySegmentManifest.decode(ReplaySegmentManifest.encode(proofs)).toMutableMap()
                        latest[segment.index] = proof
                        proofs.clear()
                        proofs.putAll(latest)
                        merged += latest.keys.sorted()
                    }
                },
                reusableExisting = { _, _ -> false },
            )
            assertEquals(setOf(0, 1, 2, 3), proofs.keys)
            assertEquals(setOf(0, 1, 2, 3), ReplaySegmentManifest.decode(ReplaySegmentManifest.encode(proofs)).keys)
            (0..3).forEach { index ->
                assertEquals(1, server.count(segmentPath(index)))
                assertTrue(ReplaySegmentIdentity.matchesSource(requireNotNull(proofs[index]), playlist.segments[index]))
            }
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun cancellationAbortsInFlightRequestAndLeavesNoTargetOrPartial() = runBlocking {
        val server = TestHlsHttpServer()
        val dir = newSegmentsDir()
        try {
            val payloads = (0..2).map { tsPackets(2, it + 41) }
            server.handler = { request ->
                if (indexOf(request) == 1) {
                    TestHlsHttpServer.Response(body = payloads[1], delayMs = 5_000L)
                } else {
                    pathServing(payloads)(request)
                }
            }
            val playlist = parsePlaylist(3)
            val job = launch(Dispatchers.IO) {
                ReplaySegmentDownloader(testHlsClient(server, readTimeoutMs = 10_000L), dir).download(
                    playlist = playlist,
                    tracker = SegmentProgressTracker(playlist.totalDurationMs),
                    reusableExisting = { _, _ -> false },
                )
            }
            withTimeout(5_000L) {
                while (server.requests.none { indexOf(it) == 1 }) delay(10L)
            }
            job.cancel()
            job.join()
            assertTrue("取消应传播 CancellationException", job.isCancelled)
            assertFalse(File(dir, "1.ts").exists())
            assertTrue(
                "取消不得留下分片 1 的残片：${dir.listFiles()?.map { it.name }}",
                dir.listFiles().orEmpty().none { it.name.startsWith("1.") && it.name.endsWith(".ts.part") },
            )
        } finally {
            server.close()
            dir.parentFile?.deleteRecursively()
        }
    }
}
