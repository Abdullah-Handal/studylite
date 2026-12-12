package com.teknorasoft.studylite.tabs

import android.net.Uri
import androidx.core.os.bundleOf
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.core.UpdateState
import com.teknorasoft.studylite.core.Updater
import com.teknorasoft.studylite.course.CourseFragment
import com.teknorasoft.studylite.mod.ModRouter
import com.teknorasoft.studylite.ui.Brand
import com.teknorasoft.studylite.ui.ListScreen
import com.teknorasoft.studylite.ui.Row
import com.teknorasoft.studylite.ui.ScreenActivity
import com.teknorasoft.studylite.ui.UpdateActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Home (style B): hello, Notifications + Calendar buttons, the work that is due next, then my courses. */
class HomeFragment : ListScreen() {
    override val loadingText = R.string.loading_home
    override val steps = 2

    override suspend fun rows(refresh: Boolean): List<Row> {
        val ctx = requireContext()
        val out = mutableListOf<Row>()
        val now = System.currentTimeMillis() / 1000
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000
        val home = getString(R.string.tab_home)
        val myCourses = getString(R.string.home_courses)

        out += Row(getString(R.string.hello_name, Fmt.firstName(Session.fullName)), Session.siteName, kind = Row.HELLO)
        val update = Updater.info
        if (update != null && Updater.state != UpdateState.NONE) {
            val required = Updater.required
            out += Row(
                getString(if (required) R.string.update_card_required else R.string.update_card_new, update.name),
                meta = getString(if (required) R.string.update_tag_required else R.string.update_tag_new),
                kind = Row.DUE,
                action = getString(R.string.update_button),
                onClick = { UpdateActivity.open(requireActivity()) },
            )
        }
        for ((name, icon) in listOf(R.string.tab_notifications to R.drawable.ic_bell, R.string.tab_calendar to R.drawable.ic_calendar)) {
            val title = getString(name)
            out += Row(title, icon = icon, onClick = {
                ScreenActivity.open(requireContext(), title, SoonFragment::class.java, crumb = home)
            })
        }

        out += Row(getString(R.string.home_next), kind = Row.HEADER)
        val events = api(
            "core_calendar_get_action_events_by_timesort",
            mapOf("timesortfrom" to today - 7 * DAY, "timesortto" to now + 30 * DAY, "limitnum" to 20),
            refresh,
            key = "home-due", // the times change every call; one saved copy serves offline
        ).obj.optJSONArray("events") ?: JSONArray()
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            val mod = e.optString("modulename")
            val course = e.optJSONObject("course")
            val courseName = Fmt.html(course?.optString("fullname"))
            val cmid = Uri.parse(e.optString("url")).getQueryParameter("id")?.toIntOrNull()
            // older Moodle (QOU) sends no activityname, only "<name> is due" in the server's language
            val name = Fmt.inUi(Fmt.html(e.optString("activityname").ifEmpty { e.optString("name").removeSuffix(" is due") }))
            val time = e.optLong("timesort")
            val module = JSONObject().put("id", cmid).put("modname", mod).put("instance", e.optInt("instance"))
                .put("name", name).put("url", e.optString("url"))
            out += Row(
                name,
                subtitle = Fmt.join(courseName, Fmt.dateTime(ctx, time)),
                // past a week Android prints a bare date, which the subtitle already shows
                meta = if (e.optBoolean("overdue")) getString(R.string.home_overdue_tag) else if (time - now < 7 * DAY) Fmt.relative(time) else null,
                kind = Row.DUE,
                action = getString(R.string.home_open),
                onClick = if (cmid == null) null else { {
                    ModRouter.open(requireContext(), module, course?.optInt("id") ?: 0, ScreenActivity.crumb(ctx, home, myCourses, courseName))
                } },
            )
        }
        if (events.length() == 0) out += Row(getString(R.string.home_nothing_due), kind = Row.NOTE)

        out += Row(myCourses, kind = Row.HEADER)
        val arr = api("core_enrol_get_users_courses", mapOf("userid" to Session.userId), refresh).arr
        val courses = (0 until arr.length()).map { arr.getJSONObject(it) }.sortedByDescending { it.optLong("lastaccess") }
        for (c in courses) {
            val id = c.optInt("id")
            val name = Fmt.html(c.optString("fullname"))
            val last = c.optLong("lastaccess")
            out += Row(
                name,
                subtitle = if (!c.has("lastaccess")) null else if (last > 0) getString(R.string.home_last_visit, Fmt.relative(last)) else getString(R.string.home_not_opened),
                badge = Fmt.initials(name),
                badgeColor = Brand.tile(id),
                progress = if (c.isNull("progress")) -1 else c.optDouble("progress").toInt(),
                onClick = {
                    ScreenActivity.open(requireContext(), name, CourseFragment::class.java, bundleOf("courseid" to id, "name" to name),
                        ScreenActivity.crumb(ctx, home, myCourses))
                },
            )
        }
        if (courses.isEmpty()) out += Row(getString(R.string.home_no_courses), kind = Row.NOTE)
        return out
    }

    private companion object {
        const val DAY = 86400L
    }
}
