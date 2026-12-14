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
import io.github.magiclin99.bibleloop.data.Prefs
import io.github.magiclin99.bibleloop.data.Repository
import io.github.magiclin99.bibleloop.ui.theme.LocalReaderStyle
import io.github.magiclin99.bibleloop.ui.theme.Palette
import io.github.magiclin99.bibleloop.ui.theme.Palettes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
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
                    val style = LocalReaderStyle.current
                    Text(
                        "${v.v} ${v.text}", fontSize = style.size, lineHeight = style.lineHeight.em, fontFamily = style.family,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    // 指定了第幾註就只看那一註；沒指定看全部
                    val notes = v.notes.filter { note == null || it.label == note }.ifEmpty { v.notes }
                    if (notes.isNotEmpty()) NotesBlock(notes, false, onLink = { l ->
                        stack.add(VerseRef(l.abbr, l.ch, l.v) to l.note)
                    })
                }
            }
        }
    }
}

/**
 * 閱讀設定：主題、字體大小、行距、字型。預覽即時套用。
 * 預設值的理由寫在 ui/theme/Theme.kt。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(prefs: Prefs, onDismiss: () -> Unit) {
    val theme by prefs.theme.collectAsState()
    val scale by prefs.textScale.collectAsState()
    val lineHeight by prefs.lineHeight.collectAsState()
    val serif by prefs.serif.collectAsState()
    val style = LocalReaderStyle.current
    val systemDark = isSystemInDarkTheme()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("閱讀設定", style = MaterialTheme.typography.titleLarge)

            // 預覽：就是經文實際的樣子
            Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Text(
                    "起初神創造諸天與地。而地變為荒廢空虛，淵面黑暗。神的靈覆罩在水面上。",
                    fontSize = style.size, lineHeight = style.lineHeight.em, fontFamily = style.family,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }

            Label("主題")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ThemeSwatch("跟隨系統", Palettes.resolve("system", systemDark), theme == "system", Modifier.weight(1f)) { prefs.setTheme("system") }
                Palettes.all.forEach { p ->
                    ThemeSwatch(p.label, p, theme == p.key, Modifier.weight(1f)) { prefs.setTheme(p.key) }
                }
            }

            Label("字體大小　${"%.0f".format(18 * scale)}")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("A", fontSize = 14.sp)
                Slider(
                    value = scale, onValueChange = { prefs.setTextScale(it) },
                    valueRange = 14f / 18..30f / 18, steps = 15, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Text("A", fontSize = 24.sp)
            }
            TextButton(onClick = { prefs.setTextScale(1f) }, enabled = scale != 1f) { Text("恢復建議大小（18）") }

            Label("行距")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val opts = listOf(1.6f to "緊湊", 1.8f to "標準", 2.0f to "寬鬆")
                opts.forEachIndexed { i, (v, name) ->
                    SegmentedButton(
                        selected = kotlin.math.abs(lineHeight - v) < 0.01f, onClick = { prefs.setLineHeight(v) },
                        shape = SegmentedButtonDefaults.itemShape(i, opts.size),
                    ) { Text(name) }
                }
            }

            Label("字型")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !serif, onClick = { prefs.setSerif(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text("黑體")
                }
                SegmentedButton(selected = serif, onClick = { prefs.setSerif(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text("明體", fontFamily = FontFamily.Serif)
                }
            }
            Text(
                "手機螢幕上黑體較清楚；字放大時明體更有書本感。明體用系統內建字型，舊手機可能沒有，會顯示成黑體。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Label(t: String) {
    Text(t, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
}

/** 主題色票：用該主題的底色與字色畫一個「文」，選中的加外框 */
@Composable
private fun ThemeSwatch(label: String, p: Palette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(p.bg)
                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("文", color = p.ink, fontSize = 18.sp) }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
