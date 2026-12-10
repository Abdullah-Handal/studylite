package com.teknorasoft.studylite.tabs

import android.content.Intent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.teknorasoft.studylite.BuildConfig
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Files
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.ui.ListScreen
import com.teknorasoft.studylite.ui.LoginActivity
import com.teknorasoft.studylite.ui.Row
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The "Me" tab: account and log out, then settings and app facts. */
class MoreFragment : ListScreen() {
    override suspend fun rows(refresh: Boolean): List<Row> {
        val ctx = requireContext()
        val saved = withContext(Dispatchers.IO) { Files.usedBytes(ctx) }
        return listOf(
            Row(getString(R.string.tab_me), Session.fullName, kind = Row.HELLO),
            Row(getString(R.string.more_account), kind = Row.HEADER),
            Row(Session.fullName, Session.siteName, Fmt.ltr(Fmt.host(Session.site)), icon = R.drawable.ic_user),
            Row(getString(R.string.more_logout), icon = R.drawable.ic_logout, onClick = ::confirmLogout),
            Row(getString(R.string.more_settings), kind = Row.HEADER),
            Row(
                getString(R.string.more_wifi),
                getString(R.string.more_wifi_sub),
                getString(if (Session.wifiOnly) R.string.more_on else R.string.more_off),
                icon = R.drawable.ic_wifi,
                onClick = { Session.wifiOnly = !Session.wifiOnly; load(false) },
            ),
            Row(getString(R.string.more_data), meta = Fmt.bytes(Session.bytesUsed), icon = R.drawable.ic_data),
            Row(getString(R.string.more_files), meta = Fmt.bytes(saved), icon = R.drawable.ic_folder),
            Row(getString(R.string.more_about), getString(R.string.more_about_text), BuildConfig.VERSION_NAME, icon = R.drawable.ic_info),
        )
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.more_logout_confirm)
            .setPositiveButton(R.string.more_logout) { _, _ ->
                Session.logout()
                startActivity(Intent(requireContext(), LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }
            .setNegativeButton(R.string.login_cancel, null)
            .show()
    }
}
