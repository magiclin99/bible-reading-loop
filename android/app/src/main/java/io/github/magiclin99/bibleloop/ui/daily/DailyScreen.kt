package io.github.magiclin99.bibleloop.ui.daily

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.magiclin99.bibleloop.AppState
import io.github.magiclin99.bibleloop.data.Index
import io.github.magiclin99.bibleloop.data.ScrollPos
import io.github.magiclin99.bibleloop.data.Segment
import io.github.magiclin99.bibleloop.data.Track
import io.github.magiclin99.bibleloop.data.Verse
import io.github.magiclin99.bibleloop.data.VerseRef
import io.github.magiclin99.bibleloop.ui.FollowTopBar
import io.github.magiclin99.bibleloop.ui.LocalChrome
import io.github.magiclin99.bibleloop.ui.readerPadding
import io.github.magiclin99.bibleloop.ui.reader.Passage
import io.github.magiclin99.bibleloop.ui.reader.PassageList
import io.github.magiclin99.bibleloop.ui.reader.ReaderCallbacks
import io.github.magiclin99.bibleloop.ui.reader.ReaderUiState
import io.github.magiclin99.bibleloop.ui.reader.RefSheet
import io.github.magiclin99.bibleloop.ui.reader.ReaderSettingsSheet
import io.github.magiclin99.bibleloop.ui.reader.VerseActionsSheet
import io.github.magiclin99.bibleloop.ui.reader.rememberSpeaking
import io.github.magiclin99.bibleloop.ui.theme.LocalReaderColors
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/** 本卷進度：目前這天在這卷書裡是第幾天、這卷已讀幾天。比 364 天的總數更近的里程碑。 */
data class BookProgress(val book: String, val pos: Int, val total: Int, val readN: Int)

fun bookProgress(index: Index, day: Int, track: Track, read: Set<String>): BookProgress {
    val book = index.days[day - 1][track]!!.book
    val days = index.days.filter { it[track]?.book == book }.map { it.day }
    return BookProgress(book, days.indexOf(day) + 1, days.size, days.count { "$it-${track.key}" in read })
}

fun trackRead(read: Set<String>, track: Track) = read.count { it.endsWith("-${track.key}") }

/**
 * 每日讀經。左右滑換天（取代網頁版的底部按鈕，把高度還給經文），
 * 頂列：天數＋範圍、新舊約切換、朗讀、更多。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyScreen(app: AppState, onOpenSchedule: () -> Unit, onOpenInBible: (VerseRef) -> Unit) {
    val index by app.index.collectAsState()
    val idx = index ?: return Loading()
    val day by app.prefs.day.collectAsState()
    val track by app.prefs.track.collectAsState()
    val read by app.prefs.read.collectAsState()
    val audioSession by app.audio.session.collectAsState()
    val pos by app.audio.pos.collectAsState()
    val chrome = LocalChrome.current
    val scope = rememberCoroutineScope()

    val behavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    FollowTopBar(chrome, behavior)

    val pager = rememberPagerState(initialPage = day - 1) { idx.total }
    // 滑到別天 → 記成目前的天；別處（自動下一天、日程表）換了天 → 翻過去
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { app.goDay(it + 1) }
    }
    LaunchedEffect(day) {
        if (pager.settledPage != day - 1) {
            if (kotlin.math.abs(pager.settledPage - (day - 1)) == 1) pager.animateScrollToPage(day - 1)
            else pager.scrollToPage(day - 1)
        }
        behavior.state.heightOffset = 0f      // 換天時把頂列叫回來
    }

    val uiStates = remember { mutableStateMapOf<String, ReaderUiState>() }
    val segments = remember { mutableStateMapOf<String, Segment>() }
    val curKey = "$day|${track.key}"
    val curUi = uiStates[curKey]
    val curSeg = segments[curKey]
    val sessionKey = curSeg?.let { app.dailySession(it).key }
    val isPlayingThis = audioSession?.key == sessionKey && pos.playing

    var menu by remember { mutableStateOf(false) }
    var textSheet by remember { mutableStateOf(false) }
    var accountSheet by remember { mutableStateOf(false) }
    var refSheet by remember { mutableStateOf<Pair<VerseRef, String?>?>(null) }
    var actions by remember { mutableStateOf<Pair<Verse, Segment>?>(null) }
    val done = "$day-${track.key}" in read
    val rc = LocalReaderColors.current

    fun toggleRead() {
        val now = !done
        app.prefs.setRead(day, track, now)
        if (!now) app.toast("已取消：${track.label}")
        else {
            val bp = bookProgress(idx, day, track, app.prefs.read.value)
            app.toast(if (bp.readN == bp.total) "🎉 ${bp.book} 讀完了！" else "✓ 標記${track.label}讀完")
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        topBar = {
            Column {
                TopAppBar(
                    scrollBehavior = behavior,
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("第 $day 天", style = MaterialTheme.typography.titleLarge)
                                if (done) Icon(
                                    Icons.Default.CheckCircle, "已讀", tint = rc.read,
                                    modifier = Modifier.padding(start = 6.dp).size(18.dp),
                                )
                            }
                            Text(
                                idx.days[day - 1][track]?.ref ?: "", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                    },
                    actions = {
                        // 顯示「按下去會切到哪一約」：配上 ⇄ 圖示，顯示目前這一約會被讀成反向
                        TextButton(
                            onClick = { app.setTrack(track.other) },
                            modifier = Modifier.semantics { contentDescription = "切換到${track.other.label}" },
                        ) {
                            Icon(Icons.Default.SwapHoriz, null, tint = rc.track(track.other), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(track.other.label, color = rc.track(track.other), fontWeight = FontWeight.Bold)
                        }
                        IconButton(enabled = curSeg?.audio?.isNotEmpty() == true, onClick = {
                            val seg = curSeg ?: return@IconButton
                            if (audioSession?.key == sessionKey) app.audio.toggle()
                            else app.audio.load(app.dailySession(seg), autoplay = true)
                        }) {
                            Icon(if (isPlayingThis) Icons.Default.Pause else Icons.Default.Headphones, if (isPlayingThis) "暫停朗讀" else "朗讀")
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "更多") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("日程表") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ListAlt, null) },
                                    onClick = { menu = false; onOpenSchedule() },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (done) "取消已讀" else "標記${track.label}讀完") },
                                    leadingIcon = { Icon(if (done) Icons.Outlined.CheckCircle else Icons.Default.CheckCircle, null) },
                                    onClick = { menu = false; toggleRead() },
                                )
                                if (curUi?.hasOutline == true) DropdownMenuItem(
                                    text = { Text(if (curUi.allShut) "展開全部經文" else "收合經文，只看綱目") },
                                    leadingIcon = { Icon(if (curUi.allShut) Icons.Default.UnfoldMore else Icons.Default.UnfoldLess, null) },
                                    onClick = { menu = false; curUi.toggleFoldAll() },
                                )
                                DropdownMenuItem(
                                    text = { Text("閱讀設定") },
                                    leadingIcon = { Icon(Icons.Default.TextFields, null) },
                                    onClick = { menu = false; textSheet = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("帳號與同步") },
                                    leadingIcon = { Icon(Icons.Default.AccountCircle, null) },
                                    onClick = { menu = false; accountSheet = true },
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                )
                // 這條軌道的累積進度（細線，不佔空間）
                val total = idx.total
                LinearProgressIndicator(
                    progress = { trackRead(read, track) / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = rc.track(track),
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    gapSize = 0.dp, drawStopIndicator = {},
                )
            }
        },
    ) { inner ->
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { it }) { page ->
            val d = page + 1
            val seg by produceState<Segment?>(null, d, track) { value = app.repo.day(d)[track] }
            val s = seg
            if (s == null) { Loading(); return@HorizontalPager }
            val key = "$d|${track.key}"
            val ui = remember(s) { ReaderUiState(Passage.build(s.verses)) }
            LaunchedEffect(ui) { uiStates[key] = ui; segments[key] = s }
            val isCurrent = d == day
            val listState = remember(s) {
                val sp = if (isCurrent) app.prefs.scroll(key) else null
                LazyListState(sp?.index ?: 0, sp?.offset ?: 0)
            }
            if (isCurrent) SaveScroll(listState) { app.prefs.setScroll(key, it) }
            val speaking = rememberSpeaking(ui, listState, app.dailySession(s).key, s.audio, pos, headerCount = 1)
            PassageList(
                passage = ui.passage,
                items = ui.items,
                state = listState,
                folded = ui.folded,
                speaking = speaking,
                flash = ui.flash,
                contentPadding = readerPadding(inner.calculateTopPadding(), chrome),
                callbacks = ReaderCallbacks(
                    onToggleFold = ui::toggleFold,
                    onToggleNotes = ui::toggleNotes,
                    onLink = { l -> refSheet = VerseRef(l.abbr, l.ch, l.v) to l.note },
                    onVerseLongPress = { v -> actions = v to s },
                ),
                header = {
                    item(key = "header") { DayHeader(bookProgress(idx, d, track, read), trackRead(read, track), idx.total, track) }
                },
                footer = {
                    item(key = "footer") {
                        val isDone = "$d-${track.key}" in read
                        DayFooter(isDone, track, onToggleRead = ::toggleRead, onNext = {
                            scope.launch { pager.animateScrollToPage((page + 1) % idx.total) }
                        })
                    }
                },
            )
        }
    }

    if (textSheet) ReaderSettingsSheet(app.prefs) { textSheet = false }
    if (accountSheet) io.github.magiclin99.bibleloop.ui.AccountSheet(app) { accountSheet = false }
    refSheet?.let { (r, n) ->
        RefSheet(r, n, app.repo, onOpenInBible = { refSheet = null; onOpenInBible(it) }) { refSheet = null }
    }
    actions?.let { (v, seg) ->
        val clipIdx = seg.audio.indexOfFirst { c -> c.book == v.book && c.ch == v.ch && c.cues.any { it.v == v.v && it.kind == 0 } }
        VerseActionsSheet(v, canPlay = clipIdx >= 0, onPlay = {
            val c = seg.audio[clipIdx]
            val at = c.cues.filter { it.v == v.v && it.kind == 0 }.minOf { it.s }
            app.audio.load(app.dailySession(seg), autoplay = true, startClip = clipIdx, startAt = at)
            app.toast("▶ 從 ${v.ch}:${v.v} 開始朗讀")
        }) { actions = null }
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@OptIn(FlowPreview::class)
@Composable
fun SaveScroll(state: LazyListState, save: (ScrollPos) -> Unit) {
    LaunchedEffect(state) {
        snapshotFlow { ScrollPos(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }
            .debounce(300)
            .collect(save)
    }
}

@Composable
private fun DayHeader(bp: BookProgress, done: Int, total: Int, track: Track) {
    val rc = LocalReaderColors.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(bp.book, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { if (bp.total == 0) 0f else bp.readN / bp.total.toFloat() },
            modifier = Modifier.width(160.dp).height(4.dp).clip(MaterialTheme.shapes.small),
            color = rc.track(track), trackColor = MaterialTheme.colorScheme.outlineVariant,
            gapSize = 0.dp, drawStopIndicator = {},
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "本卷 第 ${bp.pos} / ${bp.total} 天　·　${track.label}累積 $done / $total",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DayFooter(done: Boolean, track: Track, onToggleRead: () -> Unit, onNext: () -> Unit) {
    val rc = LocalReaderColors.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (done) FilledTonalButton(onClick = onToggleRead, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Default.CheckCircle, null, tint = rc.read)
            Spacer(Modifier.width(8.dp))
            Text("${track.label}已讀完")
        } else Button(
            onClick = onToggleRead, modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = rc.track(track)),
        ) {
            Icon(Icons.Outlined.CheckCircle, null)
            Spacer(Modifier.width(8.dp))
            Text("標記${track.label}讀完")
        }
        OutlinedButton(onClick = onNext, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("下一天")
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, modifier = Modifier.size(18.dp))
        }
    }
}
