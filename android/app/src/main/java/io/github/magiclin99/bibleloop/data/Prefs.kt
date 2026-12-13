package io.github.magiclin99.bibleloop.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 捲動位置：LazyColumn 的第幾個項目、偏移多少 px。 */
data class ScrollPos(val index: Int = 0, val offset: Int = 0)

/**
 * 本機進度。與網頁版不同：沒有「設為第一天」，天數就是計畫的天數。
 * 每個值都是 StateFlow，畫面直接收；寫入同步存進 SharedPreferences。
 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("blr", Context.MODE_PRIVATE)

    private val _day = MutableStateFlow(sp.getInt("day", 1))
    val day: StateFlow<Int> = _day.asStateFlow()

    private val _track = MutableStateFlow(Track.of(sp.getString("track", "nt")))
    val track: StateFlow<Track> = _track.asStateFlow()

    private val _read = MutableStateFlow(sp.getStringSet("read", emptySet())!!.toSet())
    val read: StateFlow<Set<String>> = _read.asStateFlow()

    private val _chapter = MutableStateFlow(
        sp.getString("chapter", null)?.split(':')?.takeIf { it.size == 2 }?.let { ChapterKey(it[0], it[1].toInt()) }
    )
    /** 聖經分頁最後讀到的章；null = 還沒用過，先給書卷目錄 */
    val chapter: StateFlow<ChapterKey?> = _chapter.asStateFlow()

    private val _textScale = MutableStateFlow(sp.getFloat("textScale", 1f))
    val textScale: StateFlow<Float> = _textScale.asStateFlow()

    /** 主題：system / paper / sepia / night / black */
    private val _theme = MutableStateFlow(sp.getString("theme", "system")!!)
    val theme: StateFlow<String> = _theme.asStateFlow()

    /** 經文行高倍數 */
    private val _lineHeight = MutableStateFlow(sp.getFloat("lineHeight", 1.8f))
    val lineHeight: StateFlow<Float> = _lineHeight.asStateFlow()

    /** 明體（襯線）經文；預設黑體 */
    private val _serif = MutableStateFlow(sp.getBoolean("serif", false))
    val serif: StateFlow<Boolean> = _serif.asStateFlow()

    private val _rate = MutableStateFlow(sp.getFloat("rate", 1f))
    val rate: StateFlow<Float> = _rate.asStateFlow()

    private val _autoNext = MutableStateFlow(sp.getBoolean("autoNext", false))
    val autoNext: StateFlow<Boolean> = _autoNext.asStateFlow()

    fun setDay(d: Int) { _day.value = d; sp.edit { putInt("day", d) } }
    fun setTrack(t: Track) { _track.value = t; sp.edit { putString("track", t.key) } }
    fun setChapter(c: ChapterKey) { _chapter.value = c; sp.edit { putString("chapter", "${c.abbr}:${c.ch}") } }
    fun setTextScale(s: Float) { _textScale.value = s; sp.edit { putFloat("textScale", s) } }
    fun setTheme(t: String) { _theme.value = t; sp.edit { putString("theme", t) } }
    fun setLineHeight(h: Float) { _lineHeight.value = h; sp.edit { putFloat("lineHeight", h) } }
    fun setSerif(b: Boolean) { _serif.value = b; sp.edit { putBoolean("serif", b) } }
    fun setRate(r: Float) { _rate.value = r; sp.edit { putFloat("rate", r) } }
    fun setAutoNext(b: Boolean) { _autoNext.value = b; sp.edit { putBoolean("autoNext", b) } }

    fun isRead(day: Int, t: Track) = "$day-${t.key}" in _read.value
    fun setRead(day: Int, t: Track, on: Boolean) {
        val k = "$day-${t.key}"
        val s = if (on) _read.value + k else _read.value - k
        _read.value = s
        sp.edit { putStringSet("read", s) }
    }

    /** 捲動位置只記「目前這一天這一軌」與「目前這一章」各一組，同網頁版。 */
    fun scroll(key: String): ScrollPos? =
        sp.getString("scroll", null)?.split('|')?.takeIf { it.size == 3 && it[0] == key }
            ?.let { ScrollPos(it[1].toInt(), it[2].toInt()) }

    fun setScroll(key: String, p: ScrollPos) { sp.edit { putString("scroll", "$key|${p.index}|${p.offset}") } }

    fun bibleScroll(key: String): ScrollPos? =
        sp.getString("bscroll", null)?.split('|')?.takeIf { it.size == 3 && it[0] == key }
            ?.let { ScrollPos(it[1].toInt(), it[2].toInt()) }

    fun setBibleScroll(key: String, p: ScrollPos) { sp.edit { putString("bscroll", "$key|${p.index}|${p.offset}") } }
}
