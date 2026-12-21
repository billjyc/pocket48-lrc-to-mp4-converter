package com.pockt48.lrc_to_cc_video.ui.taskcenter

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实 MainActivity 路由：作品页常驻任务中心入口、三个底栏保持不变、返回恢复作品页。 */
@RunWith(AndroidJUnit4::class)
class TaskCenterNavigationDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun worksEntryOpensTaskCenterAndBackReturnsToWorks() {
        compose.waitForIdle()
        compose.onNodeWithText("作品").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("works-task-center").assertIsDisplayed()
        compose.onNodeWithTag("works-task-center").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("仅显示本机仍有记录的任务").assertIsDisplayed()
        // 保持创作/作品/设置三个底部导航，不新增第四个入口。
        compose.onNodeWithText("创作").assertExists()
        compose.onNodeWithText("作品").assertExists()
        compose.onNodeWithText("设置").assertExists()
        // 系统返回与顶部返回一致，回到作品页。
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("works-task-center").assertIsDisplayed()
        compose.onNodeWithText("仅显示本机仍有记录的任务").assertDoesNotExist()
    }
}
