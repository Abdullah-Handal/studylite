package com.teknorasoft.studylite.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Api
import com.teknorasoft.studylite.core.Links
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.databinding.FragmentWebBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

/** Shows a Moodle page that has no native screen (quiz, H5P, SCORM...), signed in through Moodle autologin. */
class WebFragment : Fragment() {
    companion object {
        fun args(url: String) = bundleOf("url" to url)
        private const val AUTOLOGIN_GAP_MS = 6 * 60 * 1000L
    }

    private var web: WebView? = null
    private var b: FragmentWebBinding? = null
    private var shown = false // the first page has been drawn; later pages keep the old one up while they load
    private var failed = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentWebBinding.inflate(inflater, container, false).also { this.b = it }
        b.loading.loadingTitle.setText(R.string.loading_page)
        b.loading.loadingBar.isIndeterminate = true
        b.loading.loadingCancel.setOnClickListener { requireActivity().finish() }
        b.retry.setOnClickListener { start() }
        val w = b.web
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.userAgentString = w.settings.userAgentString + " MoodleMobile" // see Api.USER_AGENT
        w.settings.builtInZoomControls = true
        w.settings.displayZoomControls = false
        w.webViewClient = object : WebViewClient() {
            // API 24+; a frame inside the page (video, H5P) may load other sites in place
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.isForMainFrame && leave(request.url.toString())

            @Deprecated("Deprecated in Java") // the only form on API 21-23
            override fun shouldOverrideUrlLoading(view: WebView, url: String) = leave(url)

            override fun onPageCommitVisible(view: WebView, url: String) = drawn() // API 23+: the first paint
            override fun onPageFinished(view: WebView, url: String) = drawn() // API 21-22, and a backstop

            @Deprecated("Deprecated in Java") // the only form on API 21-22; on 23+ WebView calls it for the main frame only
            override fun onReceivedError(view: WebView, errorCode: Int, description: String?, failingUrl: String?) {
                if (!shown) showFailed() // a link inside the page failed: WebView shows its own error page there
            }

            // a crashed or killed page renderer would otherwise close the whole app (it is shared with every web view)
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                activity?.finish()
                return true
            }
        }
        w.setDownloadListener { url, agent, disposition, mime, _ ->
            Links.download(requireContext(), url, agent, disposition, mime)
            closeIfEmpty()
        }
        web = w
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val v = web
                if (v != null && v.canGoBack()) v.goBack() else { isEnabled = false; requireActivity().onBackPressedDispatcher.onBackPressed() }
            }
        })
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) = start()

    /** Signs in, then loads the page behind the loading screen; again from "Try again". */
    private fun start() {
        val url = requireArguments().getString("url") ?: return
        shown = false
        failed = false
        b?.let { it.error.visibility = View.GONE; it.loading.root.visibility = View.VISIBLE }
        viewLifecycleOwner.lifecycleScope.launch {
            if (signIn(url)) web?.loadUrl(url) else showFailed()
        }
    }

    /** Another site or app: opens there, not here. */
    private fun leave(url: String): Boolean {
        if (!Links.leaves(url, Session.site, requireArguments().getString("url").orEmpty())) return false
        Links.openOutside(requireContext(), url)
        closeIfEmpty()
        return true
    }

    /** The item itself was a link or a file: no page will ever be drawn, so do not leave the loading screen up. */
    private fun closeIfEmpty() {
        if (!shown) activity?.finish()
    }

    private fun showFailed() {
        failed = true
        b?.let { it.loading.root.visibility = View.GONE; it.error.visibility = View.VISIBLE }
    }

    private fun drawn() {
        if (failed || shown) return
        shown = true
        b?.loading?.root?.visibility = View.GONE
    }

    override fun onDestroyView() {
        web?.destroy()
        web = null
        b = null
        super.onDestroyView()
    }

    /**
     * Signs the web view in through Moodle autologin. The app follows the autologin link itself and copies the
     * session cookie into the web view without "SameSite=None": WebView/Chrome 51-66 (old phones) drop such cookies.
     * Moodle allows one autologin every 6 minutes; in between, the cookie from the last one is still there.
     */
    private suspend fun signIn(url: String): Boolean {
        // web mode: the cookie is already in the web view; this call signs in again if the session ended.
        // Unreachable site: the page would only open on the site's login form (the session may be gone), so stop here.
        if (Session.web) return try {
            Api.call("core_session_time_remaining", cache = false); true
        } catch (e: CancellationException) { throw e } catch (e: IOException) { false } catch (e: Exception) { true }
        val pt = Session.privateToken ?: return true
        if (System.currentTimeMillis() - Session.lastAutologin < AUTOLOGIN_GAP_MS) return true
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
        return true
    }
}
