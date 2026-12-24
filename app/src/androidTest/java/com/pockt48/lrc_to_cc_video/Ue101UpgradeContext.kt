package com.pockt48.lrc_to_cc_video

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assume.assumeTrue

/** 仅显式指定阶段的离线隔离包可执行，拒绝覆盖已存在的旧版证据。 */
internal fun upgradeContext(phase: String, area: String): Context {
    assumeTrue(InstrumentationRegistry.getArguments().getString("ue101Phase") == phase)
    val target = InstrumentationRegistry.getInstrumentation().targetContext
    check(target.packageName == "com.pockt48.lrc_to_cc_video.ue101")
    check(BuildConfig.AI_USE_FAKE && !BuildConfig.AI_PRODUCTION_ENABLED)
    val seed = phase == "seed"
    check(BuildConfig.VERSION_CODE == if (seed) 100 else 101)
    val root = File(target.noBackupFilesDir, "ue101-$area-upgrade")
    if (seed) check(root.mkdir()) else check(root.isDirectory)
    return object : ContextWrapper(target) {
        override fun getNoBackupFilesDir() = root
    }
}
