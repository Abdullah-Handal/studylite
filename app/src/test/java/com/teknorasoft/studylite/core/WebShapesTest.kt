package com.teknorasoft.studylite.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebShapesTest {
    // trimmed from a real core_courseformat_get_state reply (Moodle 5.0.1)
    private val state = JSONObject("""{"course":{"id":"7"},
        "section":[
          {"id":"11","number":1,"title":"Week 1","visible":true,"cmlist":["102","101"]},
          {"id":"10","number":0,"title":"General","visible":true,"hassummary":true,"cmlist":["100","999"]}],
        "cm":[
          {"id":"100","module":"forum","name":"News","url":"https://x/mod/forum/view.php?id=100","uservisible":true},
          {"id":"101","module":"quiz","name":"Quiz 1","url":"https://x/mod/quiz/view.php?id=101","uservisible":false},
          {"id":"102","module":"label","name":"Read first","uservisible":true}]}""")

    @Test fun stateBecomesContents() {
        val s = Web.Shapes.contents(state)
        assertEquals(2, s.length())
        val general = s.getJSONObject(0)
        assertEquals(0, general.getInt("section")) // sorted by number
        assertEquals("General", general.getString("name"))
        assertTrue(general.getBoolean("hassummary")) // its text comes later, per section (notes)
        assertFalse(s.getJSONObject(1).getBoolean("hassummary"))
        assertEquals(1, general.getJSONArray("modules").length()) // cm 999 is not in the list: skipped
        val week = s.getJSONObject(1).getJSONArray("modules")
        assertEquals("label", week.getJSONObject(0).getString("modname")) // cmlist order kept
        assertEquals("Read first", week.getJSONObject(0).getString("description"))
        val quiz = week.getJSONObject(1)
        assertEquals(101, quiz.getInt("id"))
        assertEquals(false, quiz.getBoolean("uservisible"))
        assertEquals("https://x/mod/quiz/view.php?id=101", quiz.getString("url"))
    }

    @Test fun contentsComeFromTheStateString() {
        val out = JSONArray(Web.Shapes.convert("core_course_get_contents", state.toString()))
        assertEquals(2, out.length())
    }

    @Test fun coursesUnwrap() {
        val data = JSONObject("""{"courses":[{"id":4,"fullname":"Math","progress":null}],"nextoffset":1}""")
        val out = JSONArray(Web.Shapes.convert("core_enrol_get_users_courses", data))
        assertEquals(4, out.getJSONObject(0).getInt("id"))
        assertEquals("core_course_get_enrolled_courses_by_timeline_classification", Web.Shapes.method("core_enrol_get_users_courses"))
    }

    /** 'all' leaves out courses the student removed from view on the website; the app service returns them. */
    @Test fun coursesIncludeRemovedFromView() {
        assertEquals("allincludinghidden", Web.Shapes.args("core_enrol_get_users_courses", emptyMap()).getString("classification"))
    }

    @Test fun otherCallsPassThrough() {
        val p = mapOf("timesortfrom" to 5L, "limitnum" to 20)
        assertEquals(5L, Web.Shapes.args("core_calendar_get_action_events_by_timesort", p).getLong("timesortfrom"))
        assertEquals("core_calendar_get_action_events_by_timesort", Web.Shapes.method("core_calendar_get_action_events_by_timesort"))
    }

    // shaped like a real core_get_fragment section reply (Al-Aqsa, Moodle 5.0): tag nesting copied, texts and links made up
    private val section = """
        <li id="section-3" class="section course-section main" data-sectionid="3" data-for="section" data-id="5001" data-number="3">
        <div class="section-item"><div class="course-section-header d-flex" data-for="section_title"><h3 class="sectionname">Lecture 3</h3></div>
        <div id="coursecontentcollapse3" class="content course-content-item-content collapse show">
          <div class="my-3" data-for="sectioninfo"><div class="summarytext">
            <div class="no-overflow"><p dir="rtl">Read <a href="https://drive.google.com/file/d/abc/view">chapter 3</a> first</p><div>exam: 9 Dec</div></div>
          </div></div>
          <ul class="section m-0 p-0 img-text  d-block " data-for="cmlist">
            <li class="activity quiz modtype_quiz hasinfo " id="module-801" data-for="cmitem" data-id="801" >
              <div class="activity-item focus-control " data-activityname="Quiz 1" data-region="activity-card">
                <div class="activity-grid "><div class="activity-name-area"><a href="https://x/mod/quiz/view.php?id=801">Quiz 1</a></div></div>
                <div class="activity-altcontent text-break activity-description">
                  <div class="no-overflow"><div class="no-overflow"><div class="border border-primary rounded p-2"><p><strong>Rules</strong></p>
                  <ul><li><h5><a href="https://chat.whatsapp.com/xyz"><strong>Group</strong></a></h5></li></ul></div></div></div>
                </div>
              </div>
            </li>
            <li class="activity url modtype_url " id="module-802" data-for="cmitem" data-id="802" >
              <div class="activity-item focus-control " data-activityname="Slides"><div class="activity-grid "><a href="https://x/mod/url/view.php?id=802">Slides</a></div></div>
            </li>
            <li class="activity label modtype_label " id="module-803" data-for="cmitem" data-id="803" >
              <div class="activity-item focus-control " data-region="activity-card">
                <div class="activity-altcontent text-break ">
                  <div class="no-overflow"><p><img src="https://x/pluginfile.php/1/mod_label/intro/note.png">Important notice</p><div><span style="color:red">Final: 13 Jan</span></div></div>
                </div>
              </div>
            </li>
          </ul>
        </div></div></li>"""

    @Test fun sectionNotesKeepTheTexts() {
        val n = Web.Shapes.notes(section)
        val summary = n.getString("summary")
        assertTrue(summary.startsWith("<div class=\"no-overflow\"><p dir=\"rtl\">Read <a href="))
        assertTrue(summary.endsWith("<div>exam: 9 Dec</div></div>")) // nested divs: stops at the summary's own end
        val items = n.getJSONObject("items")
        assertEquals(listOf("801", "803"), items.keys().asSequence().toList().sorted()) // 802 has no text
        val quiz = items.getString("801")
        assertTrue(quiz.contains("chat.whatsapp.com/xyz"))
        assertTrue(quiz.endsWith("</ul></div></div></div>"))
        assertFalse(quiz.contains("module-802"))
        val label = items.getString("803")
        assertTrue(label.contains("Important notice") && label.contains("Final: 13 Jan"))
        assertFalse(label.contains("</li>"))
    }

    @Test fun sectionNotesOfAnEmptyOrBrokenReply() {
        assertEquals("", Web.Shapes.notes("").getString("summary"))
        assertEquals(0, Web.Shapes.notes("").getJSONObject("items").length())
        // cut off mid-item: the unfinished text is left out, nothing throws
        val cut = section.substring(0, section.indexOf("Important notice"))
        assertFalse(Web.Shapes.notes(cut).getJSONObject("items").has("803"))
    }

    @Test fun sectionNotesCall() {
        assertEquals("core_get_fragment", Web.Shapes.method(Web.Shapes.SECTION_NOTES))
        val a = Web.Shapes.args(Web.Shapes.SECTION_NOTES, mapOf("courseid" to 7, "sectionid" to 5001))
        assertEquals("section", a.getString("callback"))
        assertEquals("5001", a.getJSONArray("args").getJSONObject(0).getString("value"))
        assertEquals("7", a.getJSONArray("args").getJSONObject(1).getString("value"))
        val out = JSONObject(Web.Shapes.convert(Web.Shapes.SECTION_NOTES, JSONObject().put("html", section).put("javascript", "x")))
        assertEquals(2, out.getJSONObject("items").length())
    }

    @Test fun signedInPageParses() {
        val page = """M.cfg = {"wwwroot":"https:\/\/x","sesskey":"AbC123","userId":85,"contextid":1};"""
        val s = Web.parse(page)!!
        assertEquals("AbC123", s.sesskey)
        assertEquals(85, s.userId)
        assertNull(Web.parse("""M.cfg = {"sesskey":"k","userId":1};""")) // guest
        assertNull(Web.parse("<html>login form</html>"))
    }
}
