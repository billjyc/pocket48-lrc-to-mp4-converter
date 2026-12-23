package com.pockt48.lrc_to_cc_video.di

import com.pockt48.lrc_to_cc_video.data.replay.PublicStorageReplayPublisher
import com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadFiles
import com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadJournal
import com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadPublisher
import com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadRecordStore
import com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadWorkspace
import com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadsImpl
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxer
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Phase 10.2 回放 remux 装配。
 *
 * 生产实现固定为 [FfmpegRemuxer]（FFmpeg stream copy）；MediaExtractor + MediaMuxer 的
 * [com.pockt48.lrc_to_cc_video.data.replay.NativeMp4Remuxer] 仅在实验测试中使用，
 * 不在此绑定，也不会自动兜底。未来更换不同 FFmpeg 发行版只需替换 Data 层实现。
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class ReplayModule {
    @Binds
    abstract fun replayRemuxer(implementation: FfmpegRemuxer): ReplayRemuxer

    @Binds
    abstract fun replayDownloads(implementation: ReplayDownloadsImpl): ReplayDownloads

    @Binds
    abstract fun replayDownloadRecordStore(implementation: ReplayDownloadJournal): ReplayDownloadRecordStore

    @Binds
    abstract fun replayDownloadWorkspace(implementation: ReplayDownloadFiles): ReplayDownloadWorkspace

    @Binds
    abstract fun replayDownloadPublisher(implementation: PublicStorageReplayPublisher): ReplayDownloadPublisher
}
