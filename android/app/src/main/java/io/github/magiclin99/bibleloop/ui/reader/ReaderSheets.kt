package io.github.magiclin99.bibleloop.ui.reader

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.magiclin99.bibleloop.data.Repository
import io.github.magiclin99.bibleloop.data.Verse
import io.github.magiclin99.bibleloop.data.VerseRef
import kotlinx.coroutines.launch

private val MARKERS = Regex("[⁰¹²³⁴⁵⁶⁷⁸⁹]")
fun plainText(v: Verse) = v.text.replace(MARKERS, "")
fun refLabel(v: Verse) = "${v.book} ${v.ch}:${v.v}"

/** 長按經節：從這節朗讀、複製、分享。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerseActionsSheet(verse: Verse, canPlay: Boolean, onPlay: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val shareText = "${plainText(verse)}（${refLabel(verse)}）"
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(refLabel(verse), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp))
            Text(
                plainText(verse), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            if (canPlay) ListItem(
                headlineContent = { Text("從這節開始朗讀") },
                leadingContent = { Icon(Icons.Default.PlayArrow, null) },
                colors = colors,
                modifier = Modifier.clickableRow { onPlay(); onDismiss() },
            )
            ListItem(
                headlineContent = { Text("複製經文") },
                leadingContent = { Icon(Icons.Default.ContentCopy, null) },
                colors = colors,
                modifier = Modifier.clickableRow {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(refLabel(verse), shareText))) }
                    onDismiss()
                },
            )
            ListItem(
                headlineContent = { Text("分享") },
                leadingContent = { Icon(Icons.Default.Share, null) },
                colors = colors,
                modifier = Modifier.clickableRow {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
                    context.startActivity(Intent.createChooser(send, "分享經文"))
                    onDismiss()
                },
            )
        }
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit) = this.clickable(onClick = onClick)

/**
 * 註解裡的經節引用：在底部面板直接看那一節與它的註解，不離開目前的閱讀位置
 * （網頁版是開新分頁查考，地雷 4 的同一個用意）。面板裡的引用可以再點，
 * 返回鍵一層層退回。「在聖經中開啟」才真的跳過去。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefSheet(
    first: VerseRef,
    firstNote: String?,
    repo: Repository,
    textScale: Float,
    onOpenInBible: (VerseRef) -> Unit,
    onDismiss: () -> Unit,
) {
    val stack = remember { mutableStateListOf(first to firstNote) }
    val (ref, note) = stack.last()
    val verse by produceState<Verse?>(null, ref) { value = repo.verse(ref.abbr, ref.ch, ref.v) }
    val name by produceState<String?>(null, ref) { value = repo.index().abbr[ref.abbr] }
    BackHandler(stack.size > 1) { stack.removeAt(stack.lastIndex) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (stack.size > 1) IconButton(onClick = { stack.removeAt(stack.lastIndex) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "上一處")
                } else Spacer(Modifier.padding(start = 16.dp))
                Text(
                    "${name ?: ref.abbr} ${ref.ch}:${ref.v}", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { onOpenInBible(ref) }, modifier = Modifier.padding(end = 8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null)
                    Spacer(Modifier.padding(start = 6.dp))
                    Text("在聖經中開啟")
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                val v = verse
                if (v == null) {
                    Text("載入中…", modifier = Modifier.padding(24.dp))
                } else {
                    Text(
                        "${v.v} ${v.text}", fontSize = 18.sp * textScale, lineHeight = 1.75.em,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    // 指定了第幾註就只看那一註；沒指定看全部
                    val notes = v.notes.filter { note == null || it.label == note }.ifEmpty { v.notes }
                    if (notes.isNotEmpty()) NotesBlock(notes, textScale, false, onLink = { l ->
                        stack.add(VerseRef(l.abbr, l.ch, l.v) to l.note)
                    })
                }
            }
        }
    }
}

/** 字體大小 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextSizeSheet(scale: Float, onChange: (Float) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.TextFields, null)
                Text("字體大小", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
            }
            Text(
                "起初神創造諸天與地。", fontSize = 18.sp * scale, lineHeight = 1.75.em, fontWeight = FontWeight.Normal,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Slider(value = scale, onValueChange = onChange, valueRange = 0.8f..1.6f, steps = 7)
            Spacer(Modifier.height(8.dp))
        }
    }
}

