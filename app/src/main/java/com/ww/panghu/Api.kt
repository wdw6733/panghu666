package com.ww.panghu

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.TimeUnit

class ApiException(msg: String, val code: Int = 0, val raw: String? = null) : Exception(msg)

sealed class LoginResult {
    object Ok : LoginResult()
    data class NeedOtp(val otpToken: String) : LoginResult()
}

class Api private constructor(context: Context) {
    val store = SecureStore(context)

    /** 给所有发往自家服务器的请求加鉴权头（图片、视频也走这里） */
    private val authInterceptor = Interceptor { chain ->
        val req = chain.request()
        val host = base()?.toHttpUrlOrNull()?.host
        val b = req.newBuilder().header("User-Agent", "Panghu-Android/${BuildInfo.VERSION}")
        if (host != null && req.url.host.equals(host, true) && req.header("Authorization") == null) {
            store.jwt?.let { b.header("Authorization", "Bearer $it") }
            store.apiKey?.let { b.header("X-API-Key", it) }
        }
        chain.proceed(b.build())
    }

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(authInterceptor)
        .build()

    fun base(): String? = store.server?.trimEnd('/')

    fun abs(pathOrUrl: String?): String? {
        if (pathOrUrl.isNullOrBlank()) return null
        val b = base() ?: return null
        if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            val host = pathOrUrl.toHttpUrlOrNull()?.host
            val myHost = b.toHttpUrlOrNull()?.host
            // 外部/内网图片地址交给服务器的图片代理，手机未必能直连
            return if (host != null && myHost != null && !host.equals(myHost, true))
                "$b/api/v1/img-proxy/?url=" + Uri.encode(pathOrUrl)
            else pathOrUrl
        }
        return b + (if (pathOrUrl.startsWith("/")) pathOrUrl else "/$pathOrUrl")
    }

    fun coverFor(item: MediaItem): String? =
        abs(item.image) ?: item.code?.let { "${base()}/api/v1/articles/r18-gallery/image?kind=thumb&number=" + Uri.encode(it) }

    fun posterFor(item: MediaItem): String? =
        item.code?.let { "${base()}/api/v1/articles/r18-gallery/image?kind=poster&number=" + Uri.encode(it) } ?: abs(item.image)

    fun directStreamUrl(id: String) = "${base()}/api/v1/articles/emby-items/${Uri.encode(id)}/emby-stream"
    fun hlsUrl(id: String) = "${base()}/api/v1/articles/emby-items/${Uri.encode(id)}/emby-hls/master.m3u8"

    // ---------- 底层请求 ----------
    private suspend fun call(req: Request): Pair<Any?, String> = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            val parsed = try { JSONTokener(body).nextValue() } catch (e: Exception) { null }
            if (!resp.isSuccessful) {
                if (resp.code == 401) throw ApiException("登录已过期，请重新登录", 401, body)
                throw ApiException(errMsg(parsed) ?: "HTTP ${resp.code}", resp.code, body)
            }
            val o = parsed as? JSONObject
            val code = o?.opt("code")
            if (code is Number && code.toInt() != 0 && code.toInt() != 200) {
                throw ApiException(errMsg(parsed) ?: "错误码 $code", code.toInt(), body)
            }
            parsed to body
        }
    }

    private fun errMsg(p: Any?): String? {
        val o = p as? JSONObject ?: return null
        o.opt("detail")?.let { d ->
            if (d is String) return d
            if (d is org.json.JSONArray && d.length() > 0) return (d.opt(0) as? JSONObject)?.optString("msg") ?: d.toString()
        }
        return Json.str(o, "msg", "message", "error")
    }

    private fun url(path: String, q: Map<String, String?> = emptyMap()): String {
        val b = (base() + path).toHttpUrlOrNull()?.newBuilder() ?: throw ApiException("服务器地址不正确")
        q.forEach { (k, v) -> if (!v.isNullOrBlank()) b.addQueryParameter(k, v) }
        return b.build().toString()
    }

    private suspend fun get(path: String, q: Map<String, String?> = emptyMap()) =
        call(Request.Builder().url(url(path, q)).get().build())

    // ---------- 登录 ----------
    suspend fun login(server: String, username: String, password: String): LoginResult {
        store.server = normalize(server)
        store.logout()
        val form = FormBody.Builder().add("username", username).add("password", password).build()
        val (p, _) = call(Request.Builder().url(url("/api/v1/users/login")).post(form).build())
        return handleToken(p)
    }

    suspend fun login2fa(otpToken: String, code: String, isRecovery: Boolean): LoginResult {
        val f = FormBody.Builder().add("otp_token", otpToken)
        if (isRecovery) f.add("recovery_code", code) else f.add("otp_code", code)
        val (p, _) = call(Request.Builder().url(url("/api/v1/users/login/2fa")).post(f.build()).build())
        return handleToken(p)
    }

    suspend fun loginWithKey(server: String, key: String) {
        store.server = normalize(server)
        store.logout()
        store.apiKey = key.trim()
        // 用片库接口验证一下令牌
        get("/api/v1/articles/emby-library", mapOf("page" to "1", "page_size" to "1"))
    }

    private fun handleToken(p: Any?): LoginResult {
        val root = p as? JSONObject
        val d = Json.unwrap(p) as? JSONObject ?: root
        val token = d?.let { Json.str(it, "access_token", "token", "jwt") } ?: root?.let { Json.str(it, "access_token", "token") }
        if (!token.isNullOrEmpty()) { store.jwt = token; return LoginResult.Ok }
        val otp = d?.let { Json.str(it, "otp_token") } ?: root?.let { Json.str(it, "otp_token") }
        if (!otp.isNullOrEmpty()) return LoginResult.NeedOtp(otp)
        throw ApiException("登录返回里没有找到令牌", raw = root?.toString())
    }

    private fun normalize(s: String): String {
        var x = s.trim().trimEnd('/')
        if (!x.startsWith("http://") && !x.startsWith("https://")) x = "https://$x"
        return x
    }

    // ---------- 片库 ----------
    data class Page(val items: List<MediaItem>, val total: Int?, val raw: String, val listFound: Boolean)

    suspend fun library(
        page: Int, pageSize: Int, sortBy: String, sortOrder: String,
        keyword: String? = null, tag: String? = null, actor: String? = null, year: String? = null, genre: String? = null,
    ): Page {
        val (p, raw) = get(
            "/api/v1/articles/emby-library", mapOf(
                "page" to page.toString(), "page_size" to pageSize.toString(),
                "sort_by" to sortBy, "sort_order" to sortOrder,
                "keyword" to keyword, "tag" to tag, "actor" to actor, "year" to year, "genre" to genre,
            )
        )
        val arr = Json.findList(p)
        val list = mutableListOf<MediaItem>()
        if (arr != null) for (i in 0 until arr.length()) {
            (arr.opt(i) as? JSONObject)?.let { Parse.item(it) }?.let { list += it }
        }
        val total = Json.findInt(p, "total", "TotalRecordCount", "total_count", "count")
        return Page(list, total, raw, arr != null)
    }

    suspend fun detail(id: String): MediaDetail {
        val (p, raw) = get("/api/v1/articles/emby-items/${Uri.encode(id)}/detail")
        return Parse.detail(p, raw, id)
    }

    suspend fun isFavorite(id: String): Boolean? = try {
        val (p, _) = get("/api/v1/articles/emby-items/${Uri.encode(id)}/user-state")
        val o = Json.unwrap(p) as? JSONObject
        when {
            o == null -> null
            o.has("IsFavorite") -> o.optBoolean("IsFavorite")
            o.has("is_favorite") -> o.optBoolean("is_favorite")
            o.has("favorite") -> o.optBoolean("favorite")
            o.optJSONObject("UserData") != null -> o.optJSONObject("UserData")!!.optBoolean("IsFavorite")
            else -> null
        }
    } catch (e: Exception) { null }

    suspend fun setFavorite(id: String, fav: Boolean) {
        val u = url("/api/v1/articles/emby-items/${Uri.encode(id)}/favorite")
        val b = Request.Builder().url(u)
        if (fav) b.post(ByteArray(0).toRequestBody(null)) else b.delete()
        call(b.build())
    }

    companion object {
        @Volatile private var inst: Api? = null
        fun get(ctx: Context): Api = inst ?: synchronized(this) { inst ?: Api(ctx.applicationContext).also { inst = it } }
    }
}

object BuildInfo { const val VERSION = "0.1.0" }
