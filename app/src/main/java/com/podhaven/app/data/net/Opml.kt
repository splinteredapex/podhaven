package com.podhaven.app.data.net

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

data class OpmlFeed(val title: String, val url: String)

object Opml {
    fun parse(input: InputStream): List<OpmlFeed> {
        val p = Xml.newPullParser()
        p.setInput(input, null)
        val out = mutableListOf<OpmlFeed>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name.equals("outline", true)) {
                val url = p.getAttributeValue(null, "xmlUrl") ?: p.getAttributeValue(null, "url")
                if (!url.isNullOrBlank()) {
                    out += OpmlFeed(p.getAttributeValue(null, "text") ?: p.getAttributeValue(null, "title") ?: url, url)
                }
            }
        }
        return out.distinctBy { it.url }
    }

    fun write(feeds: List<OpmlFeed>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<opml version=\"2.0\">\n  <head><title>Podhaven subscriptions</title></head>\n  <body>\n")
        feeds.forEach {
            append("    <outline type=\"rss\" text=\"${esc(it.title)}\" title=\"${esc(it.title)}\" xmlUrl=\"${esc(it.url)}\" />\n")
        }
        append("  </body>\n</opml>\n")
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
}
