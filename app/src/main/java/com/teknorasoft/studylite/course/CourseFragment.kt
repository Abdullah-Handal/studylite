package com.teknorasoft.studylite.course

import android.text.SpannableStringBuilder
import android.text.Spanned
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.core.Links
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.mod.ModRouter
import com.teknorasoft.studylite.ui.Brand
import com.teknorasoft.studylite.ui.ListScreen
import com.teknorasoft.studylite.ui.Row
import com.teknorasoft.studylite.ui.ScreenActivity
import org.json.JSONArray

/**
 * One course (style A): a section row per section, tap to open or close it; only open sections list their activities.
 * The first section with activities starts open. Args: courseid, name.
 */
class CourseFragment : ListScreen() {
    override val loadingText = R.string.loading_course

    private val open = mutableSetOf<Int>()
    private var opened = false // the default opens once; closing every section must not reopen the first

    override suspend fun rows(refresh: Boolean): List<Row> {
        val ctx = requireContext()
        val courseId = requireArguments().getInt("courseid")
        val crumb = ScreenActivity.crumb(ctx, getString(R.string.tab_home), getString(R.string.home_courses),
            requireArguments().getString("name").orEmpty())
        val sections = api("core_course_get_contents", mapOf("courseid" to courseId), refresh).arr
        val list = (0 until sections.length()).map { sections.getJSONObject(it) }.filter {
            val mods = it.optJSONArray("modules")?.length() ?: 0
            mods > 0 || (it.optBoolean("uservisible", true) && Fmt.html(it.optString("summary")).isNotEmpty())
        }
        if (!opened) {
            opened = true
            list.firstOrNull { (it.optJSONArray("modules")?.length() ?: 0) > 0 }?.let { open += it.optInt("section") }
        }
        val openLink = { url: String -> Links.open(requireContext(), url, requireArguments().getString("name").orEmpty(), crumb) }
        val out = mutableListOf<Row>()
        for (s in list) {
            val num = s.optInt("section")
            val mods = s.optJSONArray("modules") ?: JSONArray()
            val isOpen = num in open
            val count = (0 until mods.length()).count { mods.getJSONObject(it).optString("modname") != "label" }
            out += Row(
                Fmt.html(s.optString("name")),
                meta = resources.getQuantityString(R.plurals.section_count, count, count),
                kind = Row.SECTION,
                open = isOpen,
                onClick = { if (!open.add(num)) open.remove(num); load(false) },
            )
            if (!isOpen) continue
            Fmt.htmlLinks(s.optString("summary"), openLink).takeIf { it.isNotEmpty() }?.let { out += Row(it, kind = Row.NOTE) }
            for (j in 0 until mods.length()) {
                val m = mods.getJSONObject(j)
                val mod = m.optString("modname")
                if (mod == "label") {
                    var note = Fmt.htmlLinks(m.optString("description"), openLink)
                    // web mode gets only the first words of a note, without its links: the rest is on the course page
                    if (Session.web) note = SpannableStringBuilder(note).append("\n").append(getString(R.string.note_open),
                        Fmt.link("${Session.site}/course/view.php?id=$courseId&section=$num#module-${m.optInt("id")}", openLink), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (note.isNotEmpty()) out += Row(note, kind = Row.NOTE)
                    continue
                }
                val label = ModRouter.label(ctx, mod)
                val visible = m.optBoolean("uservisible", true)
                val state = m.optJSONObject("completiondata")?.optInt("state") ?: 0
                val files = m.optJSONArray("contents")
                val size = if (files == null) 0L else (0 until files.length()).sumOf { files.getJSONObject(it).optLong("filesize") }
                out += Row(
                    Fmt.html(m.optString("name")),
                    subtitle = if (visible) label else Fmt.html(m.optString("availabilityinfo")).ifEmpty { getString(R.string.course_locked) },
                    meta = if (mod == "resource" && size > 0) Fmt.bytes(size) else null,
                    badge = label.take(1),
                    badgeColor = Brand.purpose(mod),
                    icon = icon(mod),
                    done = state == 1 || state == 2, // complete / complete-pass
                    onClick = if (visible) { { ModRouter.open(requireContext(), m, courseId, crumb) } } else null,
                )
            }
        }
        return out
    }

    private fun icon(mod: String) = when (mod) {
        "assign" -> R.drawable.ic_task
        "forum", "chat" -> R.drawable.ic_chat
        "resource" -> R.drawable.ic_file
        "folder" -> R.drawable.ic_folder
        else -> 0 // the first letter of the type
    }
}
