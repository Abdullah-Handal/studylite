package com.teknorasoft.studylite.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
 * New version page: logo, what's new, Back, and a Download button that shows MB done of total and the speed,
 * then opens Android's install screen by itself. Never sends the user to a website.
 * Cancel or Back keeps the part already downloaded; the next Download continues from there.
 */
class UpdateActivity : AppCompatActivity() {
    companion object {
        fun open(ctx: Context) = ctx.startActivity(Intent(ctx, UpdateActivity::class.java))
    }

    private lateinit var b: ActivityUpdateBinding
    private var running: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val info = Updater.info
        if (info == null || Updater.state == UpdateState.NONE) return finish()
        b = ActivityUpdateBinding.inflate(layoutInflater)
        setContentView(b.root)
        val required = Updater.required
        val ar = resources.configuration.locale.language == "ar"
        b.version.text = Fmt.ltr(info.name)
        b.tag.setText(if (required) R.string.update_tag_required else R.string.update_tag_new)
        b.notes.text = (if (ar) info.notesAr else info.notesEn).ifEmpty { if (ar) info.notesEn else info.notesAr }
        b.required.visibility = if (required) View.VISIBLE else View.GONE
        b.back.setOnClickListener { finish() }
        idle()
    }

    private fun idle() {
        b.download.setText(R.string.update_download)
        b.download.setOnClickListener { download() }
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
        b.progressBox.visibility = View.VISIBLE
        b.bar.isIndeterminate = true
        b.done.setText(R.string.update_downloading)
        b.speed.text = ""
        b.download.setText(R.string.login_cancel)
        b.download.setOnClickListener { running?.cancel() }
        var shown = 0L // last UI refresh
        var winStart = 0L
        var winBytes = -1L // bytes at the start of the speed window; a resumed download starts above 0
        running = lifecycleScope.launch {
            try {
                val f = Updater.download(info) { done, total ->
                    val now = SystemClock.elapsedRealtime()
                    if (winBytes < 0 || done < winBytes) { winBytes = done; winStart = now } // first call, or a restart from 0
                    val speed = if (now - winStart >= 1000) (done - winBytes) * 1000 / (now - winStart) else -1L
                    if (speed >= 0) { winBytes = done; winStart = now }
                    if (now - shown >= 200 || done == total) {
                        shown = now
                        runOnUiThread { progress(done, total, speed) }
                    }
                }
                b.progressBox.visibility = View.GONE
                say(getString(R.string.update_confirm))
                idle() // if the install screen is closed, Download opens it again (the file is kept)
                try {
                    Updater.install(this@UpdateActivity, f) // Android's install screen opens on its own
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    say(getString(R.string.update_install_failed, e.message.orEmpty())) // e.g. phone full: an IOException that is not the connection
                }
            } catch (e: CancellationException) {
                if (!isFinishing) { b.speed.text = ""; idle() }
                throw e
            } catch (e: Exception) {
                b.progressBox.visibility = View.GONE
                say(when (e) {
                    is UpdateException -> getString(R.string.update_bad_file)
                    is IOException -> getString(R.string.update_no_connection)
                    else -> getString(R.string.update_install_failed, e.message.orEmpty()) // e.g. phone full
                })
                b.download.setText(R.string.update_retry)
                b.download.setOnClickListener { download() }
            }
        }
    }

    private fun progress(done: Long, total: Long, speed: Long) {
        if (running?.isActive != true) return // a late callback after Cancel
        if (total > 0) {
            b.bar.isIndeterminate = false
            b.bar.progress = (done * 100 / total).toInt()
            b.done.text = getString(R.string.update_progress, Fmt.ltr(Fmt.bytes(done)), Fmt.ltr(Fmt.bytes(total)))
        } else b.done.text = Fmt.ltr(Fmt.bytes(done))
        if (speed >= 0) b.speed.text = Fmt.ltr(Fmt.bytes(speed) + "/s")
    }

    private fun say(text: String) {
        b.status.text = text
        b.status.visibility = View.VISIBLE
    }
}
