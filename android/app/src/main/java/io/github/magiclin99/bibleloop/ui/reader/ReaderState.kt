package io.github.magiclin99.bibleloop.ui.reader

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.magiclin99.bibleloop.audio.AudioController
import io.github.magiclin99.bibleloop.audio.PlayPos
import io.github.magiclin99.bibleloop.data.AudioClip
import kotlinx.coroutines.delay
import kotlin.math.max

/**
 * 一段經文的畫面狀態：哪些綱目收合、哪些註解展開、哪裡在閃。
 * 收合只放記憶體（地雷 9）：每次打開都是「綱目＋經文」全展開。
 */
@Stable
class ReaderUiState(val passage: Passage) {
    var folded by mutableStateOf(emptySet<Int>())
    var openNotes by mutableStateOf(emptySet<String>())
    var flash by mutableStateOf(emptySet<String>())

    val items by derivedStateOf { visibleItems(passage, folded, openNotes) }
    val hasOutline get() = passage.owns.isNotEmpty()
    val allShut by derivedStateOf { passage.allFolded(passage.owns, folded) }

    fun toggleFold(i: Int) {
        val secs = passage.under(i)
        folded = if (passage.allFolded(secs, folded)) folded - secs.toSet() else folded + secs
    }

    fun toggleFoldAll() {
        folded = if (allShut) emptySet() else passage.owns
    }

    fun toggleNotes(vkey: String) {
        openNotes = if (vkey in openNotes) openNotes - vkey else openNotes + vkey
    }

    /** 某節所在的綱目若收著就打開，回傳它第一塊的 key */
    fun reveal(book: String, ch: Int, v: Int): String? {
        val chunks = passage.rows.filterIsInstance<Row.Chunk>().filter { it.verse.book == book && it.verse.ch == ch && it.verse.v == v }
        if (chunks.isEmpty()) return null
        folded = folded - chunks.map { it.sec }.toSet()
        return chunks.first().key
    }

    fun chunkKeys(book: String, ch: Int, v: Int) =
        passage.rows.filterIsInstance<Row.Chunk>().filter { it.verse.book == book && it.verse.ch == ch && it.verse.v == v }.map { it.key }
}

/** 捲到某個 key 並放在畫面上方三分之一處。headerCount = 經文前面另外塞的項目數。 */
suspend fun LazyListState.scrollToKey(ui: ReaderUiState, key: String, headerCount: Int, animate: Boolean = false) {
    val i = ui.items.indexOfFirst { it.key == key }
    if (i < 0) return
    val off = -(layoutInfo.viewportSize.height / 3)
    if (animate) animateScrollToItem(i + headerCount, off) else scrollToItem(i + headerCount, off)
}

/**
 * 朗讀到哪就亮哪，並在捲出畫面時捲回來；使用者自己拖過頁面就 6 秒內不搶（同網頁版）。
 * 回傳要亮的列 key。
 */
@Composable
fun rememberSpeaking(
    ui: ReaderUiState,
    listState: LazyListState,
    sessionKey: String,
    clips: List<AudioClip>,
    pos: PlayPos,
    headerCount: Int,
): Set<String> {
    var speaking by remember(ui) { mutableStateOf(emptySet<String>()) }
    var manualAt by remember { mutableLongStateOf(0L) }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) manualAt = System.currentTimeMillis() }
    }

    val mine = pos.key == sessionKey
    LaunchedEffect(mine, pos.clip, pos.time) {
        if (!mine) { speaking = emptySet(); return@LaunchedEffect }
        val clip = clips.getOrNull(pos.clip) ?: return@LaunchedEffect
        val t = max(0.0, pos.time - AudioController.LEAD)
        val hit = clip.cues.filter { it.s <= t && t < it.e }
        if (hit.isEmpty()) return@LaunchedEffect          // 句與句之間的空檔：留著上一個高亮
        val keys = hit.flatMap { ui.passage.cueKeys(clip, it) }.toSet()
        if (keys == speaking) return@LaunchedEffect
        speaking = keys
        if (!pos.playing || System.currentTimeMillis() - manualAt < 6000) return@LaunchedEffect
        val idx = ui.items.indexOfFirst { it.key in keys }
        if (idx < 0) return@LaunchedEffect
        val target = idx + headerCount
        val vis = listState.layoutInfo.visibleItemsInfo
        val inView = vis.any { it.index == target && it.offset >= listState.layoutInfo.viewportStartOffset + 80 &&
            it.offset + it.size <= listState.layoutInfo.viewportEndOffset - 240 }
        if (!inView) listState.animateScrollToItem(target, -(listState.layoutInfo.viewportSize.height / 3))
    }
    return speaking
}

/** 跳到某節後「就是這裡」閃一下 */
suspend fun ReaderUiState.flashKeys(keys: Set<String>) {
    flash = keys
    delay(1800)
    flash = emptySet()
}

