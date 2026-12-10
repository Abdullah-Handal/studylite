package com.teknorasoft.studylite

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import androidx.fragment.app.Fragment
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.core.UpdateJob
import com.teknorasoft.studylite.core.UpdateState
import com.teknorasoft.studylite.core.Updater
import com.teknorasoft.studylite.databinding.ActivityMainBinding
import com.teknorasoft.studylite.tabs.HomeFragment
import com.teknorasoft.studylite.tabs.MoreFragment
import com.teknorasoft.studylite.tabs.SoonFragment
import com.teknorasoft.studylite.ui.LoginActivity
import com.teknorasoft.studylite.ui.UpdateActivity
import kotlinx.coroutines.launch

/** 3 big tabs (style B): Home, Messages, Me. Tabs are kept (show/hide) so switching back costs no reload. */
class MainActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_UPDATE = "update"
        private var requiredShown = false // the required-update page shows once per app start; saved courses stay readable
    }

    private lateinit var b: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Session.loggedIn) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.nav.setOnItemSelectedListener { show(it.itemId); true }
        b.nav.setOnItemReselectedListener { } // no reload on a second tap
        // after a restore the fragment manager brings back the tabs and their shown/hidden state
        if (savedInstanceState == null) show(R.id.tab_home)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_UPDATE, false)) openUpdate()
        checkUpdate()
    }

    private fun checkUpdate() {
        if (Build.VERSION.SDK_INT >= 33) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val before = Updater.state
        lifecycleScope.launch {
            val now = Updater.check()
            if (now != before) (supportFragmentManager.findFragmentByTag("tab${R.id.tab_home}") as? HomeFragment)?.load(false)
            if (now == UpdateState.REQUIRED && !requiredShown) openUpdate()
            UpdateJob.notifyIfNew(this@MainActivity)
        }
    }

    /** The Home button of inner pages comes back here (CLEAR_TOP|SINGLE_TOP): land on the Home tab. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::b.isInitialized) b.nav.selectedItemId = R.id.tab_home
        if (intent.getBooleanExtra(EXTRA_UPDATE, false)) openUpdate()
    }

    /** One page at a time: a notification tap counts as the required page's once-per-start showing. */
    private fun openUpdate() {
        requiredShown = true
        UpdateActivity.open(this)
    }

    private fun tab(id: Int): Fragment = when (id) {
        R.id.tab_messages -> SoonFragment().also { it.arguments = bundleOf("title" to getString(R.string.tab_messages)) }
        R.id.tab_me -> MoreFragment()
        else -> HomeFragment()
    }

    private fun show(id: Int) {
        val fm = supportFragmentManager
        val tag = "tab$id"
        val t = fm.beginTransaction()
        fm.fragments.filter { it.tag != tag }.forEach { t.hide(it) }
        val f = fm.findFragmentByTag(tag)
        if (f == null) t.add(R.id.container, tab(id), tag) else t.show(f)
        t.commit()
    }
}
