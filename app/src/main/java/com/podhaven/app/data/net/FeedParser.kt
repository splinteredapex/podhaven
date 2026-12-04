package com.podhaven.app.data.net

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale

data class ParsedFeed(
    val title: String,
    val author: String,
    val description: String,
    val artworkUrl: String?,
    val episodes: List<ParsedEpisode>,
)

data class ParsedEpisode(
    val guid: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val artworkUrl: String?,
    val pubDate: Long,
    val durationMs: Long,
    val fileSize: Long,
    val chaptersUrl: String? = null,
)

/** Result of a conditional fetch: feed == null means "not modified since last time". */
data class FetchResult(val feed: ParsedFeed?, val etag: String?, val lastModified: String?)

object FeedParser {

    /** Conditional GET: sends ETag / Last-Modified so an unchanged feed costs a few hundred bytes. */
    suspend fun fetchIfChanged(url: String, etag: String?, lastModified: String?): FetchResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).apply {
                etag?.let { header("If-None-Match", it) }
                lastModified?.let { header("If-Modified-Since", it) }
            }.build()
            Http.client.newCall(req).execute().use { r ->
                if (r.code == 304) {
                    com.podhaven.app.util.AppLog.i("Feed", "Unchanged ${com.podhaven.app.util.AppLog.url(url)}")
                    return@withContext FetchResult(null, etag, lastModified)
                }
                if (!r.isSuccessful) error("Feed returned HTTP ${r.code}")
                val feed = parse(r.body!!.byteStream())
                com.podhaven.app.util.AppLog.i("Feed", "OK ${com.podhaven.app.util.AppLog.url(url)}: ${feed.episodes.size} episodes")
                FetchResult(feed, r.header("ETag"), r.header("Last-Modified"))
            }
        } catch (e: Exception) {
            com.podhaven.app.util.AppLog.e("Feed", "Failed ${com.podhaven.app.util.AppLog.url(url)}", e)
            throw e
        }
    }

    suspend fun fetch(url: String): ParsedFeed = withContext(Dispatchers.IO) {
        try {
            Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) error("Feed returned HTTP ${r.code}")
                parse(r.body!!.byteStream()).also {
                    com.podhaven.app.util.AppLog.i("Feed", "OK ${com.podhaven.app.util.AppLog.url(url)}: ${it.episodes.size} episodes")
                }
            }
        } catch (e: Exception) {
            com.podhaven.app.util.AppLog.e("Feed", "Failed ${com.podhaven.app.util.AppLog.url(url)}", e)
            throw e
        }
    }

    fun parse(input: InputStream): ParsedFeed {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)

        var title = ""; var author = ""; var desc = ""; var art: String? = null
        val episodes = mutableListOf<ParsedEpisode>()

        var inItem = false
        var eGuid = ""; var eTitle = ""; var eDesc = ""; var eUrl = ""; var eArt: String? = null
        var eDate = 0L; var eDur = 0L; var eSize = 0L; var eChapters: String? = null
        var inImage = false

        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    val n = p.name.lowercase()
                    if (n == "item" || n == "entry") {
                        inItem = true
                        eGuid = ""; eTitle = ""; eDesc = ""; eUrl = ""; eArt = null; eDate = 0; eDur = 0; eSize = 0; eChapters = null
                        continue
                    }
                    if (!inItem) {
                        when (n) {
                            "image" -> inImage = true
                            "title" -> if (!inImage && title.isEmpty()) title = text(p)
                            "url" -> if (inImage && art == null) art = text(p)
                            "itunes:image" -> p.getAttributeValue(null, "href")?.let { art = it }
                            "itunes:author" -> author = text(p)
                            "description", "itunes:summary" -> if (desc.isEmpty()) desc = text(p)
                        }
                    } else {
                        when (n) {
                            "title" -> eTitle = text(p)
                            "guid", "id" -> eGuid = text(p)
                            "description", "content:encoded", "itunes:summary", "summary" ->
                                text(p).let { if (it.length > eDesc.length) eDesc = it }
                            "pubdate", "published" -> eDate = parseDate(text(p))
                            "itunes:duration" -> eDur = parseDuration(text(p))
                            "itunes:image" -> p.getAttributeValue(null, "href")?.let { eArt = it }
                            "podcast:chapters" -> p.getAttributeValue(null, "url")?.let { eChapters = it }
                            "enclosure" -> {
                                val type = p.getAttributeValue(null, "type") ?: ""
                                val u = p.getAttributeValue(null, "url")
                                if (u != null && (eUrl.isEmpty() || type.startsWith("audio"))) {
                                    eUrl = u
                                    eSize = p.getAttributeValue(null, "length")?.toLongOrNull() ?: 0
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val n = p.name.lowercase()
                    if (n == "image") inImage = false
                    if ((n == "item" || n == "entry") && inItem) {
                        inItem = false
                        if (eUrl.isNotBlank()) {
                            episodes += ParsedEpisode(
                                guid = eGuid.ifBlank { eUrl }, title = eTitle.ifBlank { "Untitled episode" },
                                description = eDesc, audioUrl = eUrl, artworkUrl = eArt,
                                pubDate = eDate, durationMs = eDur, fileSize = eSize, chaptersUrl = eChapters,
                            )
                        }
                    }
                }
            }
        }
        return ParsedFeed(title.ifBlank { "Untitled podcast" }, author, desc, art, episodes)
    }

    private fun text(p: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (p.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> sb.append(p.text)
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return sb.toString().trim()
    }

    private val dateFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z", "dd MMM yyyy HH:mm:ss Z", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
    )

    fun parseDate(s: String): Long {
        val t = s.trim()
        for (f in dateFormats) {
            runCatching { return SimpleDateFormat(f, Locale.US).parse(t)!!.time }
        }
        return 0
    }

    fun parseDuration(s: String): Long {
        val parts = s.trim().split(":").mapNotNull { it.trim().toDoubleOrNull() }
        if (parts.isEmpty()) return 0
        val secs = parts.fold(0.0) { acc, v -> acc * 60 + v }
        return (secs * 1000).toLong()
    }
}
