package com.teknorasoft.studylite.core

import android.content.Context
import android.content.SharedPreferences
import com.teknorasoft.studylite.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

enum class UpdateState { NONE, OPTIONAL, REQUIRED }

class UpdateInfo(
    val code: Int,
    val name: String,
    val min: Int,
    val apk: String,
    val sha256: String,
    val notesAr: String,
    val notesEn: String,
)

/** The newest version (from update.json on the latest GitHub release) cannot be installed: bad file or phone refused. */
class UpdateException(message: String) : IOException(message)

/**
 * New versions are announced by update.json on the latest GitHub release. Checked at most every 20 hours,
 * on app open and by the daily UpdateJob. Any failure keeps the last good answer, so a forced update still
 * shows offline and a captive-portal page never changes anything.
 */
object Updater {
    const val RELEASES_PAGE = "https://github.com/Abdullah-Handal/studylite/releases/latest"
    private const val EVERY_MS = 20 * 3600 * 1000L
    private lateinit var p: SharedPreferences
    private lateinit var dir: File

    fun init(ctx: Context) {
        p = ctx.getSharedPreferences("update", Context.MODE_PRIVATE)
        dir = File(ctx.filesDir, "update")
    }

    /** min above the published version is a typo in the feed: treated as not forced, so nobody is locked out. */
    fun decide(current: Int, latest: Int, min: Int): UpdateState = when {
        latest <= current -> UpdateState.NONE
        min in (current + 1)..latest -> UpdateState.REQUIRED
        else -> UpdateState.OPTIONAL
    }

    fun validSha(s: String) = s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    val info: UpdateInfo? get() = p.getString("feed", null)?.let { runCatching { parse(it) }.getOrNull() }
    val state: UpdateState get() = info?.let { decide(BuildConfig.VERSION_CODE, it.code, it.min) } ?: UpdateState.NONE
    val required get() = state == UpdateState.REQUIRED

    /** Last version the daily job told the user about (one notification per version). */
    var notified: Int
        get() = p.getInt("notified", 0)
        set(v) = p.edit().putInt("notified", v).apply()

    suspend fun check(force: Boolean = false): UpdateState = withContext(Dispatchers.IO) {
        if (!force && System.currentTimeMillis() - p.getLong("checked", 0) < EVERY_MS) return@withContext state
        runCatching {
            Api.http.newCall(Request.Builder().url(BuildConfig.UPDATE_URL).build()).execute().use { r ->
                val text = r.body?.string()?.trim().orEmpty()
                if (r.isSuccessful && text.startsWith("{")) {
                    parse(text) // throws on a bad feed: nothing is saved
                    p.edit().putString("feed", text).putLong("checked", System.currentTimeMillis()).apply()
                }
            }
        }
        state
    }

    private fun parse(text: String): UpdateInfo {
        val o = JSONObject(text)
        val notes = o.optJSONObject("notes")
        val i = UpdateInfo(
            o.getInt("versionCode"), o.getString("versionName"), o.optInt("minVersionCode", 0),
            o.getString("apk"), o.getString("sha256"), notes?.optString("ar").orEmpty(), notes?.optString("en").orEmpty(),
        )
        require(i.code > 0 && i.apk.startsWith("https://") && validSha(i.sha256)) { "bad update.json" }
        return i
    }

    /** The verified APK if it is already fully downloaded. */
    fun ready(i: UpdateInfo): File? = apkFile(i).takeIf { it.exists() && sha256(it).equals(i.sha256, true) }

    private fun apkFile(i: UpdateInfo) = File(dir, "StudyLite-${i.code}.apk")

    /** Downloads the APK, resuming a cut download, then checks its SHA-256. onProgress(done, total) runs on IO. */
    suspend fun download(i: UpdateInfo, onProgress: (Long, Long) -> Unit): File = withContext(Dispatchers.IO) {
        ready(i)?.let { return@withContext it }
        dir.mkdirs()
        dir.listFiles()?.filter { it.name != apkFile(i).name }?.forEach { it.delete() } // older versions
        val f = apkFile(i)
        var wait = 2000L
        for (attempt in 1..4) {
            try {
                if (f.exists() && f.length() > 0 && sha256(f).equals(i.sha256, true)) break
                fetch(i.apk, f, onProgress)
                break
            } catch (e: IOException) {
                if (attempt == 4) throw e
                delay(wait); wait *= 2
            }
        }
        if (!sha256(f).equals(i.sha256, true)) {
            f.delete()
            throw UpdateException("checksum")
        }
        f
    }

    private fun fetch(url: String, f: File, onProgress: (Long, Long) -> Unit) {
        val have = if (f.exists()) f.length() else 0L
        val req = Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        Api.http.newCall(req).execute().use { r ->
            if (r.code == 416) { f.delete(); throw IOException("restart") } // partial file is already full length but bad
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val resumed = r.code == 206
            val body = r.body ?: throw IOException("empty")
            val total = (if (resumed) have else 0L) + body.contentLength()
            var done = if (resumed) have else 0L
            FileOutputStream(f, resumed).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val buf = ByteArray(64 * 1024); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
