package com.teknorasoft.studylite.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class WifiOnlyException : IOException("wifi only")

/** Downloads course files into app storage, resuming after a cut. */
object Files {
    fun dir(ctx: Context) = File(ctx.filesDir, "downloads").apply { mkdirs() }

    fun local(ctx: Context, fileUrl: String, name: String): File =
        File(dir(ctx), Integer.toHexString(fileUrl.hashCode()) + "_" + name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))

    @Suppress("DEPRECATION") // activeNetworkInfo is the only option on API 21-22
    fun onWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.activeNetworkInfo?.type == ConnectivityManager.TYPE_WIFI
    }

    /** Returns the finished file. onProgress(done, total) runs on the IO thread; total is -1 when unknown. */
    suspend fun download(ctx: Context, fileUrl: String, name: String, onProgress: (Long, Long) -> Unit = { _, _ -> }): File =
        withContext(Dispatchers.IO) {
            val out = local(ctx, fileUrl, name)
            if (out.exists()) return@withContext out
            if (Updater.required) throw UpdateRequiredException()
            if (Session.wifiOnly && !onWifi(ctx)) throw WifiOnlyException()
            val part = File(out.path + ".part")
            val have = if (part.exists()) part.length() else 0L
            val req = Request.Builder().url(Api.fileUrl(fileUrl)).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
            Api.http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val append = r.code == 206
                val body = r.body ?: throw IOException("empty")
                val total = if (body.contentLength() > 0) body.contentLength() + (if (append) have else 0) else -1
                var done = if (append) have else 0L
                FileOutputStream(part, append).use { os ->
                    val buf = ByteArray(16 * 1024)
                    body.byteStream().use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n)
                            done += n
                            onProgress(done, total)
                        }
                    }
                }
            }
            if (!part.renameTo(out)) throw IOException("rename failed")
            out
        }

    /** Opens a downloaded file in another app. Returns false when no app can open it. */
    fun open(ctx: Context, file: File): Boolean {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
        return try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /** Where the phone's download service saves files offered by a web page (Links.download). Null: no shared storage now. */
    private fun pageDir(ctx: Context): File? = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)

    fun usedBytes(ctx: Context): Long = listOfNotNull(dir(ctx), pageDir(ctx))
        .sumOf { d -> d.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    fun wipe(ctx: Context) {
        dir(ctx).deleteRecursively()
        pageDir(ctx)?.deleteRecursively()
    }
}
