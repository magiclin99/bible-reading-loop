package io.github.magiclin99.bibleloop.data

import android.content.Context
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 搜尋與目錄用的一節：來自 docs/data/bible.tsv（由 apply_bible.py 產生，網頁版共用）。 */
data class VerseLine(val abbr: String, val ch: Int, val v: Int, val day: Int, val track: Track, val text: String)

data class BookInfo(val abbr: String, val name: String, val chapters: List<Int>) {
    /** chapters[i] = 第 i+1 章的節數 */
    val chapterCount get() = chapters.size
}

data class ChapterKey(val abbr: String, val ch: Int)

/** 一章的內容，由涵蓋它的一或兩個日段拼起來。 */
data class Chapter(val key: ChapterKey, val book: String, val verses: List<Verse>, val audio: List<AudioClip>)

data class SearchHit(val line: VerseLine, val book: String)

class Repository(private val context: Context) {
    private val dayCache = LruCache<Int, Map<Track, Segment>>(12)
    private val lock = Mutex()
    private var _index: Index? = null
    private var _lines: List<VerseLine>? = null
    private var _books: List<BookInfo>? = null

    suspend fun index(): Index = lock.withLock {
        _index ?: withContext(Dispatchers.IO) { Parse.index(asset("index.json")) }.also { _index = it }
    }

    suspend fun day(n: Int): Map<Track, Segment> {
        dayCache.get(n)?.let { return it }
        val d = withContext(Dispatchers.IO) { Parse.day(asset("day-%03d.json".format(n))) }
        dayCache.put(n, d)
        return d
    }

    /** 查一節（含註解）：座標 → 哪一天 → 那天的資料裡找 */
    suspend fun verse(abbr: String, ch: Int, v: Int): Verse? {
        val loc = index().resolve(abbr, ch, v) ?: return null
        return day(loc.day)[loc.track]?.verses?.firstOrNull { it.abbr == abbr && it.ch == ch && it.v == v }
    }

    suspend fun lines(): List<VerseLine> = lock.withLock {
        _lines ?: withContext(Dispatchers.IO) {
            asset("bible.tsv").lineSequence().filter { it.isNotEmpty() }.map {
                val p = it.split('\t', limit = 6)
                VerseLine(p[0], p[1].toInt(), p[2].toInt(), p[3].toInt(), Track.of(p[4]), p[5])
            }.toList()
        }.also { _lines = it }
    }

    suspend fun books(): List<BookInfo> {
        _books?.let { return it }
        val idx = index()
        val ls = lines()
        val out = withContext(Dispatchers.Default) {
            val byBook = ls.groupBy { it.abbr }
            Books.ORDER.mapNotNull { ab ->
                val vs = byBook[ab] ?: return@mapNotNull null
                val maxCh = vs.maxOf { it.ch }
                val counts = IntArray(maxCh)
                vs.forEach { counts[it.ch - 1] = maxOf(counts[it.ch - 1], it.v) }
                BookInfo(ab, idx.abbr[ab] ?: ab, counts.toList())
            }
        }
        _books = out
        return out
    }

    /** 全本聖經的章，正典順序（聖經分頁左右滑就是在這串裡移動）。 */
    suspend fun chapters(): List<ChapterKey> = books().flatMap { b -> (1..b.chapterCount).map { ChapterKey(b.abbr, it) } }

    suspend fun chapter(key: ChapterKey): Chapter {
        val idx = index()
        val book = books().first { it.abbr == key.abbr }
        val last = book.chapters[key.ch - 1]
        val segs = idx.segmentsOfChapter(key.abbr, key.ch, last)
        val verses = ArrayList<Verse>()
        val clips = ArrayList<AudioClip>()
        for (s in segs) {
            val seg = day(s.day)[s.track] ?: continue
            seg.verses.filter { it.abbr == key.abbr && it.ch == key.ch }.forEach { vs ->
                // 「承接」是日段開頭補的綱目（續），在整章閱讀裡只有章首那一節才有意義
                verses += if (verses.isEmpty()) vs else vs.copy(carry = emptyList())
            }
            clips += seg.audio.filter { it.book == book.name && it.ch == key.ch }
        }
        return Chapter(key, book.name, verses, mergeClips(clips))
    }

    /** 同一章被切在兩天時，兩段音訊合成一段：起點取早的、終點取晚的、提示取聯集。 */
    private fun mergeClips(clips: List<AudioClip>): List<AudioClip> {
        if (clips.size <= 1) return clips
        val first = clips.first()
        val end = if (clips.any { it.e == null }) null else clips.maxOf { it.e!! }
        return listOf(first.copy(s = clips.minOf { it.s }, e = end, eof = clips.any { it.eof },
            cues = clips.flatMap { it.cues }.distinct().sortedBy { it.s }))
    }

    suspend fun search(query: String, scope: Track?): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val idx = index()
        val terms = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return withContext(Dispatchers.Default) {
            lines().asSequence()
                .filter { scope == null || Books.isOT(it.abbr) == (scope == Track.OT) }
                .filter { l -> terms.all { l.text.contains(it) } }
                .map { SearchHit(it, idx.abbr[it.abbr] ?: it.abbr) }
                .toList()
        }
    }

    private fun asset(name: String) = context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
}
