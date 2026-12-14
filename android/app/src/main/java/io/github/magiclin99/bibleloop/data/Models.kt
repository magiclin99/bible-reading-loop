package io.github.magiclin99.bibleloop.data

/** 新約 / 舊約兩條軌道。 */
enum class Track(val key: String, val label: String) {
    NT("nt", "新約"), OT("ot", "舊約");

    val other get() = if (this == NT) OT else NT

    companion object {
        fun of(key: String?) = if (key == "ot") OT else NT
    }
}

/** 註解裡的經節引用：body 的 [start, end) 指向 abbr ch:v（note = 指定第幾註）。 */
data class RefLink(val start: Int, val end: Int, val abbr: String, val ch: Int, val v: Int, val note: String?)

data class Note(val label: String, val body: String, val links: List<RefLink>)

/** 綱目。at = 落在經文第幾個字之前（0 = 節首），lv = 層級（1 起）。 */
data class Outline(val at: Int, val lv: Int, val text: String)

data class Verse(
    val book: String,
    val abbr: String,
    val ch: Int,
    val v: Int,
    val text: String,
    val notes: List<Note>,
    val outline: List<Outline>,
    /** 承接自前一段的綱目（日段從綱目中間開始時才有）：(lv, text) */
    val carry: List<Pair<Int, String>>,
)

/** 朗讀提示：[起, 迄) 秒，對到第 v 節的哪一塊。kind 0 經文 / 1 綱目 / 2 章標題。 */
data class Cue(val s: Double, val e: Double, val v: Int, val kind: Int, val idx: Int)

/**
 * 一個音檔裡要播的一段（一章一個 mp3）。e = null 表示播到檔尾。
 * eof = 唸到章末：播到檔尾，不在 e 切（e 只拿來算長度；原因見 apply_audio.py 檔頭）。
 */
data class AudioClip(
    val file: String,
    val book: String,
    val ch: Int,
    val s: Double,
    val e: Double?,
    val cues: List<Cue>,
    val eof: Boolean = false,
) {
    /** 實際要停的地方；null = 播到檔尾 */
    val stopAt: Double? get() = if (eof) null else e
}

/** 一天一條軌道的分量。 */
data class Segment(
    val day: Int,
    val track: Track,
    val book: String,
    val ref: String,
    val verses: List<Verse>,
    val audio: List<AudioClip>,
)

data class DaySummary(val day: Int, val nt: TrackSummary?, val ot: TrackSummary?) {
    operator fun get(t: Track) = if (t == Track.NT) nt else ot
}

data class TrackSummary(val book: String, val ref: String)

/** 聖經座標。 */
data class VerseRef(val abbr: String, val ch: Int, val v: Int = 1)
