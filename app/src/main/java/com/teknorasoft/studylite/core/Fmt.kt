package com.teknorasoft.studylite.core

import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.URLSpan
import android.view.View
import androidx.core.text.BidiFormatter
import androidx.core.text.HtmlCompat
import androidx.core.text.TextDirectionHeuristicsCompat
import java.util.Locale

object Fmt {
    /** Moodle sends HTML in names and summaries; images are dropped (no data spent on them). */
    fun html(s: String?): String =
        if (s.isNullOrBlank()) "" else HtmlCompat.fromHtml(s, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().replace("\uFFFC", "").trim()

    /** html() that keeps its links tappable; open gets the address. */
    fun htmlLinks(s: String?, open: (String) -> Unit): CharSequence {
        if (s.isNullOrBlank()) return ""
        val t = SpannableStringBuilder(HtmlCompat.fromHtml(s, HtmlCompat.FROM_HTML_MODE_COMPACT))
        for (i in t.length - 1 downTo 0) if (t[i] == '\uFFFC') t.delete(i, i + 1)
        for (u in t.getSpans(0, t.length, URLSpan::class.java)) {
            val from = t.getSpanStart(u)
            val to = t.getSpanEnd(u)
            t.removeSpan(u)
            if (from < to) t.setSpan(link(u.url, open), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return t.trim()
    }

    fun link(url: String, open: (String) -> Unit) = object : URLSpan(url) {
        override fun onClick(widget: View) = open(url)
    }

    fun percent(p: Int): String = String.format(Locale.getDefault(), "%d%%", p)

    fun bytes(n: Long): String = when {
        n >= 1_000_000_000 -> String.format(Locale.US, "%.1f GB", n / 1e9)
        n >= 1_000_000 -> String.format(Locale.US, "%.1f MB", n / 1e6)
        n >= 1_000 -> String.format(Locale.US, "%d KB", n / 1000)
        else -> "$n B"
    }

    /** Keeps an LTR run (host name, code) in one piece inside Arabic text. */
    fun ltr(s: String): String = BidiFormatter.getInstance().unicodeWrap(s, TextDirectionHeuristicsCompat.LTR)

    /**
     * "a · b" in the app's reading direction. Each part is isolated, and a leading mark stops an English first part
     * from turning an Arabic line left-to-right (which put the course after the date).
     */
    fun join(vararg parts: String): String {
        val bf = BidiFormatter.getInstance()
        val mark = if (bf.isRtlContext) "‏" else "‎"
        return mark + parts.filter { it.isNotEmpty() }.joinToString(" · ") { bf.unicodeWrap(it) }
    }

    fun host(url: String): String = Uri.parse(url).host ?: url

    /** First letters of the first two words, for course tiles and site badges. */
    fun initials(name: String): String =
        name.split(Regex("\\s+")).filter { it.firstOrNull()?.isLetterOrDigit() == true }.take(2)
            .joinToString("") { (if (it.length > 3 && it.startsWith("ال")) it.drop(2) else it).take(1) }.uppercase()

    /** First name for "Hello, X": Arabic compound names (عبد الله, أبو بكر) keep both words. */
    fun firstName(full: String): String {
        val w = full.trim().split(Regex("\\s+"))
        return if (w.size > 1 && w[0] in setOf("عبد", "أبو", "ابو", "أم", "ام")) w[0] + " " + w[1] else w[0]
    }

    /** Lays out a mixed Arabic/English line in the app's reading direction, not by its first letter. */
    fun inUi(s: String): String = (if (BidiFormatter.getInstance().isRtlContext) "\u200F" else "\u200E") + s

    /** Moodle timestamps are seconds. */
    fun relative(epochSeconds: Long): CharSequence =
        DateUtils.getRelativeTimeSpanString(epochSeconds * 1000, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)

    fun dateTime(ctx: android.content.Context, epochSeconds: Long): String =
        DateUtils.formatDateTime(ctx, epochSeconds * 1000,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
}
