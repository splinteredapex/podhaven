package com.podhaven.app.data.repo

import com.podhaven.app.data.db.AppDatabase
import com.podhaven.app.data.db.EpisodeWithPodcast
import com.podhaven.app.data.db.SmartPlaylist
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class PlaylistSort(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), SHORTEST("Shortest first"), LONGEST("Longest first") }

/** Suggested playlist, not saved yet. */
data class Suggestion(val playlist: SmartPlaylist, val why: String)

class Playlists(private val db: AppDatabase) {
    private val dao = db.playlists()

    fun matches(p: SmartPlaylist): Flow<List<EpisodeWithPodcast>> {
        val ids = p.showIds
        val since = if (p.maxAgeDays > 0) System.currentTimeMillis() - p.maxAgeDays * 86_400_000L else 0L
        return dao.observeMatches(
            allShows = ids.isEmpty(), ids = ids, fav = p.favouritesOnly, unplayed = p.unplayedOnly,
            downloaded = p.downloadedOnly, minMs = p.minMinutes * 60_000L, maxMs = p.maxMinutes * 60_000L, since = since,
        ).map { list ->
            val sorted = when (runCatching { PlaylistSort.valueOf(p.sort) }.getOrDefault(PlaylistSort.NEWEST)) {
                PlaylistSort.NEWEST -> list
                PlaylistSort.OLDEST -> list.sortedBy { it.episode.pubDate }
                PlaylistSort.SHORTEST -> list.sortedBy { if (it.episode.durationMs > 0) it.episode.durationMs else Long.MAX_VALUE }
                PlaylistSort.LONGEST -> list.sortedByDescending { it.episode.durationMs }
            }
            sorted.take(p.limit.coerceAtLeast(1))
        }
    }

    suspend fun matchesOnce(p: SmartPlaylist) = matches(p).first()

    /** Plain-English summary of a playlist's rules. */
    fun describe(p: SmartPlaylist, showTitles: Map<Long, String> = emptyMap()): String = buildList {
        val ids = p.showIds
        add(when {
            ids.size == 1 -> showTitles[ids[0]] ?: "1 show"
            ids.isNotEmpty() -> "${ids.size} shows"
            p.favouritesOnly -> "★ favourites"
            else -> "All shows"
        })
        if (ids.isNotEmpty() && p.favouritesOnly) add("★ only")
        if (p.unplayedOnly) add("unplayed")
        if (p.downloadedOnly) add("downloaded")
        if (p.minMinutes > 0 && p.maxMinutes > 0) add("${p.minMinutes}-${p.maxMinutes} min")
        else if (p.minMinutes > 0) add("over ${p.minMinutes} min")
        else if (p.maxMinutes > 0) add("under ${p.maxMinutes} min")
        if (p.maxAgeDays > 0) add(if (p.maxAgeDays == 1) "last 24 h" else "last ${p.maxAgeDays} days")
        add((runCatching { PlaylistSort.valueOf(p.sort) }.getOrDefault(PlaylistSort.NEWEST)).label.lowercase())
    }.joinToString(" · ")

    /** Seeds the built-in "Unplayed favourites" list once. */
    suspend fun seedDefaults(alreadySeeded: Boolean): Boolean {
        if (alreadySeeded) return false
        if (dao.all().none { it.name == UNPLAYED_FAVOURITES.name }) dao.insert(UNPLAYED_FAVOURITES)
        return true
    }

    /** Playlist ideas built from the user's own shows, favourites and listening. Only ideas with 3+ episodes. */
    suspend fun suggestions(): List<Suggestion> {
        val saved = dao.all().map { it.name.lowercase() }.toSet()
        val shows = db.podcasts().all()
        val favs = shows.filter { it.autoDownload }
        val stats = db.stats().observe().first()
        val ideas = mutableListOf<Suggestion>()
        if (favs.isNotEmpty()) ideas += Suggestion(UNPLAYED_FAVOURITES.copy(), "Everything new from your ${favs.size} ★ shows")
        ideas += Suggestion(SmartPlaylist(name = "Fresh this week", maxAgeDays = 7), "New episodes from the last 7 days")
        ideas += Suggestion(SmartPlaylist(name = "Quick listens", maxMinutes = 30, maxAgeDays = 60, sort = "SHORTEST"), "Under 30 minutes, good for short trips")
        ideas += Suggestion(SmartPlaylist(name = "Deep dives", minMinutes = 60, maxAgeDays = 60), "An hour or more, for long drives or bedtime")
        if (favs.isNotEmpty()) ideas += Suggestion(SmartPlaylist(name = "Favourites under 30 min", favouritesOnly = true, maxMinutes = 30), "Short ★ episodes")
        ideas += Suggestion(SmartPlaylist(name = "Ready offline", downloadedOnly = true), "Downloaded and unplayed: works in aeroplane mode")
        // Shows you listen to most (or favourites): a catch-up list each, oldest first.
        val listened = stats.map { it.podcastId }
        val catchUp = (listened + favs.map { it.id }).distinct().mapNotNull { id -> shows.firstOrNull { it.id == id } }.take(3)
        catchUp.forEach { s ->
            ideas += Suggestion(SmartPlaylist(name = "Catch up: ${s.title}", podcastIds = s.id.toString(), sort = "OLDEST"),
                "Unplayed ${s.title} in release order")
        }
        return ideas.filter { it.playlist.name.lowercase() !in saved && matchesOnce(it.playlist).size >= 3 }
    }

    companion object {
        val UNPLAYED_FAVOURITES = SmartPlaylist(name = "Unplayed favourites", favouritesOnly = true, unplayedOnly = true)
    }
}
