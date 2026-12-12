package com.teknorasoft.studylite.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.teknorasoft.studylite.core.Api
import com.teknorasoft.studylite.core.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.URLEncoder

/** Shows a Moodle page that has no native screen (quiz, H5P, SCORM...), signed in through Moodle autologin. */
class WebFragment : Fragment() {
    companion object {
        fun args(url: String) = bundleOf("url" to url)
        private const val AUTOLOGIN_GAP_MS = 6 * 60 * 1000L
    }

    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val w = WebView(requireContext())
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.userAgentString = w.settings.userAgentString + " MoodleMobile" // see Api.USER_AGENT
        w.settings.builtInZoomControls = true
        w.settings.displayZoomControls = false
        w.webViewClient = WebViewClient()
        w.setDownloadListener { url, _, _, _, _ ->
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
        web = w
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val v = web
                if (v != null && v.canGoBack()) v.goBack() else { isEnabled = false; requireActivity().onBackPressedDispatcher.onBackPressed() }
            }
        })
        return w
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val url = requireArguments().getString("url") ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            signIn(url)
            web?.loadUrl(url)
        }
    }

    override fun onDestroyView() {
        web?.destroy()
        web = null
        super.onDestroyView()
    }

    /**
     * Signs the web view in through Moodle autologin. The app follows the autologin link itself and copies the
     * session cookie into the web view without "SameSite=None": WebView/Chrome 51-66 (old phones) drop such cookies.
     * Moodle allows one autologin every 6 minutes; in between, the cookie from the last one is still there.
     */
    private suspend fun signIn(url: String) {
        // web mode: the cookie is already in the web view; this call signs in again if the session ended
        if (Session.web) return runCatching { Api.call("core_session_time_remaining", cache = false) }.let { }
        val pt = Session.privateToken ?: return
        if (System.currentTimeMillis() - Session.lastAutologin < AUTOLOGIN_GAP_MS) return
        runCatching {
            val o = Api.call("tool_mobile_get_autologin_key", mapOf("privatetoken" to pt), cache = false).obj
            Session.lastAutologin = System.currentTimeMillis()
            val link = o.getString("autologinurl") + "?userid=" + Session.userId + "&key=" + o.getString("key") +
                "&urltogo=" + URLEncoder.encode(url, "UTF-8")
            val noRedirects = Api.http.newBuilder().followRedirects(false).followSslRedirects(false).build()
            val cookies = withContext(Dispatchers.IO) {
                noRedirects.newCall(Request.Builder().url(link).build()).execute().use { it.headers("Set-Cookie") }
            }
            val cm = CookieManager.getInstance()
            cookies.forEach { cm.setCookie(Session.site, it.replace(Regex(";\\s*SameSite=None", RegexOption.IGNORE_CASE), "")) }
            cm.flush()
        }
    }
}
