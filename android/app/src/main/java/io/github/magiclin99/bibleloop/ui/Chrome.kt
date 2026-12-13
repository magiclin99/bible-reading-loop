package io.github.magiclin99.bibleloop.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 閱讀畫面最大化：往下讀時頂列與底部導覽一起讓開，往回捲一點就回來。
 * 經文畫在整個螢幕上，底部的導覽列、播放列浮在上面，清單底部留足空間讓最後一節捲得上來。
 */
@Stable
class Chrome {
    var hidden by mutableStateOf(false)
    /** 底部浮層（播放列＋導覽列）的高度，不含系統導覽列 */
    var bottomOverlay by mutableStateOf(80.dp)
}

val LocalChrome = staticCompositionLocalOf { Chrome() }

/** 清單內容要留的底部空間：浮層 + 系統導覽列 + 一點呼吸空間 */
@Composable
fun readerBottomPadding(chrome: Chrome): Dp =
    chrome.bottomOverlay + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp

@Composable
fun readerPadding(top: Dp, chrome: Chrome) = PaddingValues(top = top + 4.dp, bottom = readerBottomPadding(chrome))

/** 頂列收起一半以上就把底部導覽也藏起來 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowTopBar(chrome: Chrome, behavior: TopAppBarScrollBehavior) {
    LaunchedEffect(behavior) {
        snapshotFlow { behavior.state.collapsedFraction > 0.5f }.collect { chrome.hidden = it }
    }
}
