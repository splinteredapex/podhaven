package com.podhaven.app.ui

import androidx.core.text.HtmlCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    fun duration(ms: Long): String {
        if (ms <= 0) return ""
        val s = ms / 1000
        val h = s / 3600; val m = (s % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m} min"
    }

    fun clock(ms: Long): String {
        val s = (ms.coerceAtLeast(0)) / 1000
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    fun remaining(posMs: Long, durMs: Long): String =
        if (durMs <= 0 || posMs <= 0) duration(durMs) else "${duration(durMs - posMs)} left"

    fun date(ms: Long): String {
        if (ms <= 0) return ""
        val days = (System.currentTimeMillis() - ms) / 86_400_000L
        return when {
            days < 1 -> "Today"
            days < 2 -> "Yesterday"
            days < 7 -> "$days days ago"
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
        }
    }

    fun bytes(b: Long): String = when {
        b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.0f MB".format(b / (1L shl 20).toDouble())
        else -> "%.0f KB".format(b / 1024.0)
    }

    fun plain(html: String): String =
        HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()

    fun speed(f: Float): String = if (f % 1f == 0f) "${f.toInt()}×" else "${"%.2f".format(f).trimEnd('0')}×"
}
