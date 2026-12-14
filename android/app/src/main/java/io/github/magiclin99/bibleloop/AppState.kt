package io.github.magiclin99.bibleloop

import android.content.Context
import io.github.magiclin99.bibleloop.audio.AudioController
import io.github.magiclin99.bibleloop.audio.AudioSession
import io.github.magiclin99.bibleloop.data.Chapter
import io.github.magiclin99.bibleloop.data.ChapterKey
import io.github.magiclin99.bibleloop.data.Index
import io.github.magiclin99.bibleloop.data.Prefs
import io.github.magiclin99.bibleloop.data.Repository
import io.github.magiclin99.bibleloop.data.Segment
import io.github.magiclin99.bibleloop.data.Track
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * App 層級的狀態：資料、進度、朗讀。活在 Application 裡，所以背景朗讀時
 * 「整天唸完自動下一天」、通知列的上一首／下一首也能換天，不必等畫面。
 */
class AppState(context: Context) {
    val scope = MainScope()
    val repo = Repository(context)
    val prefs = Prefs(context)
    val audio = AudioController(context, scope)
    val sync = io.github.magiclin99.bibleloop.sync.SyncManager(prefs, scope) { toast(it) }

    private val _index = MutableStateFlow<Index?>(null)
    val index: StateFlow<Index?> = _index.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterKey>>(emptyList())
    val chapters: StateFlow<List<ChapterKey>> = _chapters.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    fun toast(msg: String) { _messages.tryEmit(msg) }

    init {
        scope.launch {
            _index.value = repo.index()
            _chapters.value = repo.chapters()
        }
        audio.setRate(prefs.rate.value)
        audio.onSkip = { dir -> skip(dir, autoplay = audio.wantPlay) }
        audio.onEnded = {
            if (prefs.autoNext.value) {
                skip(1, autoplay = true)
                val s = audio.session.value
                if (s != null) toast("自動播放下一段：${s.title}")
            }
        }
        scope.launch { audio.errors.collect { toast(it) } }
    }

    private val total get() = _index.value?.total ?: 364

    // ── 每日讀經 ──
    fun goDay(d: Int) {
        val n = ((d - 1 + total) % total) + 1          // 讀滿一輪繞回第 1 天
        if (n == prefs.day.value) return
        prefs.setDay(n)
        followAudio()
    }

    fun setTrack(t: Track) {
        if (t == prefs.track.value) return
        prefs.setTrack(t)
        followAudio()
    }

    // ── 聖經 ──
    /** 跳到聖經分頁後要定位、閃一下的那一節 */
    val bibleTarget = MutableStateFlow<io.github.magiclin99.bibleloop.data.VerseRef?>(null)

    fun openInBible(ref: io.github.magiclin99.bibleloop.data.VerseRef) {
        goChapter(ChapterKey(ref.abbr, ref.ch))
        bibleTarget.value = ref
    }

    fun goChapter(c: ChapterKey) {
        if (c == prefs.chapter.value) return
        prefs.setChapter(c)
        followAudio()
    }

    fun chapterOffset(c: ChapterKey, dir: Int): ChapterKey? {
        val list = _chapters.value
        val i = list.indexOf(c)
        return if (i < 0) null else list.getOrNull(i + dir)
    }

    // ── 朗讀 ──
    fun dailySession(seg: Segment) = AudioSession(
        key = "d|${seg.day}|${seg.track.key}",
        title = "第 ${seg.day} 天 · ${seg.track.label}",
        subtitle = seg.ref,
        clips = seg.audio,
    )

    fun chapterSession(c: Chapter) = AudioSession(
        key = "b|${c.key.abbr}|${c.key.ch}",
        title = "${c.book} ${c.key.ch}",
        subtitle = "聖經",
        clips = c.audio,
    )

    /** 上一首／下一首、自動下一段：依目前在播的是哪一種內容換天或換章 */
    private fun skip(dir: Int, autoplay: Boolean) {
        val key = audio.session.value?.key ?: return
        if (key.startsWith("d|")) {
            prefs.setDay(((prefs.day.value - 1 + dir + total) % total) + 1)
        } else {
            val cur = prefs.chapter.value ?: return
            val next = chapterOffset(cur, dir) ?: run { audio.pause(); return }
            prefs.setChapter(next)
        }
        followAudio(autoplay)
    }

    /**
     * 閱讀位置換了：正在朗讀同一種內容的話，換成新位置的音檔，原本在播就接著播。
     * 另一個分頁在播的不動（在聖經分頁翻章，不打斷每日讀經的朗讀）。
     */
    private fun followAudio(autoplay: Boolean = audio.wantPlay) {
        val key = audio.session.value?.key ?: return
        scope.launch {
            if (key.startsWith("d|")) {
                val seg = repo.day(prefs.day.value)[prefs.track.value]
                    ?: repo.day(prefs.day.value).values.firstOrNull()
                if (seg == null || seg.audio.isEmpty()) audio.stop() else audio.load(dailySession(seg), autoplay)
            } else {
                val c = prefs.chapter.value ?: return@launch
                val ch = repo.chapter(c)
                if (ch.audio.isEmpty()) audio.stop() else audio.load(chapterSession(ch), autoplay)
            }
        }
    }
}
