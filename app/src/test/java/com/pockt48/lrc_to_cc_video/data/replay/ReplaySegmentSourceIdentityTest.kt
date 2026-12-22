package com.pockt48.lrc_to_cc_video.data.replay

import com.pockt48.lrc_to_cc_video.data.replay.hls.ReplaySegmentDownloader
import com.pockt48.lrc_to_cc_video.data.replay.hls.SegmentProgressTracker
import com.pockt48.lrc_to_cc_video.domain.model.ReplayPlaylist
import com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1：分片完整性证明必须绑定当前播放列表的分片来源身份（完整 URL 指纹 + media sequence）。
 * 相同 segment index 不再意味着相同媒体分片。
 */
class ReplaySegmentSourceIdentityTest {
    private fun tsPackets(count: Int, payload: Byte = 0): ByteArray =
        ByteArray(188 * count).also { bytes ->
            var offset = 0
            while (offset < bytes.size) {
                bytes[offset] = 0x47
                if (payload != 0.toByte()) bytes[offset + 1] = payload
                offset += 188
            }
        }

    private fun segment(
        index: Int,
        url: String,
        mediaSequence: Long? = index.toLong(),
    ): ReplaySegment = ReplaySegment(
        index = index,
        url = url,
        durationMs = 1_000L,
        sourceFingerprint = requireNotNull(ReplaySegmentIdentity.fingerprint(url)),
        mediaSequence = mediaSequence,
    )

    private fun proof(file: File, segment: ReplaySegment): ReplaySegmentProof =
        requireNotNull(ReplaySegmentManifest.proofFor(file, segment))

    private fun file(dir: File, index: Int, bytes: ByteArray): File =
        File(dir, "$index.ts").apply { writeBytes(bytes) }

    @Test
    fun samePlaylistSameUrlSameDigestAllowsReuse() {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val url = "https://idol-vod.48.cn/vod/live/1/010.ts?token=v1"
            val seg = segment(10, url, mediaSequence = 42L)
            val file = file(dir, 10, tsPackets(2, 1))
            val stored = proof(file, seg)
            assertTrue(ReplaySegmentReuse.canReuse(file, seg, stored))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sameIndexDifferentUrlIsRejectedEvenWhenSha256StillMatches() {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            // 核心回归：index 相同、旧文件内容/SHA-256 完全不变，但新播放列表对应另一个媒体 URL。
            val oldUrl = "https://idol-vod.48.cn/vod/live/1/010.ts?token=old"
            val newUrl = "https://idol-vod.48.cn/vod/live/1/010.ts?token=new"
            val oldSegment = segment(10, oldUrl)
            val newSegment = segment(10, newUrl)
            val file = file(dir, 10, tsPackets(2, 2))
            val oldProof = proof(file, oldSegment)

            assertFalse(ReplaySegmentReuse.canReuse(file, newSegment, oldProof))
            // 证明本身未损坏：仅来源身份不再匹配。
            assertTrue(ReplaySegmentInspector.matchesProof(file, oldProof))
            assertFalse(ReplaySegmentIdentity.matchesSource(oldProof, newSegment))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun urlQueryChangesThatAffectMediaIdentityAreNotTreatedAsSameSource() {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val first = segment(0, "https://idol-vod.48.cn/vod/1/000.ts?media=1&expires=100")
            val second = segment(0, "https://idol-vod.48.cn/vod/1/000.ts?media=2&expires=100")
            val file = file(dir, 0, tsPackets(1, 3))
            val stored = proof(file, first)
            assertFalse(ReplaySegmentReuse.canReuse(file, second, stored))
            // 相同路径但不同查询参数：完整 URL 指纹不同，不能误判为同一媒体资源。
            assertFalse(first.sourceFingerprint == second.sourceFingerprint)
            // 原始签名查询参数不持久化到证明中。
            assertFalse(ReplaySegmentManifest.encode(mapOf(0 to stored)).contains("expires"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sameUrlDifferentMediaSequenceIsRejected() {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val url = "https://idol-vod.48.cn/vod/live/1/010.ts"
            val oldSegment = segment(10, url, mediaSequence = 42L)
            val shiftedSegment = segment(10, url, mediaSequence = 43L)
            val file = file(dir, 10, tsPackets(2, 4))
            val stored = proof(file, oldSegment)
            assertFalse(ReplaySegmentReuse.canReuse(file, shiftedSegment, stored))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun legacyManifestWithoutSourceIdentityIsNotReusedButOtherVerifiedProofsAreKept() {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val seg0 = segment(0, "https://idol-vod.48.cn/vod/1/000.ts")
            val seg1 = segment(1, "https://idol-vod.48.cn/vod/1/001.ts")
            val file0 = file(dir, 0, tsPackets(1, 5))
            val file1 = file(dir, 1, tsPackets(1, 6))
            val sha0 = proof(file0, seg0).sha256
            val newProof1 = proof(file1, seg1)
            // 混合 manifest：index 0 为历史条目（缺 urlFingerprint/mediaSequence），index 1 为新格式。
            val legacyJson = """[{"index":0,"bytes":188,"sha256":"$sha0"},""" +
                """{"index":1,"urlFingerprint":"${newProof1.urlFingerprint}","mediaSequence":${newProof1.mediaSequence},"bytes":${newProof1.bytes},"sha256":"${newProof1.sha256}"}]"""
            val decoded = ReplaySegmentManifest.decode(legacyJson)
            assertEquals(setOf(1), decoded.keys)
            assertNull(decoded[0])
            assertFalse(ReplaySegmentReuse.canReuse(file0, seg0, decoded[0]))
            assertTrue(ReplaySegmentReuse.canReuse(file1, seg1, decoded[1]))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun lengthShaAndTsStructureMismatchesAreRejected() {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val seg = segment(0, "https://idol-vod.48.cn/vod/1/000.ts")
            val file = file(dir, 0, tsPackets(2, 7))
            val stored = proof(file, seg)
            assertTrue(ReplaySegmentReuse.canReuse(file, seg, stored))

            // 文件长度变化。
            file.writeBytes(tsPackets(1, 7))
            assertFalse(ReplaySegmentReuse.canReuse(file, seg, stored))

            // 同长度但 SHA-256 不匹配。
            val changed = tsPackets(2, 7).also { it[it.lastIndex] = 0x11 }
            file.writeBytes(changed)
            assertFalse(ReplaySegmentReuse.canReuse(file, seg, stored))

            // TS 结构损坏：第二个 TS 包同步字节错误（首字节仍正确）。
            val corrupt = tsPackets(2, 7).also { it[188] = 0x00 }
            file.writeBytes(corrupt)
            val corruptProof = proof(file, seg)
            assertFalse(ReplaySegmentReuse.canReuse(file, seg, corruptProof))
            assertFalse(ReplaySegmentInspector.matchesProof(file, stored))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun singleSegmentIdentityChangeOnlyRedownloadsThatSegment() = runBlocking {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val directory = File(dir, "segments").apply { mkdirs() }
            val old0 = segment(0, "https://idol-vod.48.cn/vod/1/000.ts")
            val old1 = segment(1, "https://idol-vod.48.cn/vod/1/001.ts")
            val old2 = segment(2, "https://idol-vod.48.cn/vod/1/002.ts")
            val bytes0 = tsPackets(2, 1)
            val bytes1 = tsPackets(2, 2)
            val bytes2 = tsPackets(2, 3)
            val file0 = file(directory, 0, bytes0)
            val file1 = file(directory, 1, bytes1)
            val file2 = file(directory, 2, bytes2)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            proofs[0] = proof(file0, old0)
            proofs[1] = proof(file1, old1)
            proofs[2] = proof(file2, old2)

            // 新播放列表：index 1 的 URL 变化但返回内容与旧文件完全相同（SHA-256 相同）。
            val new1 = segment(1, "https://idol-vod.48.cn/vod/1/001.ts?token=rotated")
            val requested = CopyOnWriteArrayList<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                requested += request.url.toString()
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bytes1.toResponseBody("video/mp2t".toMediaType()))
                    .build()
            }.build()
            val playlist = ReplayPlaylist(
                segments = listOf(old0, new1, old2),
                totalDurationMs = 3_000L,
            )
            val downloader = ReplaySegmentDownloader(client, directory)
            val tracker = SegmentProgressTracker(playlist.totalDurationMs)
            val reclaimed: List<File> = downloader.download(
                playlist = playlist,
                tracker = tracker,
                onSegmentReady = { seg, target ->
                    proofs[seg.index] = proof(target, seg)
                },
                reusableExisting = { seg, target ->
                    ReplaySegmentReuse.canReuse(target, seg, proofs[seg.index])
                },
            )

            // 仅身份变化的 index 1 被重新请求；index 0/2 复用，未被清空或重下。
            assertEquals(listOf(new1.url), requested)
            assertEquals(listOf(file0.absolutePath, file1.absolutePath, file2.absolutePath), reclaimed.map { it.absolutePath })
            assertTrue(file0.isFile)
            assertTrue(file1.isFile)
            assertTrue(file2.isFile)
            assertEquals(bytes1.toList(), file1.readBytes().toList())
            val updatedProof1 = requireNotNull(proofs[1])
            assertTrue(ReplaySegmentIdentity.matchesSource(updatedProof1, new1))
            assertTrue(ReplaySegmentReuse.canReuse(file0, old0, proofs[0]))
            assertTrue(ReplaySegmentReuse.canReuse(file2, old2, proofs[2]))
            // 并发/逐片更新后 manifest 保留全部三个分片证明。
            val encoded = ReplaySegmentManifest.encode(proofs)
            assertEquals(setOf(0, 1, 2), ReplaySegmentManifest.decode(encoded).keys)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun interruptedRecoveryReusesOnlyConfirmedSegmentsAndRegeneratesOthers() = runBlocking {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val directory = File(dir, "segments").apply { mkdirs() }
            val seg0 = segment(0, "https://idol-vod.48.cn/vod/1/000.ts")
            val seg1 = segment(1, "https://idol-vod.48.cn/vod/1/001.ts")
            val seg2Old = segment(2, "https://idol-vod.48.cn/vod/1/002.ts")
            val bytes0 = tsPackets(2, 1)
            val bytes1 = tsPackets(2, 2)
            val bytes2 = tsPackets(2, 3)
            val file0 = file(directory, 0, bytes0)
            val file1 = file(directory, 1, bytes1)
            val file2 = file(directory, 2, bytes2)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            // index 0 有完整新证明；index 1 为历史条目/缺来源身份（不放入证明）；index 2 来源身份已变化。
            proofs[0] = proof(file0, seg0)
            proofs[2] = proof(file2, seg2Old)

            val seg2New = segment(2, "https://idol-vod.48.cn/vod/1/002-new.ts")
            val requested = CopyOnWriteArrayList<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                requested += request.url.toString()
                val body = when {
                    request.url.toString() == seg1.url -> bytes1
                    else -> bytes2
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("video/mp2t".toMediaType()))
                    .build()
            }.build()
            val playlist = ReplayPlaylist(
                segments = listOf(seg0, seg1, seg2New),
                totalDurationMs = 3_000L,
            )
            val tracker = SegmentProgressTracker(playlist.totalDurationMs)
            ReplaySegmentDownloader(client, directory).download(
                playlist = playlist,
                tracker = tracker,
                onSegmentReady = { seg, target -> proofs[seg.index] = proof(target, seg) },
                reusableExisting = { seg, target -> ReplaySegmentReuse.canReuse(target, seg, proofs[seg.index]) },
            )

            // 仅 index 1（缺权威来源证明）与 index 2（身份变化）重新下载；index 0 复用。
            assertEquals(setOf(seg1.url, seg2New.url), requested.toSet())
            assertEquals(2, requested.size)
            assertTrue(ReplaySegmentReuse.canReuse(file0, seg0, proofs[0]))
            assertTrue(ReplaySegmentIdentity.matchesSource(requireNotNull(proofs[1]), seg1))
            assertTrue(ReplaySegmentIdentity.matchesSource(requireNotNull(proofs[2]), seg2New))
            assertEquals(setOf(0, 1, 2), ReplaySegmentManifest.decode(ReplaySegmentManifest.encode(proofs)).keys)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun partialFragmentIsBoundToSourceIdentityAndNotResumedAcrossIdentityChange() = runBlocking {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val directory = File(dir, "segments").apply { mkdirs() }
            val oldSegment = segment(0, "https://idol-vod.48.cn/vod/1/000.ts?token=old", mediaSequence = 5L)
            val newSegment = segment(0, "https://idol-vod.48.cn/vod/1/000.ts?token=new", mediaSequence = 5L)
            // 旧身份残片存在：不能把新分片请求以 Range 追加到旧残片上。
            val legacyPartial = File(directory, "0.${oldSegment.sourceFingerprint}.5.ts.part")
            legacyPartial.writeBytes(tsPackets(1, 9))
            val newBytes = tsPackets(2, 8)
            var rangeHeader: String? = null
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                rangeHeader = request.header("Range")
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(newBytes.toResponseBody("video/mp2t".toMediaType()))
                    .build()
            }.build()
            val playlist = ReplayPlaylist(segments = listOf(newSegment), totalDurationMs = 1_000L)
            ReplaySegmentDownloader(client, directory).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                reusableExisting = { _, _ -> false },
            )
            assertNull("来源身份变化不得续写旧残片", rangeHeader)
            assertTrue(legacyPartial.isFile.not())
            assertEquals(newBytes.toList(), File(directory, "0.ts").readBytes().toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun concurrentSegmentCompletionsDoNotLoseProofs() = runBlocking {
        val dir = Files.createTempDirectory("replay-identity").toFile()
        try {
            val directory = File(dir, "segments").apply { mkdirs() }
            val segments = (0..3).map { index ->
                segment(index, "https://idol-vod.48.cn/vod/1/${index.toString().padStart(3, '0')}.ts")
            }
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val body = tsPackets(2, request.url.pathSegments.last().take(3).toInt().toByte())
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("video/mp2t".toMediaType()))
                    .build()
            }.build()
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            val playlist = ReplayPlaylist(segments = segments, totalDurationMs = 4_000L)
            ReplaySegmentDownloader(client, directory).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { seg, target ->
                    // 模拟协调器的串行合并：每次基于最新 manifest 读改写，不覆盖其他分片证明。
                    synchronized(proofs) {
                        val latest = ReplaySegmentManifest.decode(ReplaySegmentManifest.encode(proofs)).toMutableMap()
                        latest[seg.index] = proof(target, seg)
                        proofs.clear()
                        proofs.putAll(latest)
                    }
                },
                reusableExisting = { _, _ -> false },
            )
            assertEquals(setOf(0, 1, 2, 3), proofs.keys)
            segments.forEach { seg ->
                assertTrue(ReplaySegmentIdentity.matchesSource(requireNotNull(proofs[seg.index]), seg))
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
