package io.github.magiclin99.bibleloop

import io.github.magiclin99.bibleloop.sync.Local
import io.github.magiclin99.bibleloop.sync.Merge
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 同網頁版 mergeRemote() 的規則（地雷 12、15） */
class MergeTest {
    private fun doc(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun local(read: Set<String> = emptySet(), stamps: Map<String, Long> = emptyMap(), day: Int = 1, track: String = "nt", posAt: Long = 0, linking: Boolean = false) =
        Local(read, stamps, day, track, posAt, linking)

    @Test fun unreadWinsWhenNewer() {
        // 另一台取消已讀（較新）：不可因為本機有就取聯集復活
        val r = Merge.merge(local(read = setOf("3-nt"), stamps = mapOf("3-nt" to 100)),
            doc("""{"marks":{"3-nt":{"r":false,"t":200}},"pos":{"startDay":1,"currentDay":1,"currentTrack":"nt","at":0}}"""))
        assertTrue("3-nt" !in r.read)
        assertTrue(r.marksChanged)
        assertNull(r.push)
    }

    @Test fun legacyMarksUnion() {
        val r = Merge.merge(local(read = setOf("1-nt")),
            doc("""{"marks":{"2-ot":{"r":true,"t":0}},"pos":{"startDay":1,"currentDay":1,"currentTrack":"nt","at":0}}"""))
        assertEquals(setOf("1-nt", "2-ot"), r.read)
        assertNotNull(r.push)
    }

    @Test fun newerRemotePosAppliedAndStartDayKept() {
        val r = Merge.merge(local(day = 5, posAt = 10, read = setOf("1-nt"), stamps = mapOf("1-nt" to 1)),
            doc("""{"marks":{},"pos":{"startDay":7,"currentDay":30,"currentTrack":"ot","at":50}}"""))
        assertEquals(30, r.applyPos!!.day)
        assertEquals(50, r.applyPos!!.at)
        val pos = r.push!!["pos"]!!.jsonObject
        assertEquals("7", pos["startDay"]!!.jsonPrimitive.content)
        assertEquals("30", pos["currentDay"]!!.jsonPrimitive.content)
        assertEquals("50", pos["at"]!!.jsonPrimitive.content)
    }

    @Test fun linkingAsksAndKeepsRemotePos() {
        val r = Merge.merge(local(day = 2, posAt = 999, linking = true, read = setOf("1-nt"), stamps = mapOf("1-nt" to 5)),
            doc("""{"marks":{},"pos":{"startDay":1,"currentDay":23,"currentTrack":"nt","at":1}}"""))
        assertNotNull(r.askLink)
        assertNull(r.applyPos)
        val pos = r.push!!["pos"]!!.jsonObject   // 已讀照常上傳，位置原封不動寫回
        assertEquals("23", pos["currentDay"]!!.jsonPrimitive.content)
    }

    @Test fun firstUploadWhenNoDoc() {
        val r = Merge.merge(local(day = 4, posAt = 1), null)
        val d: JsonObject = r.push!!
        assertEquals("4", d["pos"]!!.jsonObject["currentDay"]!!.jsonPrimitive.content)
        assertEquals("1", d["pos"]!!.jsonObject["startDay"]!!.jsonPrimitive.content)
    }
}
