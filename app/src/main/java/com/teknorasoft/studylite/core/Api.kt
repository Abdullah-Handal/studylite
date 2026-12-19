package com.teknorasoft.studylite.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class MoodleException(message: String, val code: String?) : Exception(message)

/** The server answered with an HTTP error (e.g. 404: no Moodle at this address). */
class HttpStatusException(val status: Int) : IOException("HTTP $status")

/** json is a JSONObject, a JSONArray or JSONObject.NULL. fromCache = served from the saved copy. */
class ApiResult(val json: Any, val fromCache: Boolean, val ageMs: Long, val offline: Boolean) {
    val obj get() = json as JSONObject
    val arr get() = json as JSONArray
}

/**
 * All Moodle web service calls. Weak-network rules: retries with backoff, gzip (OkHttp default),
 * every read saved to disk and served when the network fails.
 */
object Api {
    const val USER_AGENT = "MoodleMobile StudyLite/" + com.teknorasoft.studylite.BuildConfig.VERSION_NAME
    private lateinit var cacheDir: File
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .cookieJar(Web.Cookies) // web mode only
        // Moodle serves app-only calls (autologin key, some settings) only to a "MoodleMobile" user agent
        .addInterceptor { it.proceed(it.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .addNetworkInterceptor { chain ->
            // counts the bytes really received (gzip replies have no length, so contentLength() misses them)
            val r = chain.proceed(chain.request())
            val body = r.body ?: return@addNetworkInterceptor r
            val counted = object : ForwardingSource(body.source()) {
                var n = 0L
                override fun read(sink: Buffer, byteCount: Long) = super.read(sink, byteCount).also { if (it > 0) n += it }
                override fun close() { Session.bytesUsed = Session.bytesUsed + n; n = 0; super.close() }
            }.buffer()
            r.newBuilder().body(counted.asResponseBody(body.contentType(), body.contentLength())).build()
        }
        .build()

    fun init(ctx: Context) {
        cacheDir = File(ctx.filesDir, "api").apply { mkdirs() }
    }

    /** Call a Moodle web service function. Use cache = false for anything that changes data. */
    suspend fun call(
        fn: String,
        params: Map<String, Any?> = emptyMap(),
        refresh: Boolean = false,
        cache: Boolean = true,
        key: String? = null, // stable cache key when params hold times that change (e.g. "from today")
        cachedOnly: Boolean = false, // the saved copy or IOException, no network
    ): ApiResult = withContext(Dispatchers.IO) {
        val pairs = mutableListOf<Pair<String, String>>()
        flatten("", params, pairs)
        val id = key ?: pairs.joinToString("&") { "${it.first}=${it.second}" }
        val file = File(cacheDir, sha1(Session.site + "|" + Session.userId + "|" + fn + "|" + id))
        if (cache && !refresh && file.exists()) {
            return@withContext ApiResult(parse(file.readText()), true, System.currentTimeMillis() - file.lastModified(), false)
        }
        if (cachedOnly) throw IOException("not saved")
        try {
            if (Session.web) {
                if (Updater.required) throw UpdateRequiredException()
                val text = Web.call(fn, params)
                if (cache) file.writeText(text)
                return@withContext ApiResult(parse(text), false, 0, false)
            }
            val body = FormBody.Builder().apply {
                add("wstoken", Session.token ?: "")
                add("wsfunction", fn)
                add("moodlewsrestformat", "json")
                pairs.forEach { add(it.first, it.second) }
            }.build()
            // calls that change data (cache = false) are sent once: a retry could submit twice
            val text = post("${Session.site}/webservice/rest/server.php?moodlewsrestformat=json&wsfunction=$fn", body, if (cache) 3 else 1)
            val json = parse(text)
            if (cache) file.writeText(text)
            ApiResult(json, false, 0, false)
        } catch (e: IOException) {
            if (cache && file.exists()) ApiResult(parse(file.readText()), true, System.currentTimeMillis() - file.lastModified(), true)
            else throw e
        }
    }

    /** Web-mode sign-in (Web.login) off the main thread. */
    suspend fun webLogin(site: String, username: String, password: String) = withContext(Dispatchers.IO) { Web.login(site, username, password) }

    /** Username/password login (login type 1). Returns token and private token. */
    suspend fun login(site: String, username: String, password: String): Pair<String, String?> = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("username", username).add("password", password).add("service", "moodle_mobile_app").build()
        val o = JSONObject(post("$site/login/token.php", body))
        if (o.has("token")) o.getString("token") to o.optString("privatetoken").ifEmpty { null }
        else throw MoodleException(o.optString("error", "Login failed"), o.optString("errorcode"))
    }

    /** Public site settings, no account needed: sitename, typeoflogin (1 app, 2 browser, 3 embedded), launchurl. */
    suspend fun publicConfig(site: String): JSONObject = withContext(Dispatchers.IO) {
        val req = """[{"index":0,"methodname":"tool_mobile_get_public_config","args":{}}]"""
        val text = post("$site/lib/ajax/service-nologin.php", req.toRequestBody("application/json".toMediaType()))
        val first = JSONArray(text).getJSONObject(0)
        if (first.optBoolean("error")) {
            val ex = first.optJSONObject("exception")
            throw MoodleException(ex?.optString("message") ?: "error", ex?.optString("errorcode"))
        }
        first.getJSONObject("data")
    }

    /** Adds the token to a pluginfile URL so files download without a browser session. */
    fun fileUrl(url: String): String {
        if (Session.web) return url // the session cookie signs it
        val u = url.replace("/pluginfile.php/", "/webservice/pluginfile.php/")
        return u + (if ('?' in u) "&" else "?") + "token=" + (Session.token ?: "")
    }

    private suspend fun post(url: String, body: RequestBody, tries: Int = 3): String {
        if (Updater.required) throw UpdateRequiredException()
        var wait = 1000L
        repeat(tries) { attempt ->
            try {
                http.newCall(Request.Builder().url(url).post(body).build()).execute().use { r ->
                    if (!r.isSuccessful) throw HttpStatusException(r.code)
                    return r.body?.string() ?: ""
                }
            } catch (e: IOException) {
                if (attempt == tries - 1) throw e
                delay(wait); wait *= 3
            }
        }
        throw IOException("unreachable")
    }

    private fun parse(text: String): Any {
        val t = text.trim()
        val json: Any = when {
            t.startsWith("[") -> JSONArray(t)
            t.startsWith("{") -> JSONObject(t)
            else -> JSONObject.NULL
        }
        if (json is JSONObject && json.has("exception")) {
            throw MoodleException(json.optString("message", "error"), json.optString("errorcode"))
        }
        return json
    }

    /** Moodle REST array syntax: courseids[0]=1, options[0][name]=x. */
    private fun flatten(prefix: String, v: Any?, out: MutableList<Pair<String, String>>) {
        when (v) {
            null -> Unit
            is Map<*, *> -> v.forEach { (k, x) -> flatten(if (prefix.isEmpty()) "$k" else "$prefix[$k]", x, out) }
            is List<*> -> v.forEachIndexed { i, x -> flatten("$prefix[$i]", x, out) }
            is Boolean -> out += prefix to (if (v) "1" else "0")
            else -> out += prefix to v.toString()
        }
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
