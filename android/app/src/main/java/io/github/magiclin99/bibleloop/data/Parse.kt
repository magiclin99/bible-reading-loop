package io.github.magiclin99.bibleloop.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** docs/data 的 JSON → 模型。格式見 apply_links.py / apply_outline.py / apply_audio.py 的檔頭。 */
object Parse {
    private val json = Json { ignoreUnknownKeys = true }

    private val JsonElement.str get() = jsonPrimitive.content
    private val JsonElement.num get() = jsonPrimitive.int
    private fun JsonObject.arr(k: String): JsonArray = (this[k] as? JsonArray) ?: JsonArray(emptyList())

    fun index(text: String): Index {
        val o = json.parseToJsonElement(text).jsonObject
        val days = o.arr("days").map { d ->
            val dj = d.jsonObject
            fun ts(k: String) = (dj[k] as? JsonObject)?.let { TrackSummary(it["book"]!!.str, it["ref"]!!.str) }
            DaySummary(dj["day"]!!.num, ts("nt"), ts("ot"))
        }
        val abbr = o["abbr"]!!.jsonObject.mapValues { it.value.str }
        val loc = o["loc"]!!.jsonObject.mapValues { (_, segs) ->
            segs.jsonArray.map { s ->
                val a = s.jsonArray
                LocEntry(a[0].num, a[1].num, a[2].num, Track.of(a[3].str))
            }
        }
        return Index(days, abbr, loc)
    }

    fun day(text: String): Map<Track, Segment> {
        val o = json.parseToJsonElement(text).jsonObject
        val day = o["day"]!!.num
        val out = LinkedHashMap<Track, Segment>()
        for (t in Track.entries) {
            val s = o[t.key] as? JsonObject ?: continue
            out[t] = Segment(
                day = day,
                track = t,
                book = s["book"]!!.str,
                ref = s["ref"]!!.str,
                verses = s.arr("verses").map { verse(it.jsonObject) },
                audio = s.arr("audio").map { clip(it.jsonObject) },
            )
        }
        return out
    }

    private fun verse(o: JsonObject) = Verse(
        book = o["book"]!!.str,
        abbr = o["abbr"]!!.str,
        ch = o["ch"]!!.num,
        v = o["v"]!!.num,
        text = o["text"]!!.str,
        notes = o.arr("notes").map { n ->
            val nj = n.jsonObject
            Note(nj["label"]!!.str, nj["body"]!!.str, nj.arr("links").map { l ->
                val a = l.jsonArray
                RefLink(a[0].num, a[1].num, a[2].str, a[3].num, a[4].num, a.getOrNull(5).noteLabel())
            })
        },
        outline = o.arr("outline").map { val a = it.jsonArray; Outline(a[0].num, a[1].num, a[2].str) },
        carry = o.arr("carry").map { val a = it.jsonArray; a[0].num to a[1].str },
    )

    private fun JsonElement?.noteLabel(): String? = when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> contentOrNull
        else -> null
    }

    private fun clip(o: JsonObject) = AudioClip(
        file = o["f"]!!.str,
        book = o["bk"]!!.str,
        ch = o["ch"]!!.num,
        s = o["s"]!!.jsonPrimitive.double,
        e = (o["e"] as? JsonPrimitive)?.doubleOrNull,
        eof = (o["eof"] as? JsonPrimitive)?.intOrNull == 1,
        cues = o.arr("c").map {
            val a = it.jsonArray
            Cue(a[0].jsonPrimitive.double, a[1].jsonPrimitive.double, a[2].num, a[3].num, a[4].num)
        },
    )
}

/** index.loc 的一筆：這卷書在第 day 天 track 軌從 ch:v 開始。 */
data class LocEntry(val ch: Int, val v: Int, val day: Int, val track: Track)

class Index(
    val days: List<DaySummary>,
    /** 簡稱 → 全名 */
    val abbr: Map<String, String>,
    val loc: Map<String, List<LocEntry>>,
) {
    val total get() = days.size
    val fullToAbbr: Map<String, String> = abbr.entries.associate { it.value to it.key }

    /** 聖經座標 → 落在哪一天哪一軌（最後一個起點 <= 目標）。地雷 1：連結存座標，天數載入時才反查。 */
    fun resolve(abbr: String, ch: Int, v: Int): LocEntry? =
        loc[abbr]?.lastOrNull { it.ch < ch || (it.ch == ch && it.v <= v) }

    /** 涵蓋某一章的所有日段（一章可能被切在兩天）。 */
    fun segmentsOfChapter(abbr: String, ch: Int, lastVerse: Int): List<LocEntry> {
        val segs = loc[abbr] ?: return emptyList()
        val first = resolve(abbr, ch, 1) ?: return emptyList()
        return segs.filter { it == first || (it.ch == ch && it.v in 2..lastVerse) }
    }
}
