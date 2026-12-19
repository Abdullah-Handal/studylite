package com.teknorasoft.studylite.course

import android.text.SpannableStringBuilder
import android.text.Spanned
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.core.Links
import com.teknorasoft.studylite.core.MoodleException
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.core.Web
import com.teknorasoft.studylite.mod.ModRouter
import com.teknorasoft.studylite.ui.Brand
import com.teknorasoft.studylite.ui.ListScreen
import com.teknorasoft.studylite.ui.Row
import com.teknorasoft.studylite.ui.ScreenActivity
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/**
 * One course (style A): a section row per section, tap to open or close it; only open sections list their activities.
 * The first section with activities starts open. Args: courseid, name.
 */
class CourseFragment : ListScreen() {
    override val loadingText = R.string.loading_course

    private val open = mutableSetOf<Int>()
    private var opened = false // the default opens once; closing every section must not reopen the first
    // web mode: a pass shows the list from what is saved, then one more pass fetches the open sections' texts (more())
    private var fetchNotes = false
    private var notesMissing = false
    private val readMore = mutableSetOf<Int>() // item ids whose note is open

    override fun more(): Boolean = notesMissing.also { if (it) fetchNotes = true }

    override suspend fun rows(refresh: Boolean): List<Row> {
        val ctx = requireContext()
        val courseId = requireArguments().getInt("courseid")
        val crumb = ScreenActivity.crumb(ctx, getString(R.string.tab_home), getString(R.string.home_courses),
            requireArguments().getString("name").orEmpty())
        val sections = api("core_course_get_contents", mapOf("courseid" to courseId), refresh).arr
        val list = (0 until sections.length()).map { sections.getJSONObject(it) }.filter {
            val mods = it.optJSONArray("modules")?.length() ?: 0
            // web mode only knows a section HAS text until it is opened: a lecture given only as text must still be listed
            mods > 0 || (it.optBoolean("uservisible", true) && (it.optBoolean("hassummary") || Fmt.html(it.optString("summary")).isNotEmpty()))
        }
        if (!opened) {
            opened = true
            list.firstOrNull { (it.optJSONArray("modules")?.length() ?: 0) > 0 }?.let { open += it.optInt("section") }
        }
        val openLink = { url: String -> Links.open(requireContext(), url, requireArguments().getString("name").orEmpty(), crumb) }
        val net = refresh || fetchNotes
        fetchNotes = false
        notesMissing = false
        val out = mutableListOf<Row>()
        for (s in list) {
            val num = s.optInt("section")
            val mods = s.optJSONArray("modules") ?: JSONArray()
            val isOpen = num in open
            val count = (0 until mods.length()).count { mods.getJSONObject(it).optString("modname") != "label" }
            out += Row(
                Fmt.html(s.optString("name")),
                // no count for a text-only section: its lecture is a link in the text, "0 items" reads as empty
                meta = if (count == 0) null else resources.getQuantityString(R.plurals.section_count, count, count),
                kind = Row.SECTION,
                open = isOpen,
                onClick = { if (!open.add(num)) open.remove(num); load(false) },
            )
            if (!isOpen) continue
            val notes = if (Session.web) notes(courseId, s.optInt("id"), refresh, net) else null
            // the texts could not be fetched: point to the website instead (not on the first pass, which fetches nothing)
            val failed = Session.web && notes == null && net
            val siteLink = { "${Session.site}/course/view.php?id=$courseId&section=$num" }
            Fmt.htmlLinks(notes?.optString("summary") ?: s.optString("summary"), openLink).takeIf { it.isNotEmpty() }?.let { out += Row(it, kind = Row.NOTE) }
            if (failed && s.optBoolean("hassummary") && mods.length() == 0) {
                out += Row(SpannableStringBuilder().append(getString(R.string.note_open), Fmt.link(siteLink(), openLink), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE), kind = Row.NOTE)
            }
            for (j in 0 until mods.length()) {
                val m = mods.getJSONObject(j)
                val mod = m.optString("modname")
                if (mod == "label") {
                    val full = notes?.optJSONObject("items")?.optString(m.optString("id")).orEmpty()
                    var note = Fmt.htmlLinks(full.ifEmpty { m.optString("description") }, openLink)
                    // the section's texts failed: web mode has only the first words of a note, link to it on the course page
                    if (failed) note = SpannableStringBuilder(note).append("\n").append(getString(R.string.note_open),
                        Fmt.link("${siteLink()}#module-${m.optInt("id")}", openLink), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
                // the teacher's text under the item (web mode: from the section's texts; app mode: the description Moodle sends)
                val id = m.optInt("id")
                val text = if (Session.web) notes?.optJSONObject("items")?.optString("$id").orEmpty() else m.optString("description")
                Fmt.htmlLinks(text, openLink).takeIf { it.isNotEmpty() }?.let {
                    out += Row(it, kind = Row.ITEM_NOTE, open = id in readMore, onClick = { if (!readMore.add(id)) readMore.remove(id); load(false) })
                }
            }
        }
        return out
    }

    /** Web mode: the section's own text and the text under its items (Web.Shapes.notes). Null when it could not load: the list still shows. */
    private suspend fun notes(courseId: Int, sectionId: Int, refresh: Boolean, net: Boolean): JSONObject? = try {
        api(Web.Shapes.SECTION_NOTES, mapOf("courseid" to courseId, "sectionid" to sectionId), refresh, cachedOnly = !net).obj
    } catch (e: IOException) {
        if (!net) notesMissing = true
        null
    } catch (e: MoodleException) {
        if (e.code == "invalidtoken") throw e else null
    } catch (e: JSONException) {
        null
    }

    private fun icon(mod: String) = when (mod) {
        "assign" -> R.drawable.ic_task
        "forum", "chat" -> R.drawable.ic_chat
        "resource" -> R.drawable.ic_file
        "folder" -> R.drawable.ic_folder
        else -> 0 // the first letter of the type
    }
}
