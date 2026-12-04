package com.podhaven.app.playback

import com.podhaven.app.data.db.Episode
import com.podhaven.app.data.net.Http
import com.podhaven.app.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile

data class Chapter(val startMs: Long, val title: String)

/** Chapters from Podcasting 2.0 JSON (feed) or ID3v2 CHAP frames (in the audio file). Cached per episode. */
object Chapters {
    private val cache = HashMap<Long, List<Chapter>>()

    /** [online] false: only reads the downloaded file, never the network (and doesn't cache an empty answer). */
    suspend fun forEpisode(ep: Episode, online: Boolean = true): List<Chapter> = withContext(Dispatchers.IO) {
        synchronized(cache) { cache[ep.id] }?.let { return@withContext it }
        if (!online) {
            val local = ep.localPath?.let(::File)?.takeIf { ep.isDownloaded && it.exists() } ?: return@withContext emptyList()
            return@withContext runCatching { fromId3(ep) }.getOrDefault(emptyList()).filter { it.title.isNotBlank() }.sortedBy { it.startMs }
                .also { if (it.isNotEmpty() && local.exists()) synchronized(cache) { cache[ep.id] = it } }
        }
        val list = runCatching { ep.chaptersUrl?.let { fromJson(it) } }.onFailure { AppLog.w("Chapters", "JSON failed", it) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: runCatching { fromId3(ep) }.onFailure { AppLog.w("Chapters", "ID3 failed", it) }.getOrNull()
            ?: emptyList()
        val sorted = list.filter { it.title.isNotBlank() }.sortedBy { it.startMs }
        synchronized(cache) { cache[ep.id] = sorted }
        sorted
    }

    private fun fromJson(url: String): List<Chapter> {
        Http.quick.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val arr = JSONObject(r.body!!.string()).optJSONArray("chapters") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                if (o.has("toc") && !o.optBoolean("toc", true)) return@mapNotNull null
                Chapter((o.optDouble("startTime", 0.0) * 1000).toLong(), o.optString("title"))
            }
        }
    }

    /** Reads only the ID3v2 tag: from the downloaded file, or via HTTP Range requests for streams. */
    private fun fromId3(ep: Episode): List<Chapter> {
        val local = ep.localPath?.let(::File)?.takeIf { ep.isDownloaded && it.exists() }
        val tag: ByteArray = if (local != null) {
            RandomAccessFile(local, "r").use { f ->
                val head = ByteArray(10); f.readFully(head)
                val size = id3Size(head) ?: return emptyList()
                ByteArray(size).also { f.readFully(it) }
            }
        } else {
            val head = range(ep.audioUrl, 0, 9) ?: return emptyList()
            val size = id3Size(head) ?: return emptyList()
            if (size > 8_000_000) return emptyList()
            range(ep.audioUrl, 10, 10L + size - 1) ?: return emptyList()
        }
        return parseChap(tag)
    }

    private fun range(url: String, from: Long, to: Long): ByteArray? =
        Http.quick.newCall(Request.Builder().url(url).header("Range", "bytes=$from-$to").build()).execute().use { r ->
            if (r.code != 206) return null
            r.body?.byteStream()?.use { it.readNBytesCompat((to - from + 1).toInt()) }
        }

    private fun InputStream.readNBytesCompat(n: Int): ByteArray {
        val out = ByteArray(n); var off = 0
        while (off < n) { val k = read(out, off, n - off); if (k < 0) break; off += k }
        return if (off == n) out else out.copyOf(off)
    }

    private var version = 4

    private fun id3Size(h: ByteArray): Int? {
        if (h.size < 10 || h[0] != 'I'.code.toByte() || h[1] != 'D'.code.toByte() || h[2] != '3'.code.toByte()) return null
        version = h[3].toInt()
        return syncsafe(h, 6)
    }

    private fun syncsafe(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0x7f) shl 21) or ((b[o + 1].toInt() and 0x7f) shl 14) or ((b[o + 2].toInt() and 0x7f) shl 7) or (b[o + 3].toInt() and 0x7f)

    private fun int32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xff) shl 24) or ((b[o + 1].toInt() and 0xff) shl 16) or ((b[o + 2].toInt() and 0xff) shl 8) or (b[o + 3].toInt() and 0xff)

    private fun frameSize(b: ByteArray, o: Int) = if (version >= 4) syncsafe(b, o) else int32(b, o)

    private fun parseChap(tag: ByteArray): List<Chapter> {
        val out = mutableListOf<Chapter>()
        var i = 0
        while (i + 10 <= tag.size) {
            val id = String(tag, i, 4, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val size = frameSize(tag, i + 4)
            if (size <= 0 || i + 10 + size > tag.size) break
            if (id == "CHAP") out += parseChapFrame(tag, i + 10, size) ?: Chapter(0, "")
            i += 10 + size
        }
        return out.filter { it.title.isNotBlank() }
    }

    private fun parseChapFrame(b: ByteArray, start: Int, size: Int): Chapter? {
        var p = start
        val end = start + size
        while (p < end && b[p] != 0.toByte()) p++   // element id
        p++
        if (p + 16 > end) return null
        val startMs = int32(b, p).toLong()
        p += 16
        var title = ""
        while (p + 10 <= end) {
            val id = String(b, p, 4, Charsets.ISO_8859_1)
            val fs = frameSize(b, p + 4)
            if (fs <= 0 || p + 10 + fs > end) break
            if (id == "TIT2") title = text(b, p + 10, fs)
            p += 10 + fs
        }
        return Chapter(startMs, title)
    }

    private fun text(b: ByteArray, o: Int, n: Int): String {
        val cs = when (b[o].toInt()) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        return String(b, o + 1, n - 1, cs).trim('\u0000', ' ')
    }
}
