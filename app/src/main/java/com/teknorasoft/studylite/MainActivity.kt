package com.teknorasoft.studylite

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.databinding.ActivityMainBinding
import com.teknorasoft.studylite.tabs.HomeFragment
import com.teknorasoft.studylite.tabs.MoreFragment
import com.teknorasoft.studylite.tabs.SoonFragment
import com.teknorasoft.studylite.ui.LoginActivity

/** 3 big tabs (style B): Home, Messages, Me. Tabs are kept (show/hide) so switching back costs no reload. */
class MainActivity : AppCompatActivity() {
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
    }

    /** The Home button of inner pages comes back here (CLEAR_TOP|SINGLE_TOP): land on the Home tab. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::b.isInitialized) b.nav.selectedItemId = R.id.tab_home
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
