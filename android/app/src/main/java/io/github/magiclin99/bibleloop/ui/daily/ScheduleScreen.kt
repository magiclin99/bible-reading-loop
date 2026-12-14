package io.github.magiclin99.bibleloop.ui.daily

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.magiclin99.bibleloop.AppState
import io.github.magiclin99.bibleloop.data.Track
import io.github.magiclin99.bibleloop.ui.theme.LocalReaderColors

/** 日程表：364 天的清單，新舊約分頁。點一天去讀；右邊的圈直接切換已讀。沒有「設為第一天」。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(app: AppState, onBack: () -> Unit, onPick: (Int, Track) -> Unit) {
    val idx = app.index.collectAsState().value ?: return Loading()
    val day by app.prefs.day.collectAsState()
    val read by app.prefs.read.collectAsState()
    var track by remember { mutableStateOf(app.prefs.track.value) }
    val rc = LocalReaderColors.current
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { list.scrollToItem((day - 3).coerceAtLeast(0)) }
    val behavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        topBar = {
            // 整塊要有底色：清單捲上來時會畫進 contentPadding 區，透明的進度列會被蓋到
            Surface(color = MaterialTheme.colorScheme.surface) { Column {
                TopAppBar(
                    title = { Text("日程表") },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                    scrollBehavior = behavior,
                    colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                )
                PrimaryTabRow(selectedTabIndex = track.ordinal) {
                    Track.entries.forEach { t ->
                        Tab(selected = t == track, onClick = { track = t }, text = { Text(t.label) })
                    }
                }
                val done = trackRead(read, track)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    LinearProgressIndicator(
                        progress = { done / idx.total.toFloat() }, modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = rc.track(track), trackColor = MaterialTheme.colorScheme.outlineVariant,
                        gapSize = 0.dp, drawStopIndicator = {},
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${track.label} 已讀 $done / ${idx.total}（${done * 100 / idx.total}%）",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            } }
        },
    ) { inner ->
        LazyColumn(state = list, contentPadding = inner, modifier = Modifier.fillMaxSize()) {
            items(idx.days, key = { it.day }) { d ->
                val t = d[track] ?: return@items
                val isRead = "${d.day}-${track.key}" in read
                val cur = d.day == day
                ListItem(
                    overlineContent = {
                        Row {
                            Text("第 ${d.day} 天", fontWeight = if (cur) FontWeight.Bold else null)
                            if (cur) Text("　閱讀中", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    },
                    headlineContent = { Text(t.ref) },
                    trailingContent = {
                        IconButton(onClick = { app.prefs.setRead(d.day, track, !isRead) }) {
                            if (isRead) Icon(Icons.Default.CheckCircle, "已讀", tint = rc.read)
                            else Icon(Icons.Outlined.Circle, "未讀", tint = MaterialTheme.colorScheme.outline)
                        }
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = if (cur) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.clickable { onPick(d.day, track) },
                )
            }
        }
    }
}
