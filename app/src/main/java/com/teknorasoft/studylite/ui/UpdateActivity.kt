package com.teknorasoft.studylite.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.teknorasoft.studylite.BuildConfig
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Files
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.core.UpdateException
import com.teknorasoft.studylite.core.UpdateState
import com.teknorasoft.studylite.core.Updater
import com.teknorasoft.studylite.databinding.ActivityUpdateBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * New version page: logo, "Update StudyLite", old -> new version and size, what's new, Back, and a Download button.
 * While downloading a big circle (%, MB done of total, speed) takes the place of what's new; at the end Android's
 * install screen opens by itself. Never sends the user to a website.
 * Cancel or Back keeps the part already downloaded; the next Download continues from there.
 */
class UpdateActivity : AppCompatActivity() {
    companion object {
        fun open(ctx: Context) = ctx.startActivity(Intent(ctx, UpdateActivity::class.java))
    }

    private lateinit var b: ActivityUpdateBinding
    private var running: Job? = null
    private var done = 0L // bytes on the phone so far (this visit), for the circle after a Cancel
    private var total = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val info = Updater.info
        if (info == null || Updater.state == UpdateState.NONE) return finish()
        b = ActivityUpdateBinding.inflate(layoutInflater)
        setContentView(b.root)
        val ar = resources.configuration.locale.language == "ar"
        b.title.text = getString(R.string.update_title, getString(R.string.app_name))
        b.fromVer.text = Fmt.ltr(BuildConfig.VERSION_NAME)
        b.toVer.text = Fmt.ltr(info.name)
        total = info.size
        showSize()
        notes((if (ar) info.notesAr else info.notesEn).ifEmpty { if (ar) info.notesEn else info.notesAr })
        b.required.visibility = if (Updater.required) View.VISIBLE else View.GONE
        b.back.setOnClickListener { finish() }
        idle(R.string.update_download)
    }

    private fun showSize() {
        b.size.visibility = if (total > 0) View.VISIBLE else View.GONE
        b.size.text = Fmt.ltr(Fmt.bytes(total))
    }

    /** One row per line, a green check mark at the start, a thin line between rows. */
    private fun notes(text: String) {
        val lines = Updater.noteLines(text)
        b.whatsNew.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
        val dp = resources.displayMetrics.density
        lines.forEachIndexed { i, line ->
            if (i > 0) b.notes.addView(View(this).apply { setBackgroundColor(ContextCompat.getColor(context, R.color.line)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp.toInt().coerceAtLeast(1)))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (12 * dp).toInt(), 0, (12 * dp).toInt())
            }
            row.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.success))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams((22 * dp).toInt(), (22 * dp).toInt()))
            row.addView(TextView(this).apply {
                this.text = line
                setTextColor(ContextCompat.getColor(context, R.color.text))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = (10 * dp).toInt() })
            b.notes.addView(row)
        }
    }

    /** Filled blue button for an action, white outlined one for Cancel. */
    private fun button(text: Int, primary: Boolean, onClick: () -> Unit) {
        val c = { id: Int -> ContextCompat.getColor(this, id) }
        b.download.setText(text)
        b.download.backgroundTintList = ColorStateList.valueOf(c(if (primary) R.color.action else R.color.surface))
        b.download.setTextColor(c(if (primary) R.color.surface else R.color.text))
        b.download.strokeColor = ColorStateList.valueOf(c(R.color.line))
        b.download.strokeWidth = if (primary) 0 else resources.displayMetrics.density.toInt().coerceAtLeast(1)
        b.download.setOnClickListener { onClick() }
    }

    private fun idle(text: Int) = button(text, true) { download() }

    /** What's new, or the circle while a download runs or waits. */
    private fun showRing(on: Boolean) {
        b.ringBox.visibility = if (on) View.VISIBLE else View.GONE
        b.whatsNew.visibility = if (on || b.notes.childCount == 0) View.GONE else View.VISIBLE
    }

    private fun download() {
        val info = Updater.info ?: return
        if (Session.wifiOnly && !Files.onWifi(this) && Updater.ready(info) == null) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.update_wifi_only)
                .setPositiveButton(R.string.update_use_data) { _, _ -> start() }
                .setNegativeButton(R.string.login_cancel, null)
                .show()
        } else start()
    }

    private fun start() {
        val info = Updater.info ?: return
        if (running?.isActive == true) return
        b.status.visibility = View.GONE
        showRing(true)
        circle()
        b.speed.setText(R.string.update_downloading)
        button(R.string.login_cancel, false) { running?.cancel() }
        var shown = 0L // last UI refresh
        var winStart = 0L
        var winBytes = -1L // bytes at the start of the speed window; a resumed download starts above 0
        var lastSpeed = -1L // kept between windows: a window can close on a call the 200 ms throttle skips
        running = lifecycleScope.launch {
            try {
                val f = Updater.download(info) { d, t ->
                    val now = SystemClock.elapsedRealtime()
                    if (winBytes < 0 || d < winBytes) { winBytes = d; winStart = now } // first call, or a restart from 0
                    val speed = if (now - winStart >= 1000) (d - winBytes) * 1000 / (now - winStart) else -1L
                    if (speed >= 0) { winBytes = d; winStart = now; lastSpeed = speed }
                    if (now - shown >= 200 || d == t) {
                        shown = now
                        val s = lastSpeed
                        runOnUiThread { progress(d, t, s) }
                    }
                }
                showRing(false)
                say(getString(R.string.update_confirm))
                idle(R.string.update_install) // if the install screen is closed, this opens it again (the file is kept)
                try {
                    Updater.install(this@UpdateActivity, f) // Android's install screen opens on its own
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    say(getString(R.string.update_install_failed, e.message.orEmpty())) // e.g. phone full: an IOException that is not the connection
                }
            } catch (e: CancellationException) {
                if (!isFinishing) {
                    b.speed.setText(R.string.update_paused)
                    idle(R.string.update_resume)
                }
                throw e
            } catch (e: Exception) {
                showRing(false)
                say(when (e) {
                    is UpdateException -> getString(R.string.update_bad_file)
                    is IOException -> getString(R.string.update_no_connection)
                    else -> getString(R.string.update_install_failed, e.message.orEmpty()) // e.g. phone full
                })
                button(R.string.update_retry, true) { download() }
            }
        }
    }

    private fun progress(d: Long, t: Long, speed: Long) {
        if (running?.isActive != true) return // a late callback after Cancel
        done = d
        if (t > 0 && t != total) { total = t; showSize() }
        circle()
        if (speed >= 0) b.speed.text = getString(R.string.update_speed, Fmt.ltr(Fmt.bytes(speed) + "/s"))
    }

    /** Never indeterminate: with animations off (common on these phones) a spinning circle shows nothing. */
    private fun circle() {
        val p = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
        b.ring.progress = p
        b.pct.text = Fmt.ltr("$p%")
        b.done.text = if (total > 0) getString(R.string.update_progress, Fmt.ltr(Fmt.bytes(done)), Fmt.ltr(Fmt.bytes(total)))
            else Fmt.ltr(Fmt.bytes(done))
    }

    private fun say(text: String) {
        b.status.text = text
        b.status.visibility = View.VISIBLE
    }
}
