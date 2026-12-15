package com.teknorasoft.studylite.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    private fun leaves(url: String) = Links.leaves(url, "https://moodle.alaqsa.edu.ps", "https://www.moodle.alaqsa.edu.ps/mod/page/view.php?id=1")

    @Test fun schoolPagesStay() {
        assertFalse(leaves("https://moodle.alaqsa.edu.ps/course/view.php?id=3#module-9"))
        assertFalse(leaves("HTTP://Moodle.Alaqsa.edu.ps:443/my/"))
        assertFalse(leaves("https://www.moodle.alaqsa.edu.ps/my/")) // the page's own host counts too
    }

    @Test fun otherSitesAndAppsLeave() {
        assertTrue(leaves("https://chat.whatsapp.com/abc"))
        assertTrue(leaves("https://evil.example/?u=https://moodle.alaqsa.edu.ps/"))
        assertTrue(leaves("https://moodle.alaqsa.edu.ps@evil.example/"))
        assertTrue(leaves("https://moodle.alaqsa.edu.ps.evil.example/"))
        for (u in listOf("whatsapp://send?text=x", "intent://scan/#Intent;scheme=zxing;end", "zoomus://zoom.us/join", "tel:100", "mailto:a@b.ps")) assertTrue(u, leaves(u))
    }

    @Test fun pageInternalsStay() {
        for (u in listOf("about:blank", "data:text/html,x", "blob:https://moodle.alaqsa.edu.ps/1", "javascript:void(0)", "file:///sdcard/x", "content://x/y", "", "page.php"))
            assertFalse(u, leaves(u))
    }
}
