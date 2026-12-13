package io.github.magiclin99.bibleloop.ui.bible

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.magiclin99.bibleloop.AppState
import io.github.magiclin99.bibleloop.data.Chapter
import io.github.magiclin99.bibleloop.data.ChapterKey
import io.github.magiclin99.bibleloop.data.Verse
import io.github.magiclin99.bibleloop.data.VerseRef
import io.github.magiclin99.bibleloop.ui.FollowTopBar
import io.github.magiclin99.bibleloop.ui.LocalChrome
import io.github.magiclin99.bibleloop.ui.daily.Loading
import io.github.magiclin99.bibleloop.ui.daily.SaveScroll
import io.github.magiclin99.bibleloop.ui.readerPadding
import io.github.magiclin99.bibleloop.ui.reader.Passage
import io.github.magiclin99.bibleloop.ui.reader.PassageList
import io.github.magiclin99.bibleloop.ui.reader.ReaderCallbacks
import io.github.magiclin99.bibleloop.ui.reader.ReaderUiState
import io.github.magiclin99.bibleloop.ui.reader.RefSheet
import io.github.magiclin99.bibleloop.ui.reader.ReaderSettingsSheet
import io.github.magiclin99.bibleloop.ui.reader.VerseActionsSheet
import io.github.magiclin99.bibleloop.ui.reader.flashKeys
import io.github.magiclin99.bibleloop.ui.reader.rememberSpeaking
import io.github.magiclin99.bibleloop.ui.reader.scrollToKey
import kotlinx.coroutines.launch

/**
 * 一般讀經：按書卷一章一章讀。左右滑換章（跨卷也接得上），點標題換書卷/章，右上搜尋。
 * 經文、綱目、註解與每日讀經是同一份資料、同一套顯示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BibleScreen(app: AppState, current: ChapterKey, onOpenBooks: () -> Unit, onOpenSearch: () -> Unit) {
    val chapters by app.chapters.collectAsState()
    if (chapters.isEmpty()) return Loading()
    val audioSession by app.audio.session.collectAsState()
    val pos by app.audio.pos.collectAsState()
    val target by app.bibleTarget.collectAsState()
    val index by app.index.collectAsState()
    val chrome = LocalChrome.current
    val scope = rememberCoroutineScope()

    val behavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    FollowTopBar(chrome, behavior)

    val curPage = chapters.indexOf(current).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = curPage) { chapters.size }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { app.goChapter(chapters[it]) } }
    LaunchedEffect(curPage) {
        if (pager.settledPage != curPage) {
            if (kotlin.math.abs(pager.settledPage - curPage) == 1) pager.animateScrollToPage(curPage) else pager.scrollToPage(curPage)
        }
        behavior.state.heightOffset = 0f
    }

    val uiStates = remember { mutableStateMapOf<ChapterKey, ReaderUiState>() }
    val loaded = remember { mutableStateMapOf<ChapterKey, Chapter>() }
    val curUi = uiStates[current]
    val curChapter = loaded[current]
    val sessionKey = curChapter?.let { app.chapterSession(it).key }
    val isPlayingThis = audioSession?.key == sessionKey && pos.playing
    var menu by remember { mutableStateOf(false) }
    var textSheet by remember { mutableStateOf(false) }
    var accountSheet by remember { mutableStateOf(false) }
    var refSheet by remember { mutableStateOf<Pair<VerseRef, String?>?>(null) }
    var actions by remember { mutableStateOf<Pair<Verse, Chapter>?>(null) }
    val bookName = index?.abbr?.get(current.abbr) ?: current.abbr

    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                scrollBehavior = behavior,
                title = {
                    Row(
                        Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onOpenBooks).padding(vertical = 4.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("$bookName ${current.ch}", style = MaterialTheme.typography.titleLarge)
                        Icon(Icons.Default.ArrowDropDown, "選擇書卷")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSearch) { Icon(Icons.Default.Search, "搜尋") }
                    IconButton(enabled = curChapter?.audio?.isNotEmpty() == true, onClick = {
                        val c = curChapter ?: return@IconButton
                        if (audioSession?.key == sessionKey) app.audio.toggle() else app.audio.load(app.chapterSession(c), autoplay = true)
                    }) { Icon(if (isPlayingThis) Icons.Default.Pause else Icons.Default.Headphones, if (isPlayingThis) "暫停朗讀" else "朗讀") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "更多") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
        },
    ) { inner ->
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { chapters[it].let { k -> "${k.abbr}${k.ch}" } }) { page ->
            val key = chapters[page]
            val chapter by produceState<Chapter?>(null, key) { value = app.repo.chapter(key) }
            val c = chapter
            if (c == null) { Loading(); return@HorizontalPager }
            val ui = remember(c) { ReaderUiState(Passage.build(c.verses)) }
            LaunchedEffect(ui) { uiStates[key] = ui; loaded[key] = c }
            val isCurrent = key == current
            val scrollKey = "${key.abbr}|${key.ch}"
            val listState = remember(c) {
                val sp = if (isCurrent && target == null) app.prefs.bibleScroll(scrollKey) else null
                LazyListState(sp?.index ?: 0, sp?.offset ?: 0)
            }
            if (isCurrent) SaveScroll(listState) { app.prefs.setBibleScroll(scrollKey, it) }
            // 從搜尋、註解引用跳來的：定位並閃一下
            LaunchedEffect(ui, target, isCurrent) {
                val t = target ?: return@LaunchedEffect
                if (!isCurrent || t.abbr != key.abbr || t.ch != key.ch) return@LaunchedEffect
                app.bibleTarget.value = null
                val k = ui.reveal(c.book, t.ch, t.v) ?: return@LaunchedEffect
                listState.scrollToKey(ui, k, headerCount = 1)
                ui.flashKeys(ui.chunkKeys(c.book, t.ch, t.v).toSet())
            }
            val speaking = rememberSpeaking(ui, listState, app.chapterSession(c).key, c.audio, pos, headerCount = 1)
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
                    onVerseLongPress = { v -> actions = v to c },
                ),
                header = {
                    item(key = "header") {
                        Text(
                            c.book, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                },
                footer = {
                    item(key = "footer") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val prev = chapters.getOrNull(page - 1)
                            val next = chapters.getOrNull(page + 1)
                            OutlinedButton(
                                enabled = prev != null, modifier = Modifier.weight(1f).height(48.dp),
                                onClick = { scope.launch { pager.animateScrollToPage(page - 1) } },
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(prev?.let { label(it) } ?: "")
                            }
                            OutlinedButton(
                                enabled = next != null, modifier = Modifier.weight(1f).height(48.dp),
                                onClick = { scope.launch { pager.animateScrollToPage(page + 1) } },
                            ) {
                                Text(next?.let { label(it) } ?: "")
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                            }
                        }
                    }
                },
            )
        }
    }

    if (textSheet) ReaderSettingsSheet(app.prefs) { textSheet = false }
    if (accountSheet) io.github.magiclin99.bibleloop.ui.AccountSheet(app) { accountSheet = false }
    refSheet?.let { (r, n) ->
        RefSheet(r, n, app.repo, onOpenInBible = { refSheet = null; app.openInBible(it) }) { refSheet = null }
    }
    actions?.let { (v, c) ->
        val clip = c.audio.firstOrNull()
        val hits = clip?.cues?.filter { it.v == v.v && it.kind == 0 }.orEmpty()
        VerseActionsSheet(v, canPlay = hits.isNotEmpty(), onPlay = {
            app.audio.load(app.chapterSession(c), autoplay = true, startClip = 0, startAt = hits.minOf { it.s })
            app.toast("▶ 從 ${v.ch}:${v.v} 開始朗讀")
        }) { actions = null }
    }
}

private fun label(k: ChapterKey) = "${k.abbr} ${k.ch}"

