package com.teknorasoft.studylite.core

import com.teknorasoft.studylite.R

/** Gaza Moodle sites, checked 2026-12-09 (see DESIGN.md). nameAr/nameEn are shown; url is never typed by the student. */
data class Site(val nameAr: String, val nameEn: String, val url: String, val logo: Int = 0)

object Sites {
    val gaza = listOf(
        Site("جامعة الأزهر - غزة", "Al-Azhar University - Gaza", "https://moodle.alazhar.edu.ps", R.drawable.logo_azhar),
        Site("الجامعة الإسلامية - غزة", "Islamic University of Gaza", "https://moodle.iugaza.edu.ps", R.drawable.logo_iug),
        Site("جامعة الأقصى", "Al-Aqsa University", "https://moodle.alaqsa.edu.ps", R.drawable.logo_aqsa),
        Site("الكلية الجامعية للعلوم التطبيقية", "University College of Applied Sciences", "https://moodle.ucas.edu.ps", R.drawable.logo_ucas),
        Site("الكلية الجامعية للعلوم والتكنولوجيا - خان يونس", "UCST Khan Younis", "https://elearning.ucst.edu.ps", R.drawable.logo_ucst),
        Site("كلية فلسطين التقنية", "Palestine Technical College", "https://moodle.ptcdb.edu.ps", R.drawable.logo_ptc),
        Site("جامعة غزة", "Gaza University", "https://moodle.gu.edu.ps", R.drawable.logo_gu),
        Site("جامعة القدس المفتوحة - الأنشطة", "Al-Quds Open University - Activities", "https://activity.qou.edu", R.drawable.logo_qou),
    )

    /** Public demo sites, for testing only (debug builds). Mount Orange has real courses and due items. */
    val demos = listOf(
        Site("موقع تجريبي: Mount Orange", "Demo site: Mount Orange", "https://school.moodledemo.net"),
        Site("موقع تجريبي: Sandbox", "Demo site: Sandbox", "https://sandbox.moodledemo.net"),
    )

    fun normalize(input: String): String {
        // https only: the password is sent to this address
        val u = input.trim().trimEnd('/').removePrefix("https://").removePrefix("http://")
        return "https://$u"
    }
}
