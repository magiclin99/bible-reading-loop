package io.github.magiclin99.bibleloop.ui.reader

import io.github.magiclin99.bibleloop.data.AudioClip
import io.github.magiclin99.bibleloop.data.Books
import io.github.magiclin99.bibleloop.data.Cue
import io.github.magiclin99.bibleloop.data.Verse

/**
 * 把一串經節攤平成畫面上的一列一列，與網頁版 buildDayHTML 同一套規則：
 * [綱目][經文…][綱目][經文…]，每塊經文記著它屬於哪一條綱目（sec），收合就是藏掉那些經文。
 * 章標、卷標不屬於任何綱目，全部收合後仍留著當路標。純函式，可在 JVM 上測。
 */
sealed interface Row {
    val key: String

    data class BookMark(val book: String) : Row {
        override val key get() = "b|$book"
    }

    data class ChapterMark(val book: String, val abbr: String, val ch: Int) : Row {
        override val key get() = "c|$book|$ch"
        val label get() = "第 $ch ${Books.unit(abbr)}"
    }

    data class Heading(
        val sec: Int,
        val lv: Int,
        val title: String,
        val range: String,
        val carry: Boolean,
        /** 朗讀對位用：這條綱目屬於哪一節的第幾條（承接的綱目沒有） */
        val anchor: String?,
    ) : Row {
        override val key get() = "o|$sec"
    }

    /** 一節經文的一塊。一節可能被綱目從中間切開成兩塊（地雷 10），part 從 0 起。 */
    data class Chunk(
        val verse: Verse,
        val part: Int,
        val text: String,
        val sec: Int,
        val last: Boolean,
    ) : Row {
        override val key get() = chunkKey(verse.book, verse.ch, verse.v, part)
        val vkey get() = verseKey(verse.book, verse.ch, verse.v)
    }
}

fun verseKey(book: String, ch: Int, v: Int) = "$book|$ch|$v"
fun chunkKey(book: String, ch: Int, v: Int, part: Int) = "v|$book|$ch|$v|$part"
fun anchorKey(book: String, ch: Int, v: Int, i: Int) = "a|$book|$ch|$v|$i"

class Passage(val rows: List<Row>) {
    val headings: List<Row.Heading> = rows.filterIsInstance<Row.Heading>()

    /** 真的帶有經文的綱目 */
    val owns: Set<Int> = rows.filterIsInstance<Row.Chunk>().map { it.sec }.filter { it >= 0 }.toSet()

    /** 第 i 條綱目轄下（含自己、含各層子綱目）真的帶有經文的綱目。點一條綱目收的就是這些。 */
    fun under(i: Int): List<Int> {
        val lv = headings[i].lv
        val out = ArrayList<Int>()
        var j = i
        while (j < headings.size && (j == i || headings[j].lv > lv)) {
            if (j in owns) out += j
            j++
        }
        return out
    }

    fun allFolded(secs: Collection<Int>, folded: Set<Int>) = secs.isNotEmpty() && secs.all { it in folded }

    /** 朗讀提示 → 要亮的列 key。種類 0 序 K = 被綱目切開的第 K 塊，0 = 整節。 */
    fun cueKeys(clip: AudioClip, cue: Cue): List<String> = when (cue.kind) {
        0 -> {
            val chunks = rows.filterIsInstance<Row.Chunk>()
                .filter { it.verse.book == clip.book && it.verse.ch == clip.ch && it.verse.v == cue.v }
            val one = if (cue.idx > 0) chunks.getOrNull(cue.idx - 1) else null
            (one?.let { listOf(it) } ?: chunks).map { it.key }
        }
        1 -> headings.filter { it.anchor == anchorKey(clip.book, clip.ch, cue.v, cue.idx) }.map { it.key }
        else -> listOf(Row.ChapterMark(clip.book, "", clip.ch).key)
    }

    companion object {
        fun build(verses: List<Verse>): Passage {
            val rows = ArrayList<Row>()
            val multiBook = verses.map { it.book }.distinct().size > 1
            var curBook: String? = null
            var curCh = -1
            var sec = -1
            var nSec = 0
            fun heading(lv: Int, text: String, carry: Boolean, anchor: String?) {
                sec = nSec++
                val (title, range) = splitOutline(text, carry)
                rows += Row.Heading(sec, lv, title, range, carry, anchor)
            }
            for (vs in verses) {
                if (vs.book != curBook) {
                    curBook = vs.book; curCh = -1
                    if (multiBook) rows += Row.BookMark(vs.book)
                }
                if (vs.ch != curCh) {
                    curCh = vs.ch
                    rows += Row.ChapterMark(vs.book, vs.abbr, vs.ch)
                }
                for ((lv, text) in vs.carry) heading(lv, text, true, null)
                var pos = 0
                var part = 0
                val pending = ArrayList<Row.Chunk>()
                fun chunk(end: Int) {
                    val c = Row.Chunk(vs, part, vs.text.substring(pos, end), sec, false)
                    rows += c; pending += c
                    pos = end; part++
                }
                vs.outline.forEachIndexed { i, o ->
                    if (o.at > pos) chunk(o.at)
                    heading(o.lv, o.text, false, anchorKey(vs.book, vs.ch, vs.v, i))
                }
                chunk(vs.text.length)
                // 註解接在最後一塊之後
                val lastIdx = rows.lastIndexOf(pending.last())
                rows[lastIdx] = pending.last().copy(last = true)
            }
            return Passage(rows)
        }

        /** 「壹　神的創造　一1～二25」以全形空白分段；末段帶數字的是經節範圍。承接的綱目加「（續）」。 */
        fun splitOutline(text: String, carry: Boolean): Pair<String, String> {
            val parts = text.split('　').toMutableList()
            val range = if (parts.size >= 3 && parts.last().any { it.isDigit() }) parts.removeAt(parts.lastIndex) else ""
            var title = parts.joinToString("　")
            if (carry && !title.contains('續')) title += "（續）"
            return title to range
        }
    }
}
