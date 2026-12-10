package com.teknorasoft.studylite.ui

import android.content.Context
import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Session

/** School color after login, Moodle orange before. Text on it is picked by contrast. */
object Brand {
    private const val DARK = 0xFF282828.toInt()

    fun color(ctx: Context): Int = if (Session.brandColor != 0) Session.brandColor else ContextCompat.getColor(ctx, R.color.brand)

    /** White when it reads (>= min contrast), else near-black. */
    fun on(bg: Int, min: Double = 4.5): Int = if (ColorUtils.calculateContrast(Color.WHITE, bg or 0xFF000000.toInt()) >= min) Color.WHITE else DARK

    /** Course tile colors from the official app (core-course-image-background). */
    private val tiles = intArrayOf(
        0xFF81ECEC.toInt(), 0xFF74B9FF.toInt(), 0xFFA29BFE.toInt(), 0xFFDFE6E9.toInt(), 0xFF00B894.toInt(),
        0xFF0984E3.toInt(), 0xFFB2BEC3.toInt(), 0xFFFDCB6E.toInt(), 0xFFFD79A8.toInt(), 0xFF6C5CE7.toInt(),
    )

    fun tile(id: Int): Int = tiles[Math.abs(id) % tiles.size]

    /** Activity purpose colors (Moodle 4 activity icons). */
    fun purpose(modname: String): Int = when (modname) {
        "assign", "quiz", "lesson", "workshop" -> 0xFFEB66A2.toInt()
        "data", "glossary", "wiki" -> 0xFFF7634D.toInt()
        "forum", "chat", "choice", "feedback", "survey", "bigbluebuttonbn" -> 0xFF11A676.toInt()
        "lti" -> 0xFFA378FF.toInt()
        else -> 0xFF399BE2.toInt()
    }
}
