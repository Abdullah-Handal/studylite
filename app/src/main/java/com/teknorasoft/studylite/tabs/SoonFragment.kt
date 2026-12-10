package com.teknorasoft.studylite.tabs

import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.ui.ListScreen
import com.teknorasoft.studylite.ui.Row
import com.teknorasoft.studylite.ui.ScreenActivity

/** Placeholder for Messages, Notifications and Calendar until their screens are built. Arg: title (tabs only). */
class SoonFragment : ListScreen() {
    override suspend fun rows(refresh: Boolean): List<Row> {
        val note = Row(getString(R.string.soon), kind = Row.NOTE)
        // an inner page already shows its name in the top bar
        val title = arguments?.getString("title")
        return if (activity is ScreenActivity || title == null) listOf(note) else listOf(Row(title, kind = Row.HELLO), note)
    }
}
