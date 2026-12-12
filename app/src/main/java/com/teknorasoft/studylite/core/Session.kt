package com.teknorasoft.studylite.core

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import java.io.File

/** The logged-in site and user, kept in private prefs (allowBackup is off). */
object Session {
    private lateinit var p: SharedPreferences
    private lateinit var app: Context

    fun init(ctx: Context) {
        app = ctx.applicationContext
        p = ctx.getSharedPreferences("session", Context.MODE_PRIVATE)
    }

    var site: String
        get() = p.getString("site", "") ?: ""
        set(v) = p.edit().putString("site", v).apply()
    var token: String?
        get() = p.getString("token", null)
        set(v) = p.edit().putString("token", v).apply()
    var privateToken: String?
        get() = p.getString("privatetoken", null)
        set(v) = p.edit().putString("privatetoken", v).apply()
    var userId: Int
        get() = p.getInt("userid", 0)
        set(v) = p.edit().putInt("userid", v).apply()
    var siteName: String
        get() = p.getString("sitename", "") ?: ""
        set(v) = p.edit().putString("sitename", v).apply()
    var fullName: String
        get() = p.getString("fullname", "") ?: ""
        set(v) = p.edit().putString("fullname", v).apply()
    /** School color from the site, 0 = none (use orange). */
    var brandColor: Int
        get() = p.getInt("brand", 0)
        set(v) = p.edit().putInt("brand", v).apply()
    var wifiOnly: Boolean
        get() = p.getBoolean("wifionly", false)
        set(v) = p.edit().putBoolean("wifionly", v).apply()
    var bytesUsed: Long
        get() = p.getLong("bytes", 0)
        set(v) = p.edit().putLong("bytes", v).apply()
    /** Web mode (Web.kt): the site turned the app service off; signed in through its login page. */
    var web: Boolean
        get() = p.getBoolean("web", false)
        set(v) = p.edit().putBoolean("web", v).apply()
    var sesskey: String?
        get() = p.getString("sesskey", null)
        set(v) = p.edit().putString("sesskey", v).apply()
    var webUser: String
        get() = p.getString("webuser", "") ?: ""
        set(v) = p.edit().putString("webuser", v).apply()
    /** Web-mode password sealed by Secret (Android Keystore); null on Android 5. */
    var secret: String?
        get() = p.getString("secret", null)
        set(v) = p.edit().putString("secret", v).apply()
    /** Moodle allows one autologin every 6 minutes. */
    var lastAutologin: Long
        get() = p.getLong("autologin", 0)
        set(v) = p.edit().putLong("autologin", v).apply()

    val loggedIn get() = (token != null || web) && site.isNotEmpty()

    /** Phones are shared: the next user must not see this user's saved pages, files or web sign-in. */
    fun logout() {
        val wifi = wifiOnly
        val bytes = bytesUsed
        p.edit().clear().apply()
        wifiOnly = wifi
        bytesUsed = bytes
        wipeFiles()
    }

    /** Site said the token is no longer valid (password changed, school reset sign-ins): sign in again,
     *  keep site, user and saved copies. A different person signing in next gets wipeFiles() at login. */
    fun expire() {
        p.edit().remove("token").remove("privatetoken").remove("web").remove("sesskey").remove("secret").apply()
        clearCookies()
    }

    fun wipeFiles(cookies: Boolean = true) {
        File(app.filesDir, "api").listFiles()?.forEach { it.delete() }
        File(app.filesDir, "downloads").deleteRecursively()
        if (cookies) clearCookies()
    }

    private fun clearCookies() {
        runCatching { CookieManager.getInstance().removeAllCookies(null) } // throws while the WebView package updates
    }
}
