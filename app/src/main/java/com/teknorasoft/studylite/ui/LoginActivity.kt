package com.teknorasoft.studylite.ui

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.teknorasoft.studylite.BuildConfig
import com.teknorasoft.studylite.MainActivity
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Api
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.core.HttpStatusException
import com.teknorasoft.studylite.core.MoodleException
import com.teknorasoft.studylite.core.UpdateRequiredException
import com.teknorasoft.studylite.core.Secret
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.core.Sites
import com.teknorasoft.studylite.databinding.ActivityLoginBinding
import kotlinx.coroutines.launch
import org.json.JSONException
import java.io.IOException

/** Step 1: pick your university from a list (no address to type). Step 2: username and password. */
class LoginActivity : AppCompatActivity() {
    private lateinit var b: ActivityLoginBinding
    private var site = ""
    private var busy = false
    /** The site turned the app service off: sign in through its web login (Web.kt). */
    private var webMode = false
    private var siteName = ""
    private val backToSites = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = showSites()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(b.root)
        onBackPressedDispatcher.addCallback(this, backToSites)

        val en = getString(R.string.lang) == "en"
        val list = Sites.gaza + if (BuildConfig.DEBUG) Sites.demos else emptyList()
        val adapter = RowAdapter()
        adapter.rows = list.mapIndexed { i, s ->
            val name = if (en) s.nameEn else s.nameAr
            Row(
                name,
                subtitle = Fmt.ltr(Fmt.host(s.url)),
                meta = if (s in Sites.demos) getString(R.string.login_demo) else null,
                badge = Fmt.initials(name),
                logo = s.logo,
                badgeColor = Brand.tile(i),
                onClick = { pick(s.url) },
            )
        } + Row(getString(R.string.login_other), getString(R.string.login_other_sub), badge = "+", onClick = ::askOther)
        b.sites.layoutManager = LinearLayoutManager(this)
        b.sites.adapter = adapter

        b.login.setOnClickListener { login() }
        b.pass.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { login(); true } else false }
        b.changeSite.setOnClickListener { showSites() }

        savedInstanceState?.getString("site")?.takeIf { it.isNotEmpty() }?.let {
            showForm(it, savedInstanceState.getString("name") ?: Fmt.host(it))
        }
        // expired sign-in (Session.expire keeps the site): straight to that site's form
        if (savedInstanceState == null && Session.site.isNotEmpty()) {
            showForm(Session.site, Session.siteName.ifEmpty { Fmt.host(Session.site) })
            say(getString(R.string.login_again))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (b.form.visibility == View.VISIBLE) {
            outState.putString("site", site)
            outState.putString("name", b.siteName.text.toString())
        }
    }

    private fun askOther() {
        val input = TextInputEditText(this).apply {
            hint = getString(R.string.login_other_hint)
            inputType = InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT
            textDirection = View.TEXT_DIRECTION_LTR
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.login_other)
            .setView(box)
            .setPositiveButton(R.string.login_go) { _, _ ->
                val t = input.text?.toString().orEmpty()
                if (t.isNotBlank()) pick(Sites.normalize(t))
            }
            .setNegativeButton(R.string.login_cancel, null)
            .show()
    }

    /** Checks the site without an account: is it Moodle, and can it sign in inside the app? */
    private fun pick(url: String) {
        if (busy) return
        setBusy(true)
        lifecycleScope.launch {
            try {
                val cfg = Api.publicConfig(url)
                webMode = cfg.optInt("enablemobilewebservice", 1) == 0
                siteName = Fmt.html(cfg.optString("sitename")).ifEmpty { Fmt.host(url) }
                if (!webMode && cfg.optInt("typeoflogin", 1) != 1) say(getString(R.string.login_browser_soon))
                else showForm(url, siteName)
            } catch (e: Exception) {
                say(errorText(e))
            } finally {
                setBusy(false)
            }
        }
    }

    private fun login() {
        if (busy) return
        val user = b.user.text?.toString()?.trim().orEmpty()
        val pass = b.pass.text?.toString().orEmpty()
        if (user.isEmpty() || pass.isEmpty()) return say(getString(R.string.login_empty))
        setBusy(true)
        val oldSite = Session.site
        val oldUser = Session.userId
        lifecycleScope.launch {
            try {
                var uid = 0
                if (!webMode) {
                    try {
                        val (token, privateToken) = Api.login(site, user, pass)
                        Session.site = site
                        Session.token = token
                        Session.privateToken = privateToken
                        val info = Api.call("core_webservice_get_site_info", cache = false).obj
                        uid = info.getInt("userid")
                        Session.siteName = Fmt.html(info.optString("sitename"))
                        Session.fullName = info.optString("fullname")
                    } catch (e: MoodleException) {
                        // the site turned the app service off (also reached from "sign in again", which skips pick())
                        if (e.code != "enablewsdescription") throw e
                        webMode = true
                    }
                }
                if (webMode) {
                    val signed = Api.webLogin(site, user, pass)
                    uid = signed.userId
                    Session.site = site
                    Session.web = true
                    Session.sesskey = signed.sesskey
                    Session.webUser = user
                    Session.secret = Secret.seal(pass)
                    Session.siteName = siteName.ifEmpty { Session.siteName }.ifEmpty { Fmt.host(site) }
                    Session.fullName = runCatching {
                        Api.call("core_user_get_users_by_field", mapOf("field" to "id", "values" to listOf(uid)), cache = false)
                            .arr.getJSONObject(0).optString("fullname")
                    }.getOrDefault("")
                }
                // kept files belong to the expired user; someone else signing in must not see them
                if (oldSite.isNotEmpty() && (oldSite != site || oldUser != uid)) Session.wipeFiles(cookies = !webMode) // web mode: the cookie is the new sign-in
                Session.userId = uid
                b.pass.text = null
                startActivity(Intent(this@LoginActivity, MainActivity::class.java))
                finish()
            } catch (e: Exception) {
                // never leave a half login (token without a user); an expired user's files stay
                if (oldSite.isEmpty()) Session.logout() else { Session.expire(); Session.site = oldSite }
                say(errorText(e))
            } finally {
                setBusy(false)
            }
        }
    }

    private fun errorText(e: Exception): String = when {
        e is MoodleException && e.code == "invalidlogin" -> getString(R.string.login_wrong)
        e is MoodleException && e.code == "servicenotavailable" -> getString(R.string.login_app_off)
        e is MoodleException -> getString(R.string.error_server, e.message)
        e is HttpStatusException || e is JSONException -> getString(R.string.login_not_moodle)
        e is UpdateRequiredException -> getString(R.string.update_required_short)
        e is IOException -> getString(R.string.error_no_connection)
        else -> throw e
    }

    private fun showForm(url: String, name: String) {
        site = url
        // a listed college shows its own name and logo, so the student sees what they picked
        val known = (Sites.gaza + Sites.demos).find { it.url == url }
        b.siteName.text = if (known == null) name else if (getString(R.string.lang) == "en") known.nameEn else known.nameAr
        b.siteLogo.visibility = if (known?.logo != null && known.logo != 0) View.VISIBLE else View.GONE
        if (known != null && known.logo != 0) b.siteLogo.setImageResource(known.logo)
        b.siteHost.text = Fmt.ltr(Fmt.host(url))
        b.sites.visibility = View.GONE
        b.form.visibility = View.VISIBLE
        b.message.visibility = View.GONE
        backToSites.isEnabled = true
        b.user.requestFocus()
    }

    private fun showSites() {
        b.form.visibility = View.GONE
        b.sites.visibility = View.VISIBLE
        b.message.visibility = View.GONE
        backToSites.isEnabled = false
    }

    private fun say(text: String) {
        b.message.text = text
        b.message.visibility = View.VISIBLE
    }

    private fun setBusy(on: Boolean) {
        busy = on
        b.progress.visibility = if (on) View.VISIBLE else View.GONE
        b.login.isEnabled = !on
        if (on) b.message.visibility = View.GONE
    }
}
