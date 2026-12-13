package io.github.magiclin99.bibleloop.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 跨裝置同步的雲端端點：跟網頁版同一個 Firebase 專案、同一份 progress/{uid} 文件。
 * 不用 Firebase Android SDK（那要 google-services.json 與 Gradle 外掛），直接打 REST：
 *   登入：Google ID token → Identity Toolkit signInWithIdp → Firebase idToken / refreshToken
 *   資料：Firestore REST，Authorization: Bearer idToken；權限一樣由 firestore.rules 把關
 * 這些設定值本來就公開（docs/firebase-config.js 同一組），擋人的是 firestore.rules。
 */
object Cloud {
    const val API_KEY = "AIzaSyAFj_t5N5ceHiNF2jiMYgdgKJucOhG4sLs"
    const val PROJECT = "bible-reading-loop"
    /** Firebase 啟用 Google 登入時自動建立的 Web client；Android 用它當 serverClientId 取得 ID token */
    const val WEB_CLIENT_ID = "1083289520618-ungbqkk0lhnfd1c4acpdcnn68k30ug20.apps.googleusercontent.com"
    /** API key 若限制了 HTTP referrer（給網頁用），REST 呼叫帶同一個 Referer 才過得去 */
    private const val REFERER = "https://magiclin99.github.io/"

    private val json = Json { ignoreUnknownKeys = true }

    data class Session(val uid: String, val email: String, val idToken: String, val refreshToken: String, val expiresAt: Long)

    class HttpError(val code: Int, body: String) : IOException("HTTP $code: ${body.take(300)}")

    private suspend fun http(method: String, url: String, body: String?, contentType: String = "application/json", bearer: String? = null): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = if (method == "PATCH") "POST" else method
                if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                c.connectTimeout = 15000
                c.readTimeout = 20000
                c.setRequestProperty("Referer", REFERER)
                bearer?.let { c.setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", contentType)
                    c.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = c.responseCode
                val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                code to text
            } finally {
                c.disconnect()
            }
        }

    private fun now() = System.currentTimeMillis()

    /** Google ID token 換 Firebase 身分 */
    suspend fun signIn(googleIdToken: String): Session {
        val body = buildJsonObject {
            put("postBody", "id_token=${URLEncoder.encode(googleIdToken, "UTF-8")}&providerId=google.com")
            put("requestUri", "http://localhost")
            put("returnSecureToken", true)
            put("returnIdpCredential", true)
        }.toString()
        val (code, text) = http("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=$API_KEY", body)
        if (code != 200) throw HttpError(code, text)
        val o = json.parseToJsonElement(text).jsonObject
        return Session(
            uid = o.str("localId")!!, email = o.str("email") ?: "",
            idToken = o.str("idToken")!!, refreshToken = o.str("refreshToken")!!,
            expiresAt = now() + (o.str("expiresIn")?.toLong() ?: 3600) * 1000,
        )
    }

    /** idToken 一小時過期，用 refreshToken 換新的 */
    suspend fun refresh(s: Session): Session {
        val (code, text) = http(
            "POST", "https://securetoken.googleapis.com/v1/token?key=$API_KEY",
            "grant_type=refresh_token&refresh_token=${URLEncoder.encode(s.refreshToken, "UTF-8")}",
            contentType = "application/x-www-form-urlencoded",
        )
        if (code != 200) throw HttpError(code, text)
        val o = json.parseToJsonElement(text).jsonObject
        return s.copy(
            idToken = o.str("id_token")!!, refreshToken = o.str("refresh_token") ?: s.refreshToken,
            expiresAt = now() + (o.str("expires_in")?.toLong() ?: 3600) * 1000,
        )
    }

    private fun docUrl(uid: String) =
        "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents/progress/$uid"

    /** 讀 progress/{uid}，轉成網頁版 SDK 看到的那種一般 JSON；不存在回傳 null */
    suspend fun getProgress(s: Session): JsonObject? {
        val (code, text) = http("GET", docUrl(s.uid), null, bearer = s.idToken)
        if (code == 404) return null
        if (code != 200) throw HttpError(code, text)
        val fields = json.parseToJsonElement(text).jsonObject["fields"]?.jsonObject ?: return JsonObject(emptyMap())
        return JsonObject(fields.mapValues { fromValue(it.value) })
    }

    /** 整份覆寫（同網頁版 setDoc；PATCH 不帶 updateMask = 取代整份文件） */
    suspend fun setProgress(s: Session, doc: JsonObject) {
        val body = buildJsonObject { put("fields", JsonObject(doc.mapValues { toValue(it.value) }).jsonObject) }.toString()
        val (code, text) = http("PATCH", docUrl(s.uid), body, bearer = s.idToken)
        if (code != 200) throw HttpError(code, text)
    }

    // ── Firestore 的型別包裝 ↔ 一般 JSON ──
    private fun fromValue(v: JsonElement): JsonElement {
        val o = v.jsonObject
        o["mapValue"]?.let { m ->
            val f = m.jsonObject["fields"]?.jsonObject ?: return JsonObject(emptyMap())
            return JsonObject(f.mapValues { fromValue(it.value) })
        }
        o["integerValue"]?.let { return JsonPrimitive(it.jsonPrimitive.content.toLong()) }
        o["doubleValue"]?.let { return JsonPrimitive(it.jsonPrimitive.doubleOrNull ?: 0.0) }
        o["booleanValue"]?.let { return JsonPrimitive(it.jsonPrimitive.booleanOrNull ?: false) }
        o["stringValue"]?.let { return JsonPrimitive(it.jsonPrimitive.content) }
        return kotlinx.serialization.json.JsonNull
    }

    private fun toValue(v: JsonElement): JsonElement = when (v) {
        is JsonObject -> buildJsonObject { put("mapValue", buildJsonObject { put("fields", JsonObject(v.mapValues { toValue(it.value) })) }) }
        is JsonPrimitive -> when {
            v.isString -> buildJsonObject { put("stringValue", v.content) }
            v.booleanOrNull != null -> buildJsonObject { put("booleanValue", v.booleanOrNull!!) }
            v.longOrNull != null -> buildJsonObject { put("integerValue", v.longOrNull!!.toString()) }
            else -> buildJsonObject { put("doubleValue", v.doubleOrNull ?: 0.0) }
        }
        else -> buildJsonObject { put("nullValue", null as String?) }
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
}
