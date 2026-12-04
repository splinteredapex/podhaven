package com.podhaven.app.data.net

/**
 * Patreon private feeds (patreon.com/rss/...?auth=...) work like any RSS feed, but their audio links are signed and
 * expire. When a download or stream is refused, the feed is refreshed to pick up fresh links and the request retried.
 */
object Patreon {
    fun isPatreon(feedUrl: String): Boolean =
        runCatching { java.net.URI(feedUrl.trim()).host.orEmpty().lowercase() }.getOrDefault("")
            .let { it == "patreon.com" || it.endsWith(".patreon.com") }

    /** HTTP codes that mean "this signed link has expired, fetch a fresh one". */
    fun isExpiredLink(code: Int) = code == 401 || code == 403 || code == 410
}
