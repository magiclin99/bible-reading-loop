package io.github.magiclin99.bibleloop.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.magiclin99.bibleloop.data.Note
import io.github.magiclin99.bibleloop.data.RefLink
import io.github.magiclin99.bibleloop.data.Verse
import io.github.magiclin99.bibleloop.ui.theme.LocalReaderColors
import io.github.magiclin99.bibleloop.ui.theme.LocalReaderStyle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily

/** 畫面上的一個 LazyColumn 項目：一列經文/綱目，或展開的註解框。 */
@Immutable
sealed interface Item {
    val key: String

    data class Of(val row: Row) : Item { override val key get() = row.key }
    data class Notes(val verse: Verse, val vkey: String) : Item { override val key get() = "n|$vkey" }
}

/** 收合與展開後，實際要畫出來的項目。 */
fun visibleItems(p: Passage, folded: Set<Int>, openNotes: Set<String>): List<Item> {
    val out = ArrayList<Item>(p.rows.size)
    for (r in p.rows) {
        if (r is Row.Chunk && r.sec in folded) continue
        out += Item.Of(r)
        if (r is Row.Chunk && r.last && r.verse.notes.isNotEmpty() && r.vkey in openNotes) out += Item.Notes(r.verse, r.vkey)
    }
    return out
}

class ReaderCallbacks(
    val onToggleFold: (headingIndex: Int) -> Unit,
    val onToggleNotes: (vkey: String) -> Unit,
    val onLink: (RefLink) -> Unit,
    val onVerseLongPress: (Verse) -> Unit,
)

/**
 * 經文閱讀的主體，每日讀經與聖經分頁共用。
 * header / footer 是額外的 LazyColumn 項目（例如本卷進度、「標記讀完」）。
 */
@Composable
fun PassageList(
    passage: Passage,
    items: List<Item>,
    state: LazyListState,
    folded: Set<Int>,
    speaking: Set<String>,
    flash: Set<String>,
    contentPadding: PaddingValues,
    callbacks: ReaderCallbacks,
    modifier: Modifier = Modifier,
    header: (LazyListScope.() -> Unit)? = null,
    footer: (LazyListScope.() -> Unit)? = null,
) {
    val style = LocalReaderStyle.current
    // 一行不超過約 36 個字（中文最舒適的行長約 30–40 字）：平板、橫向時左右留白置中，
    // 不讓一行拉到上百字。手機直向本來就窄，不受影響。
    BoxWithConstraints(modifier) {
    val maxLine = with(LocalDensity.current) { (style.size.toPx() * 36).toDp() } + 40.dp
    val side = ((maxWidth - maxLine) / 2).coerceAtLeast(0.dp)
    val pad = PaddingValues(
        start = side, end = side,
        top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding(),
    )
    LazyColumn(state = state, contentPadding = pad, modifier = Modifier.fillMaxSize()) {
        header?.invoke(this)
        items.forEach { it ->
            item(key = it.key, contentType = it::class) {
                when (it) {
                    is Item.Notes -> NotesBlock(it.verse.notes, it.key in flash, callbacks.onLink)
                    is Item.Of -> when (val r = it.row) {
                        is Row.BookMark -> Text(
                            r.book, Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 4.dp),
                            textAlign = TextAlign.Center, fontWeight = FontWeight.ExtraBold, fontSize = style.size,
                        )
                        is Row.ChapterMark -> Text(
                            r.label,
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 4.dp)
                                .highlight(r.key in speaking, false),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        is Row.Heading -> {
                            val secs = remember(passage, r.sec) { passage.under(r.sec) }
                            HeadingRow(r, secs.isEmpty(), passage.allFolded(secs, folded), r.key in speaking) {
                                callbacks.onToggleFold(r.sec)
                            }
                        }
                        is Row.Chunk -> VerseRow(r, r.key in speaking, r.key in flash, callbacks)
                    }
                }
            }
        }
        footer?.invoke(this)
    }
    }
}

@Composable
private fun Modifier.highlight(speaking: Boolean, flash: Boolean): Modifier {
    val rc = LocalReaderColors.current
    val bg by animateColorAsState(
        when {
            flash -> rc.flash
            speaking -> rc.speaking
            else -> Color.Transparent
        }, label = "hl",
    )
    return this.clip(RoundedCornerShape(6.dp)).background(bg)
}

private val SUPERSCRIPTS = "⁰¹²³⁴⁵⁶⁷⁸⁹"

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VerseRow(r: Row.Chunk, speaking: Boolean, flash: Boolean, cb: ReaderCallbacks) {
    val rc = LocalReaderColors.current
    val cs = MaterialTheme.colorScheme
    val style = LocalReaderStyle.current
    val hasNote = r.verse.notes.isNotEmpty()
    val text = remember(r, rc, cs) {
        buildAnnotatedString {
            // 經節號 0.7em（18sp 時約 12.6sp），不小於小字的可讀下限；有註解的用主色提示可點
            withStyle(SpanStyle(fontSize = 0.7.em, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Default,
                color = if (hasNote) cs.primary else cs.onSurfaceVariant, baselineShift = BaselineShift(0.2f))) {
                append(r.verse.v.toString())
                if (r.part > 0) append("下")
            }
            append(" ")
            // 經文裡的 ¹²³ 是註解標號：淡一點，不搶經文
            for (ch in r.text) {
                if (ch in SUPERSCRIPTS) withStyle(SpanStyle(color = rc.marker)) { append(ch) } else append(ch)
            }
        }
    }
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .highlight(speaking, flash)
            .combinedClickable(
                onClick = { if (hasNote) cb.onToggleNotes(r.vkey) },
                onLongClick = { cb.onVerseLongPress(r.verse) },
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        fontSize = style.size,
        lineHeight = style.lineHeight.em,
        fontFamily = style.family,
        // 中文長文不靠粗細表現，正常字重；顏色用主題的字色（非純黑）
        color = cs.onSurface,
    )
}

@Composable
private fun HeadingRow(h: Row.Heading, empty: Boolean, shut: Boolean, speaking: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val base = LocalReaderStyle.current.size
    val indent = (2 + 12 * (h.lv - 1).coerceIn(0, 5)).dp
    val (size, weight) = when (h.lv) {
        // 綱目跟著經文大小走，但小一點：它是路標，不搶經文
        1 -> base * 0.9f to FontWeight.ExtraBold
        2 -> base * 0.85f to FontWeight.Bold
        3 -> base * 0.82f to FontWeight.SemiBold
        else -> base * 0.8f to FontWeight.Medium
    }
    val angle by animateFloatAsState(if (shut) 0f else 90f, label = "fold")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = if (h.lv == 1) 12.dp else 2.dp)
            .highlight(speaking, false)
            .then(if (empty) Modifier else Modifier.clickable(onClick = onClick))
            .padding(start = indent, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (!empty) Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = if (shut) "展開" else "收合",
                modifier = Modifier.size(18.dp).rotate(angle), tint = cs.primary,
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            buildAnnotatedString {
                append(h.title)
                if (h.range.isNotEmpty()) withStyle(SpanStyle(fontSize = 0.8.em, fontWeight = FontWeight.Normal, color = cs.onSurfaceVariant)) {
                    append("　"); append(h.range)
                }
            },
            fontSize = size,
            fontWeight = weight,
            color = if (h.lv == 1) cs.primary else cs.onSurface.copy(alpha = if (h.carry) 0.7f else 0.9f),
            lineHeight = 1.45.em,
        )
    }
}

@Composable
fun NotesBlock(notes: List<Note>, flash: Boolean, onLink: (RefLink) -> Unit, highlightLabel: String? = null) {
    val rc = LocalReaderColors.current
    val style = LocalReaderStyle.current
    Surface(
        color = rc.noteBg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            notes.forEach { n ->
                Column(Modifier.highlight(false, flash && n.label == highlightLabel)) {
                    Text(
                        "註${n.label}", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                    )
                    noteParagraphs(n, rc.link, onLink).forEach { p ->
                        Text(
                            p, fontSize = style.noteSize, lineHeight = style.lineHeight.em, fontFamily = style.family,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** links 的位移相對於 body 全文，body 以 \n\n 分段，逐段推進位移換算成段內位置（同網頁版 noteBodyHTML）。 */
fun noteParagraphs(n: Note, linkColor: Color, onLink: (RefLink) -> Unit): List<AnnotatedString> {
    val out = ArrayList<AnnotatedString>()
    var off = 0
    for (p in n.body.split("\n\n")) {
        val end = off + p.length
        val here = n.links.filter { it.start >= off && it.end <= end }
        out += buildAnnotatedString {
            var cur = 0
            for (l in here) {
                val a = l.start - off
                val b = l.end - off
                if (a < cur) continue
                append(p.substring(cur, a))
                withLink(LinkAnnotation.Clickable(
                    tag = "${l.abbr}${l.ch}:${l.v}",
                    styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                ) { onLink(l) }) { append(p.substring(a, b)) }
                cur = b
            }
            append(p.substring(cur))
        }
        off = end + 2
    }
    return out
}
