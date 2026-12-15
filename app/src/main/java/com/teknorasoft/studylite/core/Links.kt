package com.teknorasoft.studylite.core

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.widget.Toast
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.ui.ScreenActivity
import com.teknorasoft.studylite.ui.WebFragment
import java.net.URISyntaxException

/** Where a tapped link goes: the school's own pages stay in the app (signed in), everything else leaves it. */
object Links {
    private val HOST = Regex("^https?://(?:[^/?#]*@)?([^/?#:]+)", RegexOption.IGNORE_CASE)
    private val SCHEME = Regex("^([a-z][a-z0-9+.-]*):", RegexOption.IGNORE_CASE)
    private val PAGE_SCHEMES = setOf("about", "data", "blob", "javascript", "file", "content")

    private fun host(url: String) = HOST.find(url)?.groupValues?.get(1)?.lowercase()

    /** True for another website or an app link (whatsapp:, intent:, tel:...). own = addresses whose host is the school's. */
    fun leaves(url: String, vararg own: String): Boolean {
        val scheme = SCHEME.find(url)?.groupValues?.get(1)?.lowercase() ?: return false
        return if (scheme == "http" || scheme == "https") own.none { host(it) == host(url) } else scheme !in PAGE_SCHEMES
    }

    /** A link in the app's own text. */
    fun open(ctx: Context, url: String, title: CharSequence, crumb: CharSequence? = null) {
        if (leaves(url, Session.site)) return openOutside(ctx, url)
        // the app service's file address wants a token; the same address without it takes the web sign-in
        val page = url.replace("/webservice/pluginfile.php/", "/pluginfile.php/")
        ScreenActivity.open(ctx, title, WebFragment::class.java, WebFragment.args(page), crumb)
    }

    /** Opens the link in the phone's app for it, or the browser. */
    fun openOutside(ctx: Context, url: String) {
        var fallback: String? = null
        try {
            val i = if (!url.startsWith("intent:", true)) Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme())
            else Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                // a web page wrote this intent: it may only reach what a browser could open
                fallback = getStringExtra("browser_fallback_url")?.takeIf { host(it) != null }
                component = null
                selector = null
                flags = 0
            }
            return ctx.startActivity(i.addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
        } catch (e: URISyntaxException) {
        } catch (e: SecurityException) {
        }
        fallback?.let { return openOutside(ctx, it) }
        Toast.makeText(ctx, R.string.link_no_app, Toast.LENGTH_LONG).show()
    }

    /** Downloads a file a school page offered, with the page's sign-in (the browser is not signed in). */
    fun download(ctx: Context, url: String, userAgent: String?, disposition: String?, mime: String?) {
        val name = URLUtil.guessFileName(url, disposition, mime)
        try {
            val r = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setMimeType(mime)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, name) // needs no permission
            CookieManager.getInstance().getCookie(url)?.let { r.addRequestHeader("Cookie", it) }
            userAgent?.let { r.addRequestHeader("User-Agent", it) }
            if (Session.wifiOnly) r.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI)
            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
            Toast.makeText(ctx, ctx.getString(R.string.link_downloading, name), Toast.LENGTH_LONG).show()
        } catch (e: Exception) { // blob:/data: address, the download app disabled, no shared storage
            Toast.makeText(ctx, R.string.link_download_failed, Toast.LENGTH_LONG).show()
        }
    }
}
