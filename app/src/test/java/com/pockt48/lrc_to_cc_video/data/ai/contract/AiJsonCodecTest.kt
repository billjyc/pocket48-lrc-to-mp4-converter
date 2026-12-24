package com.pockt48.lrc_to_cc_video.data.ai.contract

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiJsonCodecTest {
    private val examples = AiTestFixtures.examples()

    @Test
    fun createSourceOmitsLiveIdForOldClientsAndSerializesItWhenPresent() {
        val legacy = AiJsonCodec.encodeCreateJob(examples.create)
        assertFalse(JSONObject(legacy).getJSONObject("source").has("live_id"))
        assertEquals(examples.create, AiJsonCodec.decodeCreateJob(legacy))

        val liveId = "1341159893559480320"
        val request = examples.create.copy(
            source = examples.create.source.copy(liveId = liveId),
        )
        val encoded = JSONObject(AiJsonCodec.encodeCreateJob(request))
        assertEquals(liveId, encoded.getJSONObject("source").getString("live_id"))
        assertEquals(request, AiJsonCodec.decodeCreateJob(encoded.toString()))
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeCreateJob(
                examples.create.copy(source = examples.create.source.copy(liveId = "bad.id")),
            )
        }
    }

    @Test
    fun decodesLiveLookupStatesAndValidatesResultConsistency() {
        val liveId = "1341159893559480320"
        val notFound = AiJsonCodec.decodeLiveLookup(
            """{"schema_version":1,"live_id":"$liveId","status":"not_found"}""",
        )
        assertEquals(liveId, notFound.liveId)
        assertEquals(AiLiveLookupStatus.NotFound, notFound.status)
        assertNull(notFound.jobId)

        val status = examples.statusV2.copy(
            jobId = "job_live",
            status = AiJobState.Completed,
            revision = 12L,
            resultVersion = 2L,
            warnings = emptyList(),
            error = null,
        )
        val result = examples.resultV2.copy(jobId = "job_live", resultVersion = 2L)
        val completedJson = JSONObject()
            .put("schema_version", 1)
            .put("live_id", liveId)
            .put("status", "completed")
            .put("job_id", "job_live")
            .put("job_status", "completed")
            .put("revision", 12)
            .put("result_version", 2)
            .put("modules", JSONObject(AiJsonCodec.encodeStatus(status)).getJSONObject("modules"))
            .put("warnings", JSONArray())
            .put("result", JSONObject(AiJsonCodec.encodeResult(result)))
        val completed = AiJsonCodec.decodeLiveLookup(completedJson.toString())
        assertEquals(AiLiveLookupStatus.Completed, completed.status)
        assertEquals(AiJobState.Completed, completed.jobStatus)
        assertEquals("job_live", completed.jobId)
        assertEquals(2L, completed.resultVersion)
        assertEquals("回应观众", completed.result?.highlights?.single()?.title)

        completedJson
            .put("status", "pending")
            .put("job_status", "queued")
            .put("result_version", 0)
            .remove("result")
        val pendingLookup = AiJsonCodec.decodeLiveLookup(completedJson.toString())
        assertEquals(AiLiveLookupStatus.Pending, pendingLookup.status)
        assertEquals(AiJobState.Queued, pendingLookup.jobStatus)
        assertNull(pendingLookup.result)

        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeLiveLookup(
                completedJson.put("status", "completed").put("result_version", 0).toString(),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeLiveLookup("""{"schema_version":1,"live_id":"bad.id","status":"not_found"}""")
        }
    }

    @Test
    fun parsesAllPhase11ExamplesWithExactFields() {
        val declare = examples.declare
        assertEquals("m4a", declare.format)
        assertEquals("audio/mp4", declare.mime)
        assertEquals("aac", declare.codec)
        assertEquals(44100, declare.sampleRateHz)
        assertEquals(2, declare.channels)
        assertEquals(12000000L, declare.sizeBytes)
        assertEquals(900000L, declare.durationMs)
        assertEquals("a".repeat(64), declare.audioSha256)
        assertEquals("AAAAAAAAAAAAAAAAAAAAAA==", declare.contentMd5)

        val grant = examples.grant
        assertEquals("up_demo", grant.uploadId)
        assertEquals("mobile/v1/audio/20261212/demo", grant.objectKey)
        assertEquals("PUT", grant.method)
        assertEquals("https://oss.example.invalid/mobile/v1/audio/20261212/demo", grant.url)
        assertEquals(5, grant.headers.size)
        assertEquals("audio/mp4", grant.headers["Content-Type"])
        assertEquals(12000000L, grant.sizeBytes)
        assertEquals(1800000000000L, grant.expiresAtMs)

        val verified = examples.verified
        assertEquals("verified", verified.status)
        assertEquals("oss_content_md5", verified.checksumScope)
        assertEquals(1800085500000L, verified.bindUntilMs)

        val create = examples.create
        assertEquals(1, create.schemaVersion)
        assertEquals("up_demo", create.uploadId)
        assertEquals("local_demo", create.source.sourceId)
        assertEquals("demo-fingerprint", create.source.sourceFingerprint)
        assertEquals(901000L, create.source.durationMs)
        assertEquals(1000L, create.audio.audioOffsetMs)
        val danmaku = create.danmaku as AiDanmaku.Inline
        assertEquals(-200L, danmaku.offsetMs)
        assertEquals(listOf(AiDanmakuItem("d1", 12200L, "示例", "好听")), danmaku.items)
        assertEquals(AiCreateOptions("zh", highlights = true), create.options)

        val status = examples.status
        assertEquals("job_demo", status.jobId)
        assertEquals(AiJobState.PartialFailed, status.status)
        assertEquals(8L, status.revision)
        assertEquals(1L, status.resultVersion)
        assertNull(status.progress)
        assertEquals(AiModuleState.Completed, status.modules.summary)
        assertEquals(AiModuleState.Failed, status.modules.highlights)
        assertEquals("highlight_timeout", status.error?.code)
        assertEquals("高光分析超时", status.error?.message)
        assertEquals(true, status.error?.retryable)
        assertEquals("req_demo", status.error?.requestId)

        val result = examples.result
        assertEquals(1L, result.resultVersion)
        assertEquals("source_video_ms", result.timeBase)
        assertEquals("主播与观众互动。", result.summary.overview)
        assertEquals(11000L, result.summary.chapters.single().startMs)
        assertEquals(15000L, result.summary.chapters.single().endMs)
        assertEquals("开场", result.summary.chapters.single().title)
        assertEquals("回应留言", result.summary.chapters.single().description)
        assertTrue(result.highlights.isEmpty())
        assertEquals("fake", result.provenance.asrModel)
        assertEquals("v1", result.provenance.promptVersion)

        val failure = examples.failure
        assertEquals("idempotency_conflict", failure.code)
        assertEquals("请求内容已改变", failure.message)
        assertFalse(failure.retryable)
        assertEquals("req_2", failure.requestId)

        val caps = examples.capabilities
        assertTrue(caps.uploadEnabled)
        assertTrue(caps.analysisEnabled)
        assertTrue(caps.highlightsEnabled)
        assertEquals(44100, caps.profiles.single().sampleRatesHz.single())
        assertEquals(2, caps.profiles.single().channels.single())
        assertEquals(268435456L, caps.profiles.single().maxBytes)
        assertEquals(18000000L, caps.profiles.single().maxDurationMs)
        assertEquals(
            listOf("inline_danmaku", "highlights", "highlight_reanalysis", "highlight_review_budget"),
            caps.features,
        )
        assertEquals(262144L, caps.maxJsonBytes)
        assertEquals(2000, caps.maxInlineItems)

        val reanalysis = examples.reanalysis
        assertEquals(2L, reanalysis.baseResultVersion)
        assertEquals(AiReviewBudget.Compact, reanalysis.preferences.reviewBudget)
        assertEquals(listOf(AiHighlightCategory.Singing), reanalysis.preferences.prefer)
        assertTrue(reanalysis.preferences.avoid.isEmpty())
        assertEquals(AiDanmaku.Reuse, reanalysis.danmaku)
        assertFalse(reanalysis.allowPaidScan)

        assertEquals(AiJobState.Completed, examples.statusV2.status)
        assertEquals(12L, examples.statusV2.revision)
        assertEquals(2L, examples.statusV2.resultVersion)
        assertNull(examples.statusV2.error)

        val highlight = examples.resultV2.highlights.single()
        assertEquals("h1", highlight.id)
        assertEquals("interaction", highlight.category)
        assertEquals(82, highlight.score)
        assertEquals("回应观众", highlight.title)
        assertEquals(11000L, highlight.startMs)
        assertEquals(41000L, highlight.endMs)
        assertEquals(listOf("s1"), highlight.evidenceSegmentIds)
        assertEquals(listOf("d1"), highlight.evidenceDanmakuIds)
        assertTrue(highlight.needsReview)
        assertNull(highlight.evidenceExcerpt)
    }

    @Test
    fun roundTripsRequestsWithExactFieldSets() {
        val create = AiJsonCodec.encodeCreateJob(examples.create)
        val createKeys = JSONObject(create).keys().asSequence().toSet()
        assertEquals(setOf("schema_version", "upload_id", "source", "audio", "danmaku", "options"), createKeys)
        assertFalse(create.contains("replay_id"))
        assertEquals(examples.create, AiJsonCodec.decodeCreateJob(create))
        val danmakuObj = JSONObject(create).getJSONObject("danmaku")
        assertEquals(setOf("mode", "offset_ms", "items"), danmakuObj.keys().asSequence().toSet())
        assertEquals(
            setOf("id", "time_ms", "nickname", "text"),
            danmakuObj.getJSONArray("items").getJSONObject(0).keys().asSequence().toSet(),
        )

        val declare = AiJsonCodec.encodeDeclare(examples.declare)
        assertEquals(examples.declare, AiJsonCodec.decodeDeclare(declare))
        assertEquals(
            setOf("format", "mime", "codec", "sample_rate_hz", "channels", "size_bytes", "duration_ms", "audio_sha256", "content_md5"),
            JSONObject(declare).keys().asSequence().toSet(),
        )

        val reanalysis = AiJsonCodec.encodeReanalysis(examples.reanalysis)
        assertEquals(examples.reanalysis, AiJsonCodec.decodeReanalysis(reanalysis))
        assertEquals(
            setOf("base_result_version", "preferences", "danmaku", "allow_paid_scan"),
            JSONObject(reanalysis).keys().asSequence().toSet(),
        )
        assertEquals(
            setOf("review_budget", "prefer", "avoid"),
            JSONObject(reanalysis).getJSONObject("preferences").keys().asSequence().toSet(),
        )

        val login = AiJsonCodec.encodeLogin(AiLoginRequest("demo", "example"))
        assertEquals(setOf("username", "password"), JSONObject(login).keys().asSequence().toSet())
        assertEquals(AiLoginRequest("demo", "example"), AiJsonCodec.decodeLogin(login))

        assertEquals(examples.status, AiJsonCodec.decodeStatus(AiJsonCodec.encodeStatus(examples.status)))
        assertEquals(examples.result, AiJsonCodec.decodeResult(AiJsonCodec.encodeResult(examples.result)))
        assertEquals(examples.statusV2, AiJsonCodec.decodeStatus(AiJsonCodec.encodeStatus(examples.statusV2)))
        assertEquals(examples.resultV2, AiJsonCodec.decodeResult(AiJsonCodec.encodeResult(examples.resultV2)))

        val statusV2Json = JSONObject(AiJsonCodec.encodeStatus(examples.statusV2))
        assertTrue(statusV2Json.has("progress"))
        assertTrue(statusV2Json.isNull("progress"))
        assertTrue(statusV2Json.isNull("error"))
    }

    @Test
    fun encodesDanmakuModesStrictly() {
        assertEquals("""{"mode":"none"}""", AiJsonCodec.encodeCreateJob(
            examples.create.copy(danmaku = AiDanmaku.None),
        ).let { JSONObject(it).getJSONObject("danmaku").toString() })
        assertEquals("""{"mode":"reuse"}""", AiJsonCodec.encodeReanalysis(
            examples.reanalysis.copy(danmaku = AiDanmaku.Reuse),
        ).let { JSONObject(it).getJSONObject("danmaku").toString() })
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeCreateJob(examples.create.copy(danmaku = AiDanmaku.Reuse))
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeCreateJob(
                """{"schema_version":1,"upload_id":"u","source":{"source_id":"s","source_fingerprint":"f","duration_ms":1000},"audio":{"audio_sha256":"${"a".repeat(64)}","duration_ms":1000,"audio_offset_ms":0,"format":"m4a"},"danmaku":{"mode":"reuse"},"options":{"language":"zh","highlights":false}}""",
            )
        }
    }

    @Test
    fun rejectsContractViolationsInResponses() {
        val baseStatus = examples.status
        val statusJson = AiJsonCodec.encodeStatus(baseStatus)
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeStatus(JSONObject(statusJson).apply { remove("revision") }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeStatus(JSONObject(statusJson).apply { put("extra", 1) }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeStatus(JSONObject(statusJson).apply { put("revision", "8") }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeStatus(JSONObject(statusJson).apply { put("status", "running") }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeStatus(JSONObject(statusJson).apply { put("schema_version", 2) }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeStatus(JSONObject(statusJson).apply { remove("error") }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeStatus("not json")
        }

        val failureJson = """{"error":{"code":"idempotency_conflict","message":"x","retryable":false,"request_id":"r","extra":1}}"""
        assertThrows(AiContractException::class.java) { AiJsonCodec.decodeFailure(failureJson) }
        assertEquals("idempotency_conflict", AiJsonCodec.decodeFailure(
            """{"error":{"code":"idempotency_conflict","message":"请求内容已改变","retryable":false,"request_id":"req_2"}}""",
        ).code)

        val resultV2Json = AiJsonCodec.encodeResult(examples.resultV2)
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeResult(JSONObject(resultV2Json).apply { put("time_base", "audio_ms") }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeResult(
                JSONObject(resultV2Json).apply {
                    getJSONArray("highlights").getJSONObject(0).put("score", 101)
                }.toString(),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeResult(
                JSONObject(resultV2Json).apply {
                    getJSONArray("highlights").getJSONObject(0).put("evidence_excerpt", "")
                }.toString(),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeResult(
                JSONObject(resultV2Json).apply {
                    getJSONArray("highlights").getJSONObject(0).put("evidence_segment_ids", JSONArray().put(""))
                }.toString(),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeResult(JSONObject(resultV2Json).apply { put("job_id", "") }.toString())
        }

        val declareJson = AiJsonCodec.encodeDeclare(examples.declare)
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeDeclare(JSONObject(declareJson).apply { put("audio_sha256", "A".repeat(64)) }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeDeclare(JSONObject(declareJson).apply { put("size_bytes", 0) }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeDeclare(JSONObject(declareJson).apply { put("content_md5", "bad") }.toString())
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeCapabilities(
                """{"schema_version":1,"upload_enabled":true,"analysis_enabled":true,"highlights_enabled":true,"profiles":[],"features":[],"max_json_bytes":1,"max_inline_items":1,"extra":true}""",
            )
        }
    }

    @Test
    fun rejectsInvalidRequestsBeforeSending() {
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeCreateJob(
                examples.create.copy(
                    audio = examples.create.audio.copy(audioOffsetMs = 18_000_001L),
                ),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeCreateJob(
                examples.create.copy(options = AiCreateOptions("en", highlights = true)),
            )
        }
        assertThrows(AiContractException::class.java) {
            val duplicated = AiDanmaku.Inline(
                offsetMs = 0,
                items = listOf(
                    AiDanmakuItem("d1", 0, "a", "b"),
                    AiDanmakuItem("d1", 1, "a", "b"),
                ),
            )
            AiJsonCodec.encodeCreateJob(examples.create.copy(danmaku = duplicated))
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeReanalysis(
                examples.reanalysis.copy(
                    preferences = AiPreferences(
                        reviewBudget = AiReviewBudget.Standard,
                        prefer = listOf(AiHighlightCategory.Singing),
                        avoid = listOf(AiHighlightCategory.Singing),
                    ),
                ),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeReanalysis(
                """{"base_result_version":2,"preferences":{"prefer":["singing","singing"]},"danmaku":{"mode":"reuse"}}""",
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeReanalysis(
                """{"base_result_version":0,"preferences":{},"danmaku":{"mode":"reuse"}}""",
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeLogin(AiLoginRequest("", "p"))
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeToken("""{"access_token":"t","token_type":"Basic","expires_at_ms":1}""")
        }
    }

    @Test
    fun encodesAndDecodesCloudHighlightReviewContractStrictly() {
        val update = AiCloudReviewUpdate(
            expectedReviewVersion = 2,
            baseResultVersion = 3,
            status = AiReviewStatus.Adopted,
            edited = AiTimeRange(12_000, 30_000),
        )
        val encoded = JSONObject(AiJsonCodec.encodeHighlightReviewUpdate(update))
        assertEquals(
            setOf(
                "expected_review_version",
                "base_result_version",
                "status",
                "edited_start_ms",
                "edited_end_ms",
            ),
            encoded.keys().asSequence().toSet(),
        )
        assertEquals(2L, encoded.getLong("expected_review_version"))
        assertEquals(3L, encoded.getLong("base_result_version"))
        assertEquals("adopted", encoded.getString("status"))
        assertEquals(12_000L, encoded.getLong("edited_start_ms"))

        val cleared = JSONObject(
            AiJsonCodec.encodeHighlightReviewUpdate(update.copy(edited = null)),
        )
        assertEquals(
            setOf("expected_review_version", "base_result_version", "status"),
            cleared.keys().asSequence().toSet(),
        )
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeHighlightReviewUpdate(update.copy(edited = AiTimeRange(20, 10)))
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeHighlightReviewUpdate(update.copy(baseResultVersion = 0))
        }

        val snapshot = AiJsonCodec.decodeHighlightReviews(
            """{"schema_version":1,"job_id":"job_1","result_version":3,"reviews":[{"highlight_id":"h1","status":"adopted","edited_start_ms":12000,"edited_end_ms":30000,"base_result_version":2,"result_version":3,"review_version":4,"updated_at_ms":99},{"highlight_id":"h2","status":"pending","base_result_version":3,"result_version":3,"review_version":1,"updated_at_ms":98,"conflict":"range_invalid"}]}""",
        )
        assertEquals("job_1", snapshot.jobId)
        assertEquals(3L, snapshot.resultVersion)
        assertEquals(2, snapshot.reviews.size)
        assertEquals(
            AiCloudHighlightReview(
                highlightId = "h1",
                status = AiReviewStatus.Adopted,
                edited = AiTimeRange(12_000, 30_000),
                baseResultVersion = 2,
                resultVersion = 3,
                reviewVersion = 4,
                updatedAtMs = 99,
            ),
            snapshot.reviews[0],
        )
        assertEquals("range_invalid", snapshot.reviews[1].conflict)
        assertNull(snapshot.reviews[1].edited)
        assertEquals(snapshot.reviews[0], AiJsonCodec.decodeHighlightReview(
            """{"highlight_id":"h1","status":"adopted","edited_start_ms":12000,"edited_end_ms":30000,"base_result_version":2,"result_version":3,"review_version":4,"updated_at_ms":99}""",
        ))
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeHighlightReviews(
                """{"schema_version":1,"job_id":"job_1","result_version":3,"reviews":[{"highlight_id":"h1","status":"adopted","edited_start_ms":12000,"base_result_version":2,"result_version":3,"review_version":4,"updated_at_ms":99}]}""",
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeHighlightReviews(
                """{"schema_version":1,"job_id":"job_1","result_version":3,"reviews":[],"extra":1}""",
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeHighlightReview(
                """{"highlight_id":"h1","status":"unknown","base_result_version":2,"result_version":3,"review_version":4,"updated_at_ms":99}""",
            )
        }
    }

    @Test
    fun encodesCloudHighlightReviewBatchStrictly() {
        val request = AiCloudReviewBatchUpdate(
            baseResultVersion = 2,
            reviews = listOf(
                AiCloudReviewBatchItem(
                    highlightId = "h1",
                    expectedReviewVersion = 1,
                    status = AiReviewStatus.Adopted,
                    edited = AiTimeRange(1_500, 4_500),
                ),
                AiCloudReviewBatchItem(
                    highlightId = "h2",
                    expectedReviewVersion = 0,
                    status = AiReviewStatus.Rejected,
                    edited = null,
                ),
            ),
        )
        val encoded = JSONObject(AiJsonCodec.encodeHighlightReviewBatchUpdate(request))
        assertEquals(setOf("base_result_version", "reviews"), encoded.keys().asSequence().toSet())
        assertEquals(2L, encoded.getLong("base_result_version"))
        val reviews = encoded.getJSONArray("reviews")
        assertEquals(2, reviews.length())
        val adopted = reviews.getJSONObject(0)
        assertEquals(
            setOf(
                "highlight_id",
                "expected_review_version",
                "status",
                "edited_start_ms",
                "edited_end_ms",
            ),
            adopted.keys().asSequence().toSet(),
        )
        assertEquals("h1", adopted.getString("highlight_id"))
        assertEquals(1L, adopted.getLong("expected_review_version"))
        assertEquals("adopted", adopted.getString("status"))
        assertEquals(1_500L, adopted.getLong("edited_start_ms"))
        assertEquals(4_500L, adopted.getLong("edited_end_ms"))
        val rejected = reviews.getJSONObject(1)
        assertEquals(
            setOf("highlight_id", "expected_review_version", "status"),
            rejected.keys().asSequence().toSet(),
        )
        assertEquals("rejected", rejected.getString("status"))

        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeHighlightReviewBatchUpdate(request.copy(reviews = emptyList()))
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeHighlightReviewBatchUpdate(request.copy(baseResultVersion = 0))
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeHighlightReviewBatchUpdate(
                request.copy(reviews = request.reviews + request.reviews.first()),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeHighlightReviewBatchUpdate(
                request.copy(
                    reviews = listOf(
                        request.reviews.first().copy(edited = AiTimeRange(4_500, 1_500)),
                    ),
                ),
            )
        }
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.encodeHighlightReviewBatchUpdate(
                request.copy(
                    reviews = listOf(
                        request.reviews.first().copy(expectedReviewVersion = -1),
                    ),
                ),
            )
        }
    }

    @Test
    fun cachesSnapshotAndOperationRecordsStrictly() {
        val snapshot = com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot(
            jobId = examples.status.jobId,
            status = examples.status,
            source = com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity(
                examples.create.source.sourceId,
                examples.create.source.sourceFingerprint,
                examples.create.source.durationMs,
            ),
            result = examples.result,
            resultVersion = 1L,
            resultSyncPending = false,
            updatedAtMs = 123L,
        )
        assertEquals(snapshot, AiJsonCodec.decodeSnapshot(AiJsonCodec.encodeSnapshot(snapshot)))
        assertThrows(AiContractException::class.java) {
            val encoded = JSONObject(AiJsonCodec.encodeSnapshot(snapshot))
            encoded.put("job_id", "other")
            AiJsonCodec.decodeSnapshot(encoded.toString())
        }
        val record = com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord(
            operationId = "op",
            kind = com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind.CreateJob,
            idempotencyKey = "123e4567-e89b-12d3-a456-426614174000",
            requestSnapshot = "{}",
            state = com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState.Pending,
            jobId = null,
            updatedAtMs = 1L,
        )
        assertEquals(record, AiJsonCodec.decodeOperationRecord(AiJsonCodec.encodeOperationRecord(record)))
        assertThrows(AiContractException::class.java) {
            AiJsonCodec.decodeOperationRecord(
                JSONObject(AiJsonCodec.encodeOperationRecord(record)).apply { put("idempotency_key", "has space") }.toString(),
            )
        }
        val credentials = com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials(
            scope = com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope.of(AiTestFixtures.server, "Demo"),
            accessToken = "token",
            expiresAtMs = 55L,
        )
        assertEquals(credentials, AiJsonCodec.decodeCredentials(AiJsonCodec.encodeCredentials(credentials)))
        assertEquals("demo", credentials.scope.account)
    }
}
