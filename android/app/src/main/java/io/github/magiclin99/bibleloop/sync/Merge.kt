package io.github.magiclin99.bibleloop.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** 本機這一份。read = 已讀的 "天-軌"；stamps = 每筆最後一次標記或取消的時間；posAt = 位置最後被改的時間。 */
data class Local(
    val read: Set<String>,
    val stamps: Map<String, Long>,
    val day: Int,
    val track: String,
    val posAt: Long,
    /** 剛登入、位置還沒跟帳號對過（地雷 15） */
    val linking: Boolean,
)

data class RemotePos(val startDay: Int, val day: Int, val track: String, val at: Long)

data class MergeResult(
    val read: Set<String>,
    val stamps: Map<String, Long>,
    val marksChanged: Boolean,
    /** 要套用別台的位置（不可在本機重蓋時間戳，地雷 12） */
    val applyPos: RemotePos?,
    /** 兩邊位置都動過又不同：先擱著問使用者 */
    val askLink: RemotePos?,
    /** 要寫回雲端的整份文件；雲端已是最新則 null */
    val push: JsonObject?,
)

/**
 * 網頁版 mergeRemote() 的 Kotlin 版，規則必須一致（兩邊寫同一份文件）：
 *   已讀標記：逐筆比時間戳，新的贏；同時間已讀贏。不可取聯集：取消已讀會在另一台復活。
 *   閱讀位置：整組比 at，新的贏。剛登入的第一次、兩邊都動過且不同 → 問使用者。
 * Android 沒有「設為第一天」：寫回時沿用雲端的 startDay，不去動網頁版使用者的天數標法。
 */
object Merge {
    const val TOTAL = 364
    private val MARK = Regex("^([1-9]\\d{0,2})-(nt|ot)$")
    fun validMark(k: String) = MARK.matchEntire(k)?.let { it.groupValues[1].toInt() <= TOTAL } ?: false
    private fun validDay(n: Int?) = n != null && n in 1..TOTAL

    private fun JsonObject.num(k: String): Long? = (this[k] as? JsonPrimitive)?.let { it.contentOrNull?.toLongOrNull() ?: it.doubleOrNull?.toLong() }

    fun remotePos(remote: JsonObject?): RemotePos? {
        val p = remote?.get("pos") as? JsonObject ?: return null
        val sd = p.num("startDay")?.toInt()
        val d = p.num("currentDay")?.toInt()
        val t = (p["currentTrack"] as? JsonPrimitive)?.contentOrNull
        if (!validDay(sd) || !validDay(d) || (t != "nt" && t != "ot")) return null
        return RemotePos(sd!!, d!!, t!!, p.num("at") ?: 0)
    }

    fun merge(local: Local, remote: JsonObject?): MergeResult {
        val rMarks = remote?.get("marks") as? JsonObject ?: JsonObject(emptyMap())
        var push = remote == null
        var changed = false
        val read = local.read.toMutableSet()
        val stamps = local.stamps.toMutableMap()

        for (k in local.read + local.stamps.keys + rMarks.keys) {
            if (!validMark(k)) continue
            val lr = k in local.read
            val lt = local.stamps[k] ?: 0
            val rm = rMarks[k] as? JsonObject
            val rr = (rm?.get("r") as? JsonPrimitive)?.booleanOrNull ?: false
            val rt = rm?.num("t") ?: 0
            if (rt > lt || (rt == lt && rr && !lr)) {
                if (rr) read += k else read -= k
                if (rt > 0) stamps[k] = rt
                changed = true
            } else if (lt > rt || lr != rr) push = true
        }

        val rp = remotePos(remote)
        val lt = local.posAt
        val rt = rp?.at ?: 0
        var apply: RemotePos? = null
        var ask: RemotePos? = null
        if (local.linking && rp != null && lt > 0 && rt > 0 && (rp.day != local.day || rp.track != local.track)) {
            ask = rp
        } else if (rp != null && rt > lt) {
            apply = rp
        } else if (lt > rt) push = true

        val doc = if (!push) null else buildJsonObject {
            put("v", 1)
            put("marks", buildJsonObject {
                for (k in (read + stamps.keys).sorted()) if (validMark(k)) put(k, buildJsonObject {
                    put("r", k in read); put("t", stamps[k] ?: 0)
                })
            })
            // 位置擱著時，雲端的位置原封不動寫回去
            put("pos", buildJsonObject {
                if (ask != null) {
                    put("startDay", ask.startDay); put("currentDay", ask.day); put("currentTrack", ask.track); put("at", ask.at)
                } else {
                    val a = apply
                    put("startDay", rp?.startDay ?: 1)
                    put("currentDay", a?.day ?: local.day)
                    put("currentTrack", a?.track ?: local.track)
                    put("at", a?.at ?: lt)
                }
            })
        }
        return MergeResult(read, stamps, changed, apply, ask, doc)
    }
}
