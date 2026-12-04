package com.podhaven.app.data.repo

import com.podhaven.app.data.db.AppDatabase
import com.podhaven.app.data.db.Episode
import com.podhaven.app.data.db.EpisodeWithPodcast
import com.podhaven.app.data.db.Podcast
import com.podhaven.app.data.net.FeedParser
import com.podhaven.app.data.net.ParsedFeed
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.InputStream

data class FitResult(val previous: List<Long>, val removed: Int, val added: Int, val totalMs: Long)

class PodcastRepository(private val db: AppDatabase) {
    private val podcasts = db.podcasts()
    private val episodes = db.episodes()
    private val queue = db.queue()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ---------- Subscriptions ----------

    /** Subscribes to a feed (or returns the existing show). Returns the podcast id. */
    suspend fun subscribe(feedUrl: String, fallbackArt: String? = null): Long {
        val url = normalise(feedUrl)
        podcasts.byFeed(url)?.let { if (!it.subscribed) podcasts.update(it.copy(subscribed = true, addedAt = System.currentTimeMillis())); return it.id }
        return add(url, fallbackArt, subscribed = true)
    }

    /** Loads a show for preview without subscribing (or returns the existing row). */
    suspend fun preview(feedUrl: String, fallbackArt: String? = null): Long {
        val url = normalise(feedUrl)
        podcasts.byFeed(url)?.let { p ->
            // Open straight away; fresh episodes (and keeping the preview from clean-up) happen in the background.
            if (!p.subscribed) background.launch { runCatching { refresh(p) } }
            return p.id
        }
        return add(url, fallbackArt, subscribed = false)
    }

    suspend fun setSubscribed(podcastId: Long, on: Boolean) {
        podcasts.get(podcastId)?.let {
            podcasts.update(it.copy(subscribed = on, autoDownload = it.autoDownload && on,
                addedAt = if (on) System.currentTimeMillis() else it.addedAt, lastRefreshed = System.currentTimeMillis()))
        }
    }

    private suspend fun add(url: String, fallbackArt: String?, subscribed: Boolean): Long {
        val feed = FeedParser.fetch(url)
        val id = podcasts.insert(
            Podcast(
                feedUrl = url, title = feed.title, author = feed.author, description = feed.description,
                artworkUrl = feed.artworkUrl ?: fallbackArt, lastRefreshed = System.currentTimeMillis(), subscribed = subscribed,
            ),
        )
        val podcastId = if (id > 0) id else podcasts.byFeed(url)!!.id
        storeEpisodes(podcastId, feed)
        return podcastId
    }

    suspend fun unsubscribe(podcastId: Long) = podcasts.delete(podcastId)

    /** Favourite = auto-download. Favouriting a preview also subscribes to it. */
    suspend fun setAutoDownload(podcastId: Long, on: Boolean) {
        podcasts.get(podcastId)?.let { podcasts.update(it.copy(autoDownload = on, subscribed = it.subscribed || on)) }
    }

    suspend fun setSpeed(podcastId: Long, speed: Float) {
        podcasts.get(podcastId)?.let { podcasts.update(it.copy(playbackSpeed = speed)) }
    }

    suspend fun setShowPlayback(podcastId: Long, skipSilence: Boolean?, introSec: Int, outroSec: Int) {
        podcasts.get(podcastId)?.let { podcasts.update(it.copy(skipSilence = skipSilence, introSkipSec = introSec, outroSkipSec = outroSec)) }
    }

    suspend fun setKeepLatest(podcastId: Long, n: Int?) {
        podcasts.get(podcastId)?.let { podcasts.update(it.copy(keepLatest = n)) }
    }

    /** Refreshes one show. Returns ids of new episodes. */
    suspend fun refresh(podcast: Podcast, force: Boolean = false): List<Long> {
        val res = FeedParser.fetchIfChanged(podcast.feedUrl, podcast.etag.takeUnless { force }, podcast.lastModified.takeUnless { force })
        val feed = res.feed
        if (feed == null) {
            podcasts.get(podcast.id)?.let { podcasts.update(it.copy(lastRefreshed = System.currentTimeMillis())) }
            return emptyList()
        }
        val latest = podcasts.get(podcast.id) ?: podcast
        podcasts.update(
            latest.copy(
                title = feed.title, author = feed.author.ifBlank { latest.author },
                description = feed.description, artworkUrl = feed.artworkUrl ?: latest.artworkUrl,
                lastRefreshed = System.currentTimeMillis(), etag = res.etag, lastModified = res.lastModified,
            ),
        )
        return storeEpisodes(podcast.id, feed)
    }

    private suspend fun storeEpisodes(podcastId: Long, feed: ParsedFeed): List<Long> {
        // One transaction: screens watching the episode list re-read once, not once per episode.
        // updateMeta only writes rows whose details actually changed.
        return db.withTransaction { storeEpisodesTx(podcastId, feed) }
    }

    private suspend fun storeEpisodesTx(podcastId: Long, feed: ParsedFeed): List<Long> {
        val known = episodes.guidsFor(podcastId).toHashSet()
        val (existing, fresh) = feed.episodes.partition { it.guid in known }
        existing.forEach { episodes.updateMeta(podcastId, it.guid, it.title, it.description, it.audioUrl, it.durationMs, it.chaptersUrl) }
        val rows = fresh.map {
            Episode(
                podcastId = podcastId, guid = it.guid, title = it.title, description = it.description,
                audioUrl = it.audioUrl, artworkUrl = it.artworkUrl, pubDate = it.pubDate,
                durationMs = it.durationMs, fileSize = it.fileSize, chaptersUrl = it.chaptersUrl,
            )
        }
        return episodes.insertAll(rows).filter { it > 0 }
    }

    // ---------- Queue ----------

    suspend fun playNext(episodeId: Long) {
        val ids = queue.ids().filter { it != episodeId }
        queue.replace(listOf(episodeId) + ids)
    }

    suspend fun addToQueue(episodeId: Long) {
        val ids = queue.ids()
        if (episodeId !in ids) queue.replace(ids + episodeId)
    }

    suspend fun removeFromQueue(episodeId: Long) = queue.remove(episodeId)

    suspend fun reorderQueue(ids: List<Long>) = queue.replace(ids)

    suspend fun clearQueue() = queue.clear()

    /** Replaces the queue with these episodes; returns the first one to play now. */
    suspend fun playAll(ids: List<Long>): Long? {
        val first = ids.firstOrNull() ?: return null
        queue.replace(ids.drop(1))
        return first
    }

    suspend fun addAllToQueue(ids: List<Long>) {
        val cur = queue.ids()
        queue.replace(cur + ids.filter { it !in cur })
    }

    /** Listening time left in an episode at its show's speed. Unknown lengths are estimated from file size, else 45 min. */
    fun remainingMs(item: EpisodeWithPodcast): Long {
        val e = item.episode
        val dur = when {
            e.durationMs > 0 -> e.durationMs
            e.fileSize > 0 -> e.fileSize * 8 / 128   // ~128 kbps MP3 → ms
            else -> 45 * 60_000L
        }
        return ((dur - e.positionMs).coerceAtLeast(0) / item.podcastSpeed.coerceAtLeast(0.5f)).toLong()
    }

    /**
     * Fits "Up next" to a time budget (e.g. a sleep timer). Keeps episodes that START before the budget runs out
     * (so playback never stops early), drops the rest. With [fill], tops up with the newest unplayed episodes from
     * favourite shows (all shows if there are no favourites). Returns the previous queue, for undo.
     */
    suspend fun fitQueue(budgetMs: Long, fill: Boolean, currentId: Long?, offline: Boolean, source: List<EpisodeWithPodcast>? = null): FitResult {
        val before = queue.ids()
        val kept = mutableListOf<Long>()
        var acc = 0L
        for (item in queue.list()) {
            if (acc >= budgetMs) break
            if (item.episode.id == currentId) continue
            kept += item.episode.id; acc += remainingMs(item)
        }
        var added = 0
        if (fill && acc < budgetMs) {
            val exclude = currentId ?: -1
            val candidates = source?.filter { it.episode.id != exclude && !it.episode.played }
                ?: episodes.fillCandidates(true, exclude).ifEmpty { episodes.fillCandidates(false, exclude) }
            for (c in candidates) {
                if (acc >= budgetMs) break
                if (c.episode.id in kept || (offline && !c.episode.isDownloaded)) continue
                kept += c.episode.id; acc += remainingMs(c); added++
            }
        }
        queue.replace(kept)
        return FitResult(before, removed = before.count { it !in kept }, added = added, totalMs = acc)
    }

    /** Pops the head of the queue (used when an episode finishes). */
    suspend fun popQueue(): Long? {
        val ids = queue.ids()
        val head = ids.firstOrNull() ?: return null
        queue.remove(head)
        return head
    }

    // ---------- Played state ----------

    suspend fun markAllPlayed(podcastId: Long) = db.withTransaction {
        episodes.markAllPlayed(podcastId)
        queue.removeForPodcast(podcastId)
    }

    suspend fun setPlayed(episodeId: Long, played: Boolean) {
        episodes.setPlayed(episodeId, played)
        if (played) queue.remove(episodeId)
    }

    private fun normalise(url: String): String {
        val u = url.trim()
        return when {
            u.startsWith("feed://") -> "https://" + u.removePrefix("feed://")
            u.startsWith("http://") || u.startsWith("https://") -> u
            else -> "https://$u"
        }
    }
}
