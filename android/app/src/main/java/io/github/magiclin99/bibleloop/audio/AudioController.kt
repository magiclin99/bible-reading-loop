package io.github.magiclin99.bibleloop.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.magiclin99.bibleloop.data.AudioClip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max

/** 一段要朗讀的內容：每日讀經的一天一軌，或聖經分頁的一章。 */
data class AudioSession(
    /** "d|天|軌" 或 "b|簡稱|章"：同一個 key 就是同一段，不重載 */
    val key: String,
    val title: String,
    val subtitle: String,
    val clips: List<AudioClip>,
)

/** 播放中的位置。time = 該音檔裡的絕對秒數（提示的時間就是這個座標）。 */
data class PlayPos(
    val key: String? = null,
    val clip: Int = 0,
    val time: Double = 0.0,
    val pos: Double = 0.0,
    val total: Double = 0.0,
    val playing: Boolean = false,
)

/**
 * 朗讀。音檔與時間軸來自網上聖經恢復本，一章一個 mp3，直接串流。
 * 一段內容 = 一串播放清單，每個片段用 ClippingConfiguration 只播 [s, e)，
 * 所以片段之間的銜接在背景、鎖屏時也照常進行，不靠畫面輪詢。
 *
 * 播放器活在 Application 裡（不跟著畫面死），PlaybackService 只是替它包一個
 * MediaSession，讓通知列、鎖定畫面、耳機按鍵都能控制。
 * 通知列的「上一首／下一首」= 前後一天（或前後一章），與網頁版相同。
 */
@OptIn(UnstableApi::class)
class AudioController(private val context: Context, private val scope: CoroutineScope) {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                context,
                // 音檔是 VBR（靜音段用低位元率）。用 CBR 或 Xing 目錄估位置，跳完回報的時間會比
                // 實際快 0～2 秒，片段照 e 切就吃掉最後一兩秒。逐格建索引才跳得準。
                DefaultExtractorsFactory().setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING),
            )
        )
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    /** 給 MediaSession 用：把上一首／下一首改成前後一天，並且永遠可按。 */
    val sessionPlayer: Player = object : ForwardingPlayer(player) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

        override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
        override fun seekToNext() { onSkip?.invoke(1) }
        override fun seekToNextMediaItem() { onSkip?.invoke(1) }
        override fun seekToPrevious() { onSkip?.invoke(-1) }
        override fun seekToPreviousMediaItem() { onSkip?.invoke(-1) }
    }

    /** 上一首(-1)／下一首(+1)：由 AppState 換天或換章，再用 [load] 接著播 */
    var onSkip: ((Int) -> Unit)? = null

    /** 整段播完 */
    var onEnded: (() -> Unit)? = null

    private val _session = MutableStateFlow<AudioSession?>(null)
    val session: StateFlow<AudioSession?> = _session.asStateFlow()

    private val _pos = MutableStateFlow(PlayPos())
    val pos: StateFlow<PlayPos> = _pos.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors

    /** 使用者要它播（換天時據此決定要不要接著播）。地雷 19 的同一個概念。 */
    val wantPlay get() = player.playWhenReady && _session.value != null

    private val durations = HashMap<Int, Double>()
    private var ticker: Job? = null
    private var controller: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) startTicker()
                update()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = update()

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && _session.value != null) {
                    player.playWhenReady = false
                    onEnded?.invoke()
                }
                update()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = update()

            override fun onPlayerError(error: PlaybackException) {
                _errors.tryEmit("朗讀音檔載入失敗，請檢查網路")
                update()
            }
        })
    }

    private fun ensureService() {
        if (controller != null) return
        // 連上 PlaybackService，它才會建立 MediaSession，播放時轉成前景服務、出現通知
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        controller = MediaController.Builder(context, token).buildAsync()
    }

    /**
     * 換成另一段內容。同一個 key 不重載。autoplay = 載完就播。
     * startClip/startAt：從第幾段的哪一秒開始（「從這節朗讀」）。
     */
    fun load(s: AudioSession, autoplay: Boolean, startClip: Int = 0, startAt: Double? = null) {
        if (s.clips.isEmpty()) { stop(); return }
        if (_session.value?.key == s.key && player.mediaItemCount == s.clips.size) {
            if (startAt != null) playFrom(startClip, startAt) else if (autoplay) play()
            return
        }
        ensureService()
        durations.clear()
        _session.value = s
        player.setMediaItems(s.clips.mapIndexed { i, c -> item(s, c, i) }, startClip,
            startAt?.let { ((it - s.clips[startClip].s) * 1000).toLong().coerceAtLeast(0) } ?: 0L)
        player.prepare()
        player.playWhenReady = autoplay
        update()
    }

    private fun item(s: AudioSession, c: AudioClip, i: Int): MediaItem = MediaItem.Builder()
        .setMediaId("${s.key}#$i")
        .setUri(Uri.parse(audioUrl(c.file)))
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs((c.s * 1000).toLong())
                .setEndPositionMs(c.stopAt?.let { (it * 1000).toLong() } ?: C.TIME_END_OF_SOURCE)
                .build()
        )
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("${c.book} ${c.ch}")
                .setArtist(s.subtitle)
                .setAlbumTitle("一年讀經")
                .build()
        )
        .build()

    fun play() {
        if (_session.value == null) return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    fun pause() = player.pause()
    fun toggle() = if (player.playWhenReady) pause() else play()

    fun stop() {
        player.stop()
        player.clearMediaItems()
        _session.value = null
        update()
    }

    /** 從第 clip 段的 at 秒（音檔絕對時間）開始播 */
    fun playFrom(clip: Int, at: Double) {
        val c = _session.value?.clips?.getOrNull(clip) ?: return
        player.seekTo(clip, ((at - c.s) * 1000).toLong().coerceAtLeast(0))
        play()
    }

    /** 拖進度條：pos = 整段內容的第幾秒 */
    fun seekTotal(pos: Double) {
        val clips = _session.value?.clips ?: return
        var n = 0.0
        clips.forEachIndexed { j, c ->
            val len = clipLen(j, c)
            if (pos < n + len || j == clips.lastIndex) {
                player.seekTo(j, (max(0.0, pos - n) * 1000).toLong())
                return
            }
            n += len
        }
    }

    fun setRate(r: Float) = player.setPlaybackSpeed(r)

    private fun clipLen(i: Int, c: AudioClip): Double =
        c.e?.let { it - c.s } ?: durations[i] ?: 0.0

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive && player.isPlaying) {
                update()
                delay(100)
            }
            update()
        }
    }

    private fun update() {
        val s = _session.value
        if (s == null) { _pos.value = PlayPos(); return }
        val i = player.currentMediaItemIndex.coerceIn(0, s.clips.lastIndex)
        val c = s.clips[i]
        if (c.e == null && player.duration != C.TIME_UNSET) durations[i] = player.duration / 1000.0
        val inClip = player.currentPosition / 1000.0
        var before = 0.0
        for (j in 0 until i) before += clipLen(j, s.clips[j])
        val total = s.clips.withIndex().sumOf { (j, x) -> clipLen(j, x) }
        // eof 的片段會播過 e 一點點（播到檔尾），進度別超出
        _pos.value = PlayPos(s.key, i, c.s + inClip, (before + inClip).coerceAtMost(total), total, player.playWhenReady)
    }

    companion object {
        const val AUDIO_BASE = "https://plan.bible365.today/plan/mp3/bible/"

        /** docs/data 的 f 已經是編碼過的路徑（如 `14/20-2%20Chronicles`），照網頁版原樣接上，不可再編一次 */
        fun audioUrl(file: String) = "$AUDIO_BASE$file.mp3"
        /** 提示比實際發音略早，晚一點才換高亮（同網頁版） */
        const val LEAD = 0.18
        val RATES = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
    }
}
