package com.teknorasoft.studylite.mod

import android.content.Context
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.core.Updater
import com.teknorasoft.studylite.ui.UpdateActivity
import com.teknorasoft.studylite.ui.ScreenActivity
import com.teknorasoft.studylite.ui.WebFragment
import org.json.JSONObject

/**
 * Opens an activity. A native screen exists when the class mod.<modname>.ModFragment exists
 * (e.g. mod/assign/ModFragment.kt); otherwise the activity's page opens in WebFragment.
 *
 * ModFragment arguments: "module" = module JSON string, "courseid" = Int.
 * The module JSON always has: id (course module id), modname, name, url. It may also have instance and the
 * full core_course_get_contents fields (contents, description, completiondata...). Fetch the rest by id when missing.
 */
object ModRouter {
    private const val PKG = "com.teknorasoft.studylite.mod"

    @Suppress("UNCHECKED_CAST")
    fun screen(modname: String): Class<out Fragment>? =
        try { Class.forName("$PKG.$modname.ModFragment") as Class<out Fragment> } catch (e: ClassNotFoundException) { null }

    fun open(ctx: Context, module: JSONObject, courseId: Int, crumb: CharSequence? = null) {
        if (Updater.required) return UpdateActivity.open(ctx)
        val title = Fmt.html(module.optString("name"))
        val cls = screen(module.optString("modname"))
        if (cls != null) {
            ScreenActivity.open(ctx, title, cls, bundleOf("module" to module.toString(), "courseid" to courseId), crumb)
        } else {
            val url = module.optString("url")
            if (url.isNotEmpty()) ScreenActivity.open(ctx, title, WebFragment::class.java, WebFragment.args(url), crumb)
        }
    }

    /** Localized type name from strings mod_<modname>, else the raw name. */
    fun label(ctx: Context, modname: String): String {
        val id = ctx.resources.getIdentifier("mod_$modname", "string", ctx.packageName)
        return if (id != 0) ctx.getString(id) else modname
    }
}
