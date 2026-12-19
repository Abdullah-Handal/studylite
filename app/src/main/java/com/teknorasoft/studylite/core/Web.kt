package com.teknorasoft.studylite.core

import android.webkit.CookieManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * "Web mode": for sites that turned the app service off (enablemobilewebservice = 0, e.g. Al-Aqsa).
 * The app signs in through the site's own login form and calls lib/ajax/service.php, the same calls the
 * site's web pages make. Only functions marked for ajax work there; the rest are rebuilt from ones that do.
 * The session cookie lives in the WebView cookie store, so web pages opened in the app are signed in too.
 */
object Web {
    private val relogin = Mutex()

    /** OkHttp cookie store = the WebView's. Off in app (token) mode, which needs no cookies. */
    object Cookies : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (Session.token != null) return
            runCatching { // throws while the WebView package updates
                val cm = CookieManager.getInstance()
                // OkHttp drops SameSite when printing; WebView/Chrome 51-66 refuse "SameSite=None" cookies anyway
                cookies.forEach { cm.setCookie(url.toString(), it.toString()) }
                cm.flush()
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            if (Session.token != null) return emptyList()
            val all = runCatching { CookieManager.getInstance().getCookie(url.toString()) }.getOrNull() ?: return emptyList()
            return all.split(";").mapNotNull { Cookie.parse(url, it.trim()) }
        }
    }

    class Signed(val userId: Int, val sesskey: String)

    /** Signs in through login/index.php. Throws MoodleException("invalidlogin") on a wrong name or password. */
    fun login(site: String, user: String, pass: String): Signed {
        val form = get("$site/login/index.php")
        val logintoken = Regex("name=\"logintoken\" value=\"([^\"]+)\"").find(form)?.groupValues?.get(1).orEmpty()
        val body = FormBody.Builder().add("username", user).add("password", pass).add("logintoken", logintoken).add("anchor", "").build()
        Api.http.newCall(Request.Builder().url("$site/login/index.php").post(body).build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpStatusException(r.code)
            val page = r.body?.string().orEmpty()
            if (r.request.url.encodedPath.endsWith("/login/index.php")) {
                throw MoodleException(if ("loginerrormessage" in page) "" else "login form", if ("loginerrormessage" in page) "invalidlogin" else "weblogin")
            }
            return parse(page) ?: throw MoodleException("no session after sign-in: " + r.request.url.encodedPath, "weblogin")
        }
    }

    /** sesskey and user id from a signed-in page (M.cfg). Null when the page is not signed in. */
    fun parse(page: String): Signed? {
        val key = Regex("\"sesskey\":\"([^\"]+)\"").find(page)?.groupValues?.get(1) ?: return null
        val uid = Regex("\"userId\":(\\d+)").find(page)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (uid > 1) Signed(uid, key) else null // 1 = guest
    }

    /** One call through the ajax service, as the text Api.call caches. Signs in again once when the session ended. */
    suspend fun call(fn: String, params: Map<String, Any?>): String {
        val used = Session.sesskey
        return try {
            Shapes.convert(fn, ajax(fn, params))
        } catch (e: MoodleException) {
            if (e.code != "servicerequireslogin" && e.code != "invalidsesskey") throw e
            signInAgain(used)
            Shapes.convert(fn, ajax(fn, params))
        }
    }

    /** The saved password signs in again (the site allows one session: the student's browser may have taken it). */
    private suspend fun signInAgain(used: String?) = relogin.withLock {
        if (Session.sesskey != used) return@withLock // another call already did it
        val pass = Secret.open(Session.secret) ?: throw MoodleException("session ended", "invalidtoken")
        val s = try {
            login(Session.site, Session.webUser, pass)
        } catch (e: MoodleException) {
            throw MoodleException(e.message ?: "", "invalidtoken") // password changed: the student signs in again
        }
        if (s.userId != Session.userId) throw MoodleException("other user", "invalidtoken")
        Session.sesskey = s.sesskey
    }

    private fun ajax(fn: String, params: Map<String, Any?>): Any {
        val method = Shapes.method(fn)
        val req = JSONArray().put(JSONObject().put("index", 0).put("methodname", method).put("args", Shapes.args(fn, params)))
        val url = "${Session.site}/lib/ajax/service.php?sesskey=${Session.sesskey}&info=$method"
        val text = Api.http.newCall(Request.Builder().url(url).post(req.toString().toRequestBody("application/json".toMediaType())).build())
            .execute().use { r -> if (!r.isSuccessful) throw HttpStatusException(r.code); r.body?.string().orEmpty() }
        val t = text.trim()
        if (t.startsWith("{")) { // whole-request failure: {"error": "...", "errorcode": "..."}
            val o = JSONObject(t)
            throw MoodleException(o.optString("error", "error"), o.optString("errorcode"))
        }
        val first = JSONArray(t).getJSONObject(0)
        if (first.optBoolean("error")) {
            val ex = first.optJSONObject("exception")
            throw MoodleException(ex?.optString("message") ?: "error", ex?.optString("errorcode"))
        }
        return first.opt("data") ?: JSONObject.NULL
    }

    private fun get(url: String): String =
        Api.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpStatusException(r.code)
            r.body?.string() ?: throw IOException("empty")
        }

    /** The app's function names and reply shapes, rebuilt from ajax-enabled functions. Pure, unit-tested. */
    object Shapes {
        /** App-side name for one section's texts (web mode only): params courseid, sectionid. */
        const val SECTION_NOTES = "studylite_section_notes"

        fun method(fn: String) = when (fn) {
            "core_enrol_get_users_courses" -> "core_course_get_enrolled_courses_by_timeline_classification"
            "core_course_get_contents" -> "core_courseformat_get_state"
            SECTION_NOTES -> "core_get_fragment"
            else -> fn
        }

        fun args(fn: String, params: Map<String, Any?>): JSONObject = when (fn) {
            "core_enrol_get_users_courses" -> JSONObject().put("classification", "allincludinghidden").put("limit", 0).put("offset", 0)
                .put("sort", "ul.timeaccess desc")
            "core_course_get_contents" -> JSONObject().put("courseid", params["courseid"])
            // the section as the course page draws it; the callback checks the student may see it, the context only has to exist
            SECTION_NOTES -> JSONObject().put("component", "core_courseformat").put("callback", "section").put("contextid", 1)
                .put("args", JSONArray().put(JSONObject().put("name", "id").put("value", "${params["sectionid"]}"))
                    .put(JSONObject().put("name", "courseid").put("value", "${params["courseid"]}")))
            else -> JSONObject(params)
        }

        fun convert(fn: String, data: Any): String = when (fn) {
            "core_enrol_get_users_courses" -> ((data as JSONObject).optJSONArray("courses") ?: JSONArray()).toString()
            "core_course_get_contents" -> contents(JSONObject(data as String)).toString() // the state comes as a JSON string
            SECTION_NOTES -> notes((data as JSONObject).optString("html")).toString() // ~20 KB of HTML in, only the texts kept
            else -> data.toString()
        }

        /** core_courseformat_get_state -> core_course_get_contents: sections with modules (id, modname, name, url...). */
        fun contents(state: JSONObject): JSONArray {
            val cms = HashMap<String, JSONObject>()
            state.optJSONArray("cm")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { cms[it.optString("id")] = it } }
            val sections = state.optJSONArray("section") ?: JSONArray()
            val out = (0 until sections.length()).map { sections.getJSONObject(it) }.sortedBy { it.optInt("number") }.map { s ->
                val mods = JSONArray()
                s.optJSONArray("cmlist")?.let { ids ->
                    for (i in 0 until ids.length()) {
                        val cm = cms[ids.optString(i)] ?: continue
                        val mod = cm.optString("module")
                        mods.put(JSONObject().put("id", cm.optString("id").toIntOrNull() ?: 0).put("modname", mod)
                            .put("name", cm.optString("name")).put("url", cm.optString("url"))
                            .put("uservisible", cm.optBoolean("uservisible", true))
                            .apply { if (mod == "label") put("description", cm.optString("name")) })
                    }
                }
                JSONObject().put("id", s.optString("id").toIntOrNull() ?: 0).put("section", s.optInt("number"))
                    .put("name", s.optString("title")).put("summary", "").put("hassummary", s.optBoolean("hassummary"))
                    .put("uservisible", s.optBoolean("visible", true))
                    .put("modules", mods)
            }
            return JSONArray(out)
        }

        /**
         * One section's HTML (core_get_fragment) -> {"summary": html, "items": {cmid: html}}: the section's text and the
         * text the teacher shows under each item (a label's whole note, an activity's description).
         */
        fun notes(html: String): JSONObject {
            val starts = Regex("data-for=\"cmitem\"[^>]*?data-id=\"(\\d+)\"").findAll(html).toList()
            val first = starts.firstOrNull()?.range?.first ?: html.length
            val items = JSONObject()
            starts.forEachIndexed { k, m ->
                val end = starts.getOrNull(k + 1)?.range?.first ?: html.length
                val a = html.indexOf("activity-altcontent", m.range.first)
                if (a in 0 until end) inner(html, a)?.trim()?.takeIf { it.isNotEmpty() }?.let { items.put(m.groupValues[1], it) }
            }
            val si = html.indexOf("class=\"summarytext\"")
            val summary = if (si in 0 until first) inner(html, si)?.trim().orEmpty() else ""
            return JSONObject().put("summary", summary).put("items", items)
        }

        /** The inside of the div whose opening tag holds position from; null when it never closes. */
        private fun inner(html: String, from: Int): String? {
            val start = html.indexOf('>', from).takeIf { it >= 0 }?.plus(1) ?: return null
            var depth = 1
            for (m in Regex("<(/?)div[\\s>]").findAll(html, start)) {
                depth += if (m.groupValues[1].isEmpty()) 1 else -1
                if (depth == 0) return html.substring(start, m.range.first)
            }
            return null
        }
    }
}
