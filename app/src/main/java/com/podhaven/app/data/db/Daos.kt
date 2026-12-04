package com.podhaven.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

private const val EP_COLS = "e.*, p.title AS pTitle, p.artworkUrl AS pArt, p.playbackSpeed AS pSpeed"

/** Same as EP_COLS but without show notes: lists never show them, and they can be tens of KB per episode. */
private const val LIST_COLS = "e.id, e.podcastId, e.guid, e.title, '' AS description, e.audioUrl, e.artworkUrl, e.pubDate, " +
    "e.durationMs, e.fileSize, e.positionMs, e.played, e.lastPlayedAt, e.downloadState, e.downloadProgress, e.localPath, " +
    "e.downloadedAt, e.downloadError, e.chaptersUrl, p.title AS pTitle, p.artworkUrl AS pArt, p.playbackSpeed AS pSpeed"

@Dao
interface PodcastDao {
    @Query("SELECT * FROM podcasts WHERE subscribed = 1 ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<Podcast>>

    @Query("SELECT * FROM podcasts WHERE subscribed = 1")
    suspend fun all(): List<Podcast>

    /** Previews (not subscribed) untouched since :before, with nothing downloaded or queued: safe to drop. */
    @Query("DELETE FROM podcasts WHERE subscribed = 0 AND lastRefreshed < :before AND id NOT IN (SELECT podcastId FROM episodes WHERE downloadState != 0 OR id IN (SELECT episodeId FROM queue))")
    suspend fun deleteStalePreviews(before: Long)

    @Query("SELECT * FROM podcasts WHERE id = :id")
    fun observe(id: Long): Flow<Podcast?>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    suspend fun get(id: Long): Podcast?

    @Query("SELECT * FROM podcasts WHERE feedUrl = :url")
    suspend fun byFeed(url: String): Podcast?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(p: Podcast): Long

    @Update suspend fun update(p: Podcast)

    @Query("DELETE FROM podcasts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT feedUrl FROM podcasts WHERE subscribed = 1")
    fun observeFeedUrls(): Flow<List<String>>
}

@Dao
interface EpisodeDao {
    /** One page-window of a show's episodes (newest first); the screen grows [limit] as you scroll. */
    @Query("SELECT $LIST_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.podcastId = :podcastId " +
        "AND (:hidePlayed = 0 OR e.played = 0) AND (:downloadedOnly = 0 OR e.downloadState = 3) ORDER BY e.pubDate DESC LIMIT :limit")
    fun observeForPodcast(podcastId: Long, hidePlayed: Boolean, downloadedOnly: Boolean, limit: Int): Flow<List<EpisodeWithPodcast>>

    @Query("SELECT COUNT(*) FROM episodes e WHERE e.podcastId = :podcastId AND (:hidePlayed = 0 OR e.played = 0) AND (:downloadedOnly = 0 OR e.downloadState = 3)")
    fun observeCountForPodcast(podcastId: Long, hidePlayed: Boolean, downloadedOnly: Boolean): Flow<Int>

    @Query("SELECT COUNT(*) FROM episodes WHERE podcastId = :podcastId")
    fun observeTotalForPodcast(podcastId: Long): Flow<Int>

    /** Shows with at least one downloaded episode: the ones still usable offline. */
    @Query("SELECT DISTINCT podcastId FROM episodes WHERE downloadState = 3")
    fun observeShowsWithDownloads(): Flow<List<Long>>

    @Query("UPDATE episodes SET played = 1, positionMs = 0 WHERE podcastId = :podcastId AND played = 0")
    suspend fun markAllPlayed(podcastId: Long)

    @Query("SELECT description FROM episodes WHERE id = :id")
    suspend fun description(id: Long): String?

    @Query("SELECT $LIST_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.played = 0 AND p.subscribed = 1 ORDER BY e.pubDate DESC LIMIT 200")
    fun observeLatestUnplayed(): Flow<List<EpisodeWithPodcast>>

    @Query("SELECT $LIST_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.downloadState IN (1,2,3,4) ORDER BY e.downloadState = 3, e.downloadedAt DESC")
    fun observeDownloads(): Flow<List<EpisodeWithPodcast>>

    @Query("SELECT $LIST_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.lastPlayedAt > 0 AND e.played = 0 ORDER BY e.lastPlayedAt DESC LIMIT 20")
    fun observeInProgress(): Flow<List<EpisodeWithPodcast>>

    @Query("SELECT $EP_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.id = :id")
    suspend fun getWithPodcast(id: Long): EpisodeWithPodcast?

    @Query("SELECT $EP_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.id = :id")
    fun observeWithPodcast(id: Long): Flow<EpisodeWithPodcast?>

    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun get(id: Long): Episode?

    @Query("SELECT guid FROM episodes WHERE podcastId = :podcastId")
    suspend fun guidsFor(podcastId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<Episode>): List<Long>

    @Query("UPDATE episodes SET title = :title, description = :desc, audioUrl = :url, chaptersUrl = :chapters, durationMs = CASE WHEN :dur > 0 THEN :dur ELSE durationMs END WHERE podcastId = :podcastId AND guid = :guid " +
        "AND (title != :title OR description != :desc OR audioUrl != :url OR IFNULL(chaptersUrl, '') != IFNULL(:chapters, '') OR (:dur > 0 AND durationMs != :dur))")
    suspend fun updateMeta(podcastId: Long, guid: String, title: String, desc: String, url: String, dur: Long, chapters: String?)

    @Query("UPDATE episodes SET positionMs = :pos, durationMs = CASE WHEN :dur > 0 THEN :dur ELSE durationMs END, lastPlayedAt = :now WHERE id = :id")
    suspend fun savePosition(id: Long, pos: Long, dur: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE episodes SET played = :played, positionMs = CASE WHEN :played THEN 0 ELSE positionMs END WHERE id = :id")
    suspend fun setPlayed(id: Long, played: Boolean)

    @Query("UPDATE episodes SET downloadState = :state, downloadProgress = :progress WHERE id = :id")
    suspend fun setDownloadState(id: Long, state: Int, progress: Int = 0)

    @Query("UPDATE episodes SET downloadError = :error WHERE id = :id")
    suspend fun setDownloadError(id: Long, error: String?)

    @Query("UPDATE episodes SET downloadState = 3, downloadProgress = 100, localPath = :path, downloadedAt = :now, fileSize = :size WHERE id = :id")
    suspend fun setDownloaded(id: Long, path: String, size: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE episodes SET downloadState = 0, downloadProgress = 0, localPath = NULL, downloadedAt = 0 WHERE id = :id")
    suspend fun clearDownload(id: Long)

    @Query("SELECT * FROM episodes WHERE downloadState = 3")
    suspend fun allDownloaded(): List<Episode>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND downloadState = 3 ORDER BY pubDate DESC")
    suspend fun downloadedFor(podcastId: Long): List<Episode>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND played = 0 ORDER BY pubDate DESC LIMIT :n")
    suspend fun latestUnplayed(podcastId: Long, n: Int): List<Episode>

    @Query("SELECT * FROM episodes WHERE downloadState IN (1,2)")
    suspend fun pendingDownloads(): List<Episode>

    @Query("SELECT $EP_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.downloadState = 3 ORDER BY e.pubDate DESC")
    suspend fun downloadedWithPodcast(): List<EpisodeWithPodcast>

    /** Unplayed episodes not already queued, newest first: used to fill the queue up to a sleep timer. */
    @Query("SELECT $LIST_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.played = 0 AND p.subscribed = 1 AND (:favOnly = 0 OR p.autoDownload = 1) AND e.id != :excludeId AND e.id NOT IN (SELECT episodeId FROM queue) ORDER BY e.pubDate DESC LIMIT 200")
    suspend fun fillCandidates(favOnly: Boolean, excludeId: Long): List<EpisodeWithPodcast>

    @Query("SELECT $EP_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE e.lastPlayedAt > 0 ORDER BY e.lastPlayedAt DESC LIMIT 20")
    suspend fun recent(): List<EpisodeWithPodcast>
}

@Dao
abstract class QueueDao {
    @Query("SELECT $LIST_COLS FROM queue q JOIN episodes e ON e.id = q.episodeId JOIN podcasts p ON p.id = e.podcastId ORDER BY q.position")
    abstract fun observe(): Flow<List<EpisodeWithPodcast>>

    @Query("SELECT e.*, p.title AS pTitle, p.artworkUrl AS pArt, p.playbackSpeed AS pSpeed FROM queue q JOIN episodes e ON e.id = q.episodeId JOIN podcasts p ON p.id = e.podcastId ORDER BY q.position")
    abstract suspend fun list(): List<EpisodeWithPodcast>

    @Query("SELECT episodeId FROM queue ORDER BY position")
    abstract suspend fun ids(): List<Long>

    @Query("SELECT episodeId FROM queue ORDER BY position")
    abstract fun observeIds(): Flow<List<Long>>

    @Query("DELETE FROM queue")
    abstract suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(items: List<QueueItem>)

    @Query("DELETE FROM queue WHERE episodeId IN (SELECT id FROM episodes WHERE podcastId = :podcastId)")
    abstract suspend fun removeForPodcast(podcastId: Long)

    @Query("DELETE FROM queue WHERE episodeId = :id")
    abstract suspend fun remove(id: Long)

    /** Rewrites the whole queue in the given order. */
    @Transaction
    open suspend fun replace(ids: List<Long>) {
        clear()
        insertAll(ids.distinct().mapIndexed { i, id -> QueueItem(id, i) })
    }
}

@Dao
abstract class StatsDao {
    @Query("SELECT * FROM listen_stats ORDER BY listenedMs DESC")
    abstract fun observe(): Flow<List<ListenStat>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertIgnore(s: ListenStat)

    @Query("UPDATE listen_stats SET title = :title, listenedMs = listenedMs + :listened, contentMs = contentMs + :content WHERE podcastId = :podcastId")
    abstract suspend fun bump(podcastId: Long, title: String, listened: Long, content: Long)

    @Transaction
    open suspend fun add(podcastId: Long, title: String, listened: Long, content: Long) {
        insertIgnore(ListenStat(podcastId, title))
        bump(podcastId, title, listened, content)
    }

    @Query("DELETE FROM listen_stats")
    abstract suspend fun clear()
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt")
    fun observeAll(): Flow<List<SmartPlaylist>>

    @Query("SELECT * FROM playlists ORDER BY createdAt")
    suspend fun all(): List<SmartPlaylist>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observe(id: Long): Flow<SmartPlaylist?>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun get(id: Long): SmartPlaylist?

    @Insert suspend fun insert(p: SmartPlaylist): Long
    @Update suspend fun update(p: SmartPlaylist)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    /** Candidate episodes for a playlist; sort and limit are applied in Kotlin. */
    @Query(
        "SELECT $LIST_COLS FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE " +
            "p.subscribed = 1 AND (:allShows = 1 OR e.podcastId IN (:ids)) AND (:fav = 0 OR p.autoDownload = 1) AND (:unplayed = 0 OR e.played = 0) " +
            "AND (:downloaded = 0 OR e.downloadState = 3) AND (:minMs = 0 OR e.durationMs >= :minMs) " +
            "AND (:maxMs = 0 OR (e.durationMs > 0 AND e.durationMs <= :maxMs)) AND (:since = 0 OR e.pubDate >= :since) " +
            "ORDER BY e.pubDate DESC LIMIT 1000",
    )
    fun observeMatches(
        allShows: Boolean, ids: List<Long>, fav: Boolean, unplayed: Boolean, downloaded: Boolean,
        minMs: Long, maxMs: Long, since: Long,
    ): Flow<List<EpisodeWithPodcast>>
}
