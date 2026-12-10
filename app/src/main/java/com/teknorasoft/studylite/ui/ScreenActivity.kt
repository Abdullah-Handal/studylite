package com.teknorasoft.studylite.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.teknorasoft.studylite.MainActivity
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.databinding.ActivityScreenBinding

/**
 * Opens any Fragment full screen (style A): big Back and Home buttons, a "where you are" line (crumb), the page name.
 * No manifest change per screen.
 */
class ScreenActivity : AppCompatActivity() {
    companion object {
        fun open(ctx: Context, title: CharSequence, fragment: Class<out Fragment>, args: Bundle = Bundle(), crumb: CharSequence? = null) {
            ctx.startActivity(
                Intent(ctx, ScreenActivity::class.java)
                    .putExtra("title", title.toString())
                    .putExtra("crumb", crumb?.toString())
                    .putExtra("fragment", fragment.name)
                    .putExtra("args", args)
            )
        }

        /** "Home > My courses" style line; the separator is mirrored by RTL text on its own. */
        fun crumb(ctx: Context, vararg parts: CharSequence): String = parts.joinToString(ctx.getString(R.string.crumb_sep))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivityScreenBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.title.text = intent.getStringExtra("title")
        val crumb = intent.getStringExtra("crumb")
        b.crumb.text = crumb
        b.crumb.visibility = if (crumb.isNullOrEmpty()) View.GONE else View.VISIBLE
        b.back.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        b.home.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        if (savedInstanceState == null) {
            val f = supportFragmentManager.fragmentFactory.instantiate(classLoader, intent.getStringExtra("fragment")!!)
            f.arguments = intent.getBundleExtra("args")
            supportFragmentManager.beginTransaction().replace(R.id.container, f).commit()
        }
    }
}
