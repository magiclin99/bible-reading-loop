package io.github.magiclin99.bibleloop

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 在 JVM 上把真畫面畫出來（沒有模擬器時的驗證方式）。輸出在 app/build/screenshots/。 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    private fun waitText(t: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun daily() {
        waitText("第 1 天")
        waitText("第 1 章")
        shot("01-daily-nt")
        rule.onNodeWithText("舊約").performClick()
        waitText("創世記 1:1-23")
        shot("02-daily-ot")
        // 點有註解的經節展開註解
        rule.onAllNodesWithText("起初", substring = true).onFirst().performClick()
        rule.onNodeWithContentDescription("更多").performClick()
        shot("03-menu")
        rule.onNodeWithText("收合經文，只看綱目").performClick()
        shot("04-folded")
    }

    @Test fun notesAndRef() {
        waitText("第 1 章")
        rule.onAllNodesWithText("耶穌", substring = true).onFirst().performClick()
        waitText("註1")
        shot("05-notes")
        rule.onNodeWithContentDescription("更多").performClick()
        rule.onNodeWithText("日程表").performClick()
        waitText("已讀 0")
        shot("06-schedule")
        // 往上捲：清單不可從進度列底下透出來
        rule.onNodeWithText("第 4 天", substring = true).performTouchInput { swipeUp(durationMillis = 400) }
        shot("06b-schedule-scrolled")
    }

    @Test fun themes() {
        waitText("第 1 章")
        rule.onAllNodesWithText("耶穌", substring = true).onFirst().performClick()
        waitText("註1")
        fun pick(name: String, file: String) {
            rule.onNodeWithContentDescription("更多").performClick()
            rule.onNodeWithText("閱讀設定").performClick()
            waitText("行距")
            if (file == "11-settings") shot(file)
            rule.onNodeWithText(name).performClick()
            androidx.test.espresso.Espresso.pressBack()
            rule.waitForIdle()
            if (file != "11-settings") shot(file)
        }
        pick("米白", "11-settings")
        pick("護眼", "12-sepia")
        pick("夜間", "13-night")
        pick("純黑", "14-black")
    }

    @Test fun bible() {
        rule.onNodeWithText("聖經").performClick()
        waitText("創世記")
        shot("07-books")
        rule.onAllNodesWithText("新約").onFirst().performClick()
        waitText("約翰福音")
        rule.onNodeWithText("約翰福音").performClick()
        rule.onNodeWithText("3").performClick()
        waitText("尼哥底母")
        shot("08-chapter")
        rule.onNode(hasContentDescription("搜尋")).performClick()
        rule.onNode(hasText("搜尋經文", substring = true)).performTextInput("神愛世人")
        waitText("共 ")
        shot("09-search")
        rule.onAllNodesWithText("約翰福音 3:16").onFirst().performClick()
        waitText("獨生子")
        rule.mainClock.advanceTimeBy(500)
        shot("10-jump-to-verse")
    }
}
