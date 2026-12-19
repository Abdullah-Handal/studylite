package com.teknorasoft.studylite.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Api
import com.teknorasoft.studylite.core.ApiResult
import com.teknorasoft.studylite.core.MoodleException
import com.teknorasoft.studylite.core.UpdateRequiredException
import com.teknorasoft.studylite.core.Updater
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.databinding.FragmentListBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Base for every screen: pull to refresh, offline banner, empty and error states, and a loading screen that says
 * what is loading and which step it is on (steps = how many api() calls rows() makes).
 * Subclasses build their rows in rows(); call api() (not Api.call) so offline state and steps are tracked.
 * First open shows the saved copy at once, then refreshes quietly if it is older than 10 minutes.
 */
abstract class ListScreen : Fragment(R.layout.fragment_list) {
    private var b: FragmentListBinding? = null
    private val adapter = RowAdapter()
    private var fromCache = false
    private var offline = false
    private var oldestMs = 0L
    private var step = 0
    private var job: Job? = null

    abstract suspend fun rows(refresh: Boolean): List<Row>

    /** Text of the loading screen, e.g. "Loading your courses". */
    open val loadingText: Int = R.string.loading_page

    /** True after a pass that showed the list without a part it still has to fetch: rows() runs once more. */
    protected open fun more(): Boolean = false

    /** Number of api() calls rows() makes, for "Step 1 of 2". */
    open val steps: Int = 1

    protected suspend fun api(fn: String, params: Map<String, Any?> = emptyMap(), refresh: Boolean = false, key: String? = null, cachedOnly: Boolean = false): ApiResult {
        if (!cachedOnly) showStep(++step)
        val r = Api.call(fn, params, refresh, key = key, cachedOnly = cachedOnly)
        if (r.fromCache) { fromCache = true; oldestMs = maxOf(oldestMs, r.ageMs) }
        if (r.offline) offline = true
        return r
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentListBinding.bind(view).also { this.b = it }
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = adapter
        b.swipe.setColorSchemeColors(Brand.color(requireContext()))
        b.swipe.setOnRefreshListener { load(true) }
        b.loading.loadingTitle.setText(loadingText)
        b.loading.loadingCancel.setOnClickListener { cancel() }
        load(false)
    }

    override fun onDestroyView() {
        b = null
        super.onDestroyView()
    }

    fun load(refresh: Boolean) {
        job?.cancel()
        job = viewLifecycleOwner.lifecycleScope.launch {
            val b = b ?: return@launch
            fromCache = false; offline = false; oldestMs = 0; step = 0
            if (adapter.rows.isEmpty()) {
                b.empty.visibility = View.GONE
                b.loading.root.visibility = View.VISIBLE
            } else if (refresh) b.swipe.isRefreshing = true
            // a reload with the list on screen (a section opened in web mode fetches its texts): show the wait when it is slow
            val slow = if (!refresh && adapter.rows.isNotEmpty()) launch { delay(300); this@ListScreen.b?.swipe?.isRefreshing = true } else null
            try {
                val list = rows(refresh)
                adapter.rows = list
                b.empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                b.empty.setText(R.string.empty)
                if (offline) {
                    b.banner.text = if (Updater.required) getString(R.string.update_required_banner) else getString(R.string.net_offline, android.text.format.DateUtils.getRelativeTimeSpanString(System.currentTimeMillis() - oldestMs))
                    b.banner.visibility = View.VISIBLE
                } else b.banner.visibility = View.GONE
                if (!refresh && fromCache && oldestMs > STALE_MS) {
                    this@ListScreen.b?.loading?.root?.visibility = View.GONE
                    load(true)
                    return@launch
                }
                if (more()) {
                    load(false)
                    return@launch
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MoodleException) {
                if (e.code == "invalidtoken") {
                    Session.expire()
                    startActivity(Intent(requireContext(), LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                } else showError(getString(R.string.error_server, e.message))
            } catch (e: IOException) {
                showError(getString(if (e is UpdateRequiredException) R.string.update_required_short else R.string.error_no_connection))
            } finally {
                slow?.cancel()
                this@ListScreen.b?.let { it.swipe.isRefreshing = false; it.loading.root.visibility = View.GONE }
            }
        }
    }

    private fun showStep(n: Int) {
        val b = b ?: return
        b.loading.loadingStep.text = getString(R.string.loading_step, minOf(n, steps), steps)
        b.loading.loadingStep.visibility = if (steps > 1) View.VISIBLE else View.GONE
        // one step: the bar moves on its own; several: it fills step by step
        b.loading.loadingBar.isIndeterminate = steps <= 1
        if (steps > 1) b.loading.loadingBar.setProgressCompat((n - 1) * 100 / steps + 100 / (2 * steps), false)
    }

    /** Inner pages go back; a tab stays and says how to try again. */
    private fun cancel() {
        job?.cancel()
        val b = b ?: return
        b.loading.root.visibility = View.GONE
        if (activity is ScreenActivity) requireActivity().finish()
        else if (adapter.rows.isEmpty()) { b.empty.setText(R.string.loading_cancelled); b.empty.visibility = View.VISIBLE }
    }

    private fun showError(msg: String) {
        val b = b ?: return
        if (adapter.rows.isEmpty()) {
            b.empty.text = msg
            b.empty.visibility = View.VISIBLE
        } else {
            b.banner.text = msg
            b.banner.visibility = View.VISIBLE
        }
    }

    companion object {
        const val STALE_MS = 10 * 60 * 1000L
    }
}
