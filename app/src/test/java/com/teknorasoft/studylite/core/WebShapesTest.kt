package com.teknorasoft.studylite.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebShapesTest {
    // trimmed from a real core_courseformat_get_state reply (Moodle 5.0.1)
    private val state = JSONObject("""{"course":{"id":"7"},
        "section":[
          {"id":"11","number":1,"title":"Week 1","visible":true,"cmlist":["102","101"]},
          {"id":"10","number":0,"title":"General","visible":true,"cmlist":["100","999"]}],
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

    @Test fun signedInPageParses() {
        val page = """M.cfg = {"wwwroot":"https:\/\/x","sesskey":"AbC123","userId":85,"contextid":1};"""
        val s = Web.parse(page)!!
        assertEquals("AbC123", s.sesskey)
        assertEquals(85, s.userId)
        assertNull(Web.parse("""M.cfg = {"sesskey":"k","userId":1};""")) // guest
        assertNull(Web.parse("<html>login form</html>"))
    }
}
