package io.github.magiclin99.bibleloop

import io.github.magiclin99.bibleloop.data.Parse
import io.github.magiclin99.bibleloop.data.RefParser
import io.github.magiclin99.bibleloop.data.Track
import io.github.magiclin99.bibleloop.ui.reader.Passage
import io.github.magiclin99.bibleloop.ui.reader.Row
import io.github.magiclin99.bibleloop.ui.reader.visibleItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 直接讀 repo 裡的 docs/data（App 打包的就是這份），驗證解析與畫面列的規則。 */
class DataTest {
    private val data = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "docs/data") }.first { it.isDirectory }
    private val index by lazy { Parse.index(File(data, "index.json").readText()) }
    private fun day(n: Int) = Parse.day(File(data, "day-%03d.json".format(n)).readText())

    @Test fun indexCoversPlan() {
        assertEquals(364, index.total)
        assertEquals("馬太福音", index.abbr["太"])
    }

    @Test fun resolveCoordinatesToDays() {
        // 地雷 1：座標反查天數
        val gal = index.resolve("加", 3, 14)!!
        assertEquals(Track.NT, gal.track)
        val seg = day(gal.day)[gal.track]!!
        assertTrue(seg.verses.any { it.abbr == "加" && it.ch == 3 && it.v == 14 })
        assertEquals(1, index.resolve("創", 1, 1)!!.day)
    }

    @Test fun verseSplitByOutlineBecomesTwoChunks() {
        // 地雷 10：創1:2 被綱目從中間切開
        val p = Passage.build(day(1)[Track.OT]!!.verses)
        val chunks = p.rows.filterIsInstance<Row.Chunk>().filter { it.verse.ch == 1 && it.verse.v == 2 }
        assertEquals(2, chunks.size)
        assertEquals(listOf(false, true), chunks.map { it.last })
        assertTrue(chunks[0].sec != chunks[1].sec)
        assertEquals(chunks[0].verse.text, chunks.joinToString("") { it.text })
    }

    @Test fun foldingHidesVersesButKeepsOutline() {
        val p = Passage.build(day(1)[Track.OT]!!.verses)
        val all = visibleItems(p, p.owns, emptySet())
        assertTrue(all.none { it is io.github.magiclin99.bibleloop.ui.reader.Item.Of && it.row is Row.Chunk })
        assertEquals(p.headings.size, all.count { it is io.github.magiclin99.bibleloop.ui.reader.Item.Of && it.row is Row.Heading })
        // 第一條（壹）轄下涵蓋整個大段
        assertTrue(p.under(0).size > 1)
    }

    @Test fun bibleTsvCoversWholeBible() {
        // 搜尋與書卷目錄用的 bible.tsv 由 apply_bible.py 產生、進版控（網頁共用），App 直接打包
        val lines = File(data, "bible.tsv").readLines()
        assertEquals(31103, lines.size)
        assertEquals("創\t1\t1\t1\tot\t起初神創造諸天與地，", lines.first())
        assertTrue(lines.last().startsWith("啟\t22\t21\t"))
        assertTrue(lines.all { it.split('\t').size == 6 })
    }

    @Test fun outlineRangeSplit() {
        assertEquals("壹　神的創造" to "一1～二25", Passage.splitOutline("壹　神的創造　一1～二25", false))
        assertEquals("一　譜系（續）" to "", Passage.splitOutline("一　譜系", true))
    }

    @Test fun cuesMapToRows() {
        val seg = day(1)[Track.OT]!!
        val p = Passage.build(seg.verses)
        val clip = seg.audio.first()
        val keys = clip.cues.flatMap { p.cueKeys(clip, it) }.toSet()
        val rowKeys = p.rows.map { it.key }.toSet()
        assertTrue(keys.isNotEmpty())
        assertTrue("提示對不到列：${keys - rowKeys}", rowKeys.containsAll(keys))
        // 「壹 神的創造」綱目有自己的提示
        assertTrue(keys.any { it.startsWith("o|") })
    }

    @Test fun parseRefs() {
        val names = index.abbr
        val chs = { ab: String -> if (ab == "詩") 150 else 50 }
        val vs = { _: String, _: Int -> 40 }
        assertEquals("約", RefParser.parse("約3:16", names, chs, vs)!!.abbr)
        assertEquals(16, RefParser.parse("約翰福音 3:16", names, chs, vs)!!.v)
        assertEquals("約壹", RefParser.parse("約壹1:9", names, chs, vs)!!.abbr)
        assertEquals(1, RefParser.parse("詩23", names, chs, vs)!!.v)
        assertNull(RefParser.parse("神愛世人", names, chs, vs))
        assertNotNull(RefParser.parse("約 3 16", names, chs, vs))
    }

    /** 書名有空格的書卷（撒上、代下、林前…）：f 已編碼，重複編碼會變 %2520 而 404 */
    @Test fun audioUrlNotDoubleEncoded() {
        assertEquals(
            "https://plan.bible365.today/plan/mp3/bible/14/20-2%20Chronicles.mp3",
            io.github.magiclin99.bibleloop.audio.AudioController.audioUrl("14/20-2%20Chronicles"),
        )
    }

    /** 唸到章末的片段播到檔尾，不在 e 切；章中間結束的照 e 切（VBR 跳轉誤差，見 apply_audio.py） */
    @Test fun chapterEndClipsPlayToEof() {
        val ot = day(182)[Track.OT]!!.audio            // 代下 33:1–36:23，四章都唸到章末
        assertTrue(ot.all { it.eof && it.stopAt == null && it.e != null })
        val mid = (1..364).asSequence().flatMap { d -> day(d).values.asSequence().flatMap { it.audio } }
            .first { !it.eof && it.e != null }
        assertEquals(mid.e, mid.stopAt)
    }
}
