package com.podhaven.app.util

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Rolling plain-text app log (network, feed, download, playback). ~512 KB current file + one previous file.
 * Never logs auth tokens: query strings are stripped from URLs (Patreon links carry login keys).
 */
object AppLog {
    private const val MAX_BYTES = 512 * 1024
    private lateinit var dir: File
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.UK)
    private val lock = Any()

    private val current get() = File(dir, "podhaven.log")
    private val previous get() = File(dir, "podhaven.1.log")

    fun init(context: Context) {
        dir = File(context.filesDir, "logs").apply { mkdirs() }
    }

    fun i(tag: String, msg: String) = write("I", tag, msg, null)
    fun w(tag: String, msg: String, t: Throwable? = null) = write("W", tag, msg, t)
    fun e(tag: String, msg: String, t: Throwable? = null) = write("E", tag, msg, t)

    /** Hides query strings (tokens) and keeps URLs short. */
    fun url(u: String?): String = u?.substringBefore('?')?.let { if (it.length > 140) it.take(140) + "…" else it } ?: "null"

    private fun write(level: String, tag: String, msg: String, t: Throwable?) {
        Log.println(if (level == "E") Log.ERROR else if (level == "W") Log.WARN else Log.INFO, "Podhaven/$tag", msg)
        if (!::dir.isInitialized) return
        val line = buildString {
            append(fmt.format(Date())).append(' ').append(level).append(' ').append(tag).append(": ").append(msg)
            var c = t; var depth = 0
            while (c != null && depth < 4) {
                append("\n    ").append(if (depth == 0) "" else "caused by ").append(c.javaClass.name).append(": ").append(c.message)
                c.stackTrace.take(if (depth == 0) 6 else 3).forEach { append("\n      at ").append(it) }
                c = c.cause; depth++
            }
            append('\n')
        }
        synchronized(lock) {
            runCatching {
                if (current.length() > MAX_BYTES) { previous.delete(); current.renameTo(previous) }
                current.appendText(line)
            }
        }
    }

    /** Builds one file (device header + previous + current log) for sharing. */
    fun exportFile(context: Context, versionName: String): File = synchronized(lock) {
        val out = File(dir, "podhaven-log-export.txt")
        out.writeText(
            "Podhaven $versionName · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
                "${Build.MANUFACTURER} ${Build.MODEL} · exported ${fmt.format(Date())}\n\n",
        )
        if (previous.exists()) out.appendText(previous.readText())
        if (current.exists()) out.appendText(current.readText())
        out
    }

    /** Opens the share sheet with the exported log. */
    fun share(context: Context, versionName: String) {
        val f = exportFile(context, versionName)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Podhaven log")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(send, "Send Podhaven log")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
