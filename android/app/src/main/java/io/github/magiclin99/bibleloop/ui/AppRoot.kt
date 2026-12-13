package io.github.magiclin99.bibleloop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.magiclin99.bibleloop.AppState
import io.github.magiclin99.bibleloop.ui.bible.BibleScreen
import io.github.magiclin99.bibleloop.ui.bible.BookPickerScreen
import io.github.magiclin99.bibleloop.ui.bible.SearchScreen
import io.github.magiclin99.bibleloop.ui.daily.DailyScreen
import io.github.magiclin99.bibleloop.ui.daily.ScheduleScreen
import kotlinx.coroutines.flow.drop

private const val DAILY = "daily"
private const val BIBLE = "bible"
private const val SCHEDULE = "schedule"
private const val BOOKS = "books"
private const val SEARCH = "search"

private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(graph.startDestinationId) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/**
 * 兩大塊：「每日讀經」（一年一遍）與「聖經」（按書卷讀、搜尋），用底部導覽切換。
 * 經文畫滿全螢幕，播放列與導覽列浮在下面；往下讀時導覽列讓開。
 */
@Composable
fun AppRoot(app: AppState, requestNotifications: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val topLevel = route == null || route == DAILY || route == BIBLE
    val chrome = remember { Chrome() }
    val snackbar = remember { SnackbarHostState() }
    val session by app.audio.session.collectAsState()
    val chapter by app.prefs.chapter.collectAsState()
    val density = LocalDensity.current
    val navInset = WindowInsets.navigationBars.getBottom(density)
    val navColor = MaterialTheme.colorScheme.surfaceContainer

    LaunchedEffect(Unit) {
        app.messages.collect {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(it)
        }
    }
    // 第一次開始朗讀時要通知權限（通知列上的播放控制）
    LaunchedEffect(Unit) { app.audio.session.drop(1).collect { if (it != null) requestNotifications() } }
    LaunchedEffect(route) { chrome.hidden = false }

    LinkDialog(app)
    CompositionLocalProvider(LocalChrome provides chrome) {
        Box(Modifier.fillMaxSize()) {
            NavHost(nav, startDestination = DAILY, modifier = Modifier.fillMaxSize()) {
                composable(DAILY) {
                    DailyScreen(app, onOpenSchedule = { nav.navigate(SCHEDULE) }, onOpenInBible = { r ->
                        app.openInBible(r)
                        nav.tab(BIBLE)
                    })
                }
                composable(SCHEDULE) {
                    ScheduleScreen(app, onBack = { nav.popBackStack() }, onPick = { d, t ->
                        app.goDay(d); app.setTrack(t)
                        nav.popBackStack()
                    })
                }
                composable(BIBLE) {
                    val c = chapter
                    if (c == null) BookPickerScreen(app, null, onBack = null, onOpenSearch = { nav.navigate(SEARCH) }, onPick = app::goChapter)
                    else BibleScreen(app, c, onOpenBooks = { nav.navigate(BOOKS) }, onOpenSearch = { nav.navigate(SEARCH) })
                }
                composable(BOOKS) {
                    BookPickerScreen(app, chapter, onBack = { nav.popBackStack() }, onOpenSearch = { nav.navigate(SEARCH) }) {
                        app.goChapter(it)
                        nav.popBackStack()
                    }
                }
                composable(SEARCH) {
                    SearchScreen(app, onBack = { nav.popBackStack() }) { r ->
                        app.openInBible(r)
                        nav.popBackStack(BIBLE, inclusive = false)
                    }
                }
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { if (topLevel && !chrome.hidden) chrome.bottomOverlay = with(density) { (it.height - navInset).coerceAtLeast(0).toDp() } },
            ) {
                SnackbarHost(snackbar)
                if (session != null && topLevel) MiniPlayer(app) { key -> nav.tab(if (key.startsWith("d|")) DAILY else BIBLE) }
                AnimatedVisibility(topLevel && !chrome.hidden, enter = expandVertically(), exit = shrinkVertically()) {
                    // 系統手勢區不算在導覽列裡（見下面那塊底），收起時才只有導覽列本體在縮
                    NavigationBar(containerColor = navColor, windowInsets = WindowInsets(0)) {
                        NavigationBarItem(
                            selected = route == DAILY || route == null,
                            onClick = { nav.tab(DAILY) },
                            icon = { Icon(if (route == DAILY) Icons.Filled.CalendarMonth else Icons.Outlined.CalendarMonth, null) },
                            label = { Text("每日讀經") },
                        )
                        NavigationBarItem(
                            selected = route == BIBLE,
                            onClick = { nav.tab(BIBLE) },
                            icon = { Icon(if (route == BIBLE) Icons.AutoMirrored.Filled.MenuBook else Icons.AutoMirrored.Outlined.MenuBook, null) },
                            label = { Text("聖經") },
                        )
                    }
                }
                // 系統手勢區那一塊永遠佔著，不跟導覽列一起出現/消失：若導覽列一收就
                // 補上這塊，貼底的整欄會先被往上頂一下才開始縮。只讓它的底色淡出。
                val gestureBg by animateColorAsState(if (topLevel && !chrome.hidden) navColor else Color.Transparent, label = "navBg")
                Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(gestureBg))
            }
        }
    }
}

