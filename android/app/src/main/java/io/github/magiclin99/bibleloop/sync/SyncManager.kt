package io.github.magiclin99.bibleloop.sync

import android.app.Activity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.magiclin99.bibleloop.data.Prefs
import io.github.magiclin99.bibleloop.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * 跨裝置同步。本機 Prefs 仍是唯一的真相來源，雲端只是拿來合併的副本；
 * 沒登入、離線時 App 的行為完全不變。每次都是「拉 → 併 → 有差才寫」，重複呼叫是安全的。
 */
class SyncManager(private val prefs: Prefs, private val scope: CoroutineScope, private val toast: (String) -> Unit) {
    data class Status(val email: String?, val error: Boolean = false, val busy: Boolean = false)

    /** 剛登入、兩邊位置不同時要問的：這台 vs 帳號裡的 */
    data class LinkQuestion(val localDay: Int, val localTrack: Track, val remoteDay: Int, val remoteTrack: Track)

    private var session: Cloud.Session? = prefs.session?.let(::decode)

    private val _status = MutableStateFlow(Status(session?.email))
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _link = MutableStateFlow<LinkQuestion?>(null)
    val link: StateFlow<LinkQuestion?> = _link.asStateFlow()

    private val mutex = Mutex()
    private var pending: Job? = null

    init {
        prefs.onLocalChange = { syncSoon() }
    }

    val signedIn get() = session != null

    // ── 登入／登出 ──
    suspend fun signIn(activity: Activity) {
        val cm = CredentialManager.create(activity)
        val req = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(Cloud.WEB_CLIENT_ID).build())
            .build()
        try {
            val cred = cm.getCredential(activity, req).credential
            if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                toast("登入失敗，請稍後再試"); return
            }
            val google = GoogleIdTokenCredential.createFrom(cred.data)
            val s = Cloud.signIn(google.idToken)
            save(s)
            if (prefs.syncState.isEmpty()) prefs.syncState = "link"
            _status.value = Status(s.email)
            syncNow()
        } catch (_: GetCredentialCancellationException) {
        } catch (_: NoCredentialException) {
            toast("這台裝置上找不到 Google 帳號")
        } catch (e: Exception) {
            android.util.Log.w("sync", "sign in failed", e)
            toast("登入失敗，請稍後再試")
        }
    }

    suspend fun signOut(activity: Activity) {
        pending?.cancel()
        session = null
        prefs.session = null
        prefs.syncState = ""
        _link.value = null
        _status.value = Status(null)
        runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
        toast("已登出，這台裝置的進度仍保留")
    }

    // ── 同步 ──
    fun syncSoon() {
        if (session == null) return
        pending?.cancel()
        pending = scope.launch { delay(2500); syncNow() }
    }

    /** 回到 App 時拉一次（另一台可能讀過了）；離開時把還沒送出的變更趕快送掉 */
    fun onForeground() { if (session != null) scope.launch { syncNow() } }
    fun onBackground() { if (pending?.isActive == true) { pending?.cancel(); scope.launch { syncNow() } } }

    suspend fun syncNow() {
        pending?.cancel()
        if (session == null) return
        mutex.withLock {
            var s = session ?: return
            _status.value = _status.value.copy(busy = true)
            val ok = try {
                if (s.expiresAt - System.currentTimeMillis() < 60_000) s = Cloud.refresh(s).also(::save)
                val remote = Cloud.getProgress(s)
                val r = Merge.merge(local(), remote)
                apply(r)
                r.push?.let { Cloud.setProgress(s, it) }
                true
            } catch (e: Cloud.HttpError) {
                android.util.Log.w("sync", "sync failed", e)
                // refreshToken 失效（帳號停用、改密碼）：當作登出，本機進度不動
                if (e.code == 400 && e.message?.contains("TOKEN") == true) {
                    session = null; prefs.session = null; prefs.syncState = ""
                    _status.value = Status(null); toast("登入已失效，請重新登入"); return
                }
                false
            } catch (e: Exception) {
                android.util.Log.w("sync", "sync failed", e)
                false
            }
            _status.value = Status(s.email, error = !ok)
        }
    }

    /** 使用者在「要用哪一邊的進度」選了：調整本機 posAt 後再同步一次 */
    fun chooseLink(keepLocal: Boolean) {
        prefs.choosePos(keepLocal)
        prefs.syncState = "1"
        _link.value = null
        scope.launch { syncNow() }
    }

    private fun local() = Local(
        read = prefs.read.value, stamps = prefs.stamps,
        day = prefs.day.value, track = prefs.track.value.key,
        posAt = prefs.posAt, linking = prefs.syncState == "link",
    )

    private fun apply(r: MergeResult) {
        if (r.marksChanged) prefs.applyMarks(r.read, r.stamps)
        r.applyPos?.let { p ->
            val moved = p.day != prefs.day.value || p.track != prefs.track.value.key
            prefs.applyRemotePos(p.day, Track.of(p.track), p.at, p.startDay)
            if (moved) toast("已接續其他裝置的進度：第 ${p.day} 天 · ${Track.of(p.track).label}")
        }
        if (r.askLink != null) {
            val p = r.askLink
            _link.value = LinkQuestion(prefs.day.value, prefs.track.value, p.day, Track.of(p.track))
        } else if (prefs.syncState == "link") prefs.syncState = "1"
    }

    private fun save(s: Cloud.Session) {
        session = s
        prefs.session = buildJsonObject {
            put("uid", s.uid); put("email", s.email); put("idToken", s.idToken)
            put("refreshToken", s.refreshToken); put("expiresAt", s.expiresAt)
        }.toString()
    }

    private fun decode(text: String): Cloud.Session? = runCatching {
        val o = Json.parseToJsonElement(text).jsonObject
        fun str(k: String) = (o[k] as JsonPrimitive).contentOrNull!!
        Cloud.Session(str("uid"), str("email"), str("idToken"), str("refreshToken"), (o["expiresAt"] as JsonPrimitive).longOrNull ?: 0)
    }.getOrNull()
}
