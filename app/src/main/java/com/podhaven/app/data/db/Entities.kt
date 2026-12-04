package com.podhaven.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "podcasts", indices = [Index(value = ["feedUrl"], unique = true)])
data class Podcast(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val artworkUrl: String? = null,
    /** Favourite shows auto-download new episodes. */
    val autoDownload: Boolean = false,
    /** Per-show playback speed. */
    val playbackSpeed: Float = 1.0f,
    /** Per-show "keep latest N downloads"; null = use global setting. */
    val keepLatest: Int? = null,
    val lastRefreshed: Long = 0,
    val addedAt: Long = System.currentTimeMillis(),
    /** False for a show opened from Discover as a preview: hidden from Library until subscribed. */
    @androidx.room.ColumnInfo(defaultValue = "1") val subscribed: Boolean = true,
    /** Per-show skip silence: null = follow the global setting. */
    val skipSilence: Boolean? = null,
    /** Seconds to skip at the start / end of each episode (0 = off). */
    @androidx.room.ColumnInfo(defaultValue = "0") val introSkipSec: Int = 0,
    @androidx.room.ColumnInfo(defaultValue = "0") val outroSkipSec: Int = 0,
    /** HTTP validators from the last feed fetch, so unchanged feeds aren't downloaded again. */
    val etag: String? = null,
    val lastModified: String? = null,
)

object DownloadState {
    const val NONE = 0
    const val QUEUED = 1
    const val DOWNLOADING = 2
    const val DONE = 3
    const val FAILED = 4
}

@Entity(
    tableName = "episodes",
    foreignKeys = [ForeignKey(
        entity = Podcast::class, parentColumns = ["id"], childColumns = ["podcastId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("podcastId"), Index(value = ["podcastId", "guid"], unique = true), Index("pubDate")],
)
data class Episode(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val podcastId: Long,
    val guid: String,
    val title: String,
    val description: String = "",
    val audioUrl: String,
    val artworkUrl: String? = null,
    val pubDate: Long = 0,
    val durationMs: Long = 0,
    val fileSize: Long = 0,
    val positionMs: Long = 0,
    val played: Boolean = false,
    val lastPlayedAt: Long = 0,
    val downloadState: Int = DownloadState.NONE,
    val downloadProgress: Int = 0,
    val localPath: String? = null,
    val downloadedAt: Long = 0,
    /** Last download failure reason, shown to the user. */
    val downloadError: String? = null,
    /** Podcasting 2.0 chapters JSON URL, if the feed provides one. */
    val chaptersUrl: String? = null,
) {
    val isDownloaded get() = downloadState == DownloadState.DONE && localPath != null
}

/** "Up next" list. The currently playing episode is NOT in here. */
@Entity(
    tableName = "queue",
    foreignKeys = [ForeignKey(
        entity = Episode::class, parentColumns = ["id"], childColumns = ["episodeId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class QueueItem(
    @PrimaryKey val episodeId: Long,
    val position: Int,
)

/** Episode joined with its show, for lists. */
data class EpisodeWithPodcast(
    @androidx.room.Embedded val episode: Episode,
    @androidx.room.ColumnInfo(name = "pTitle") val podcastTitle: String,
    @androidx.room.ColumnInfo(name = "pArt") val podcastArt: String?,
    @androidx.room.ColumnInfo(name = "pSpeed") val podcastSpeed: Float,
) {
    val art get() = episode.artworkUrl ?: podcastArt
}

/** Lifetime listening per show. Kept after unsubscribing (title stored), so stats don't vanish. */
@Entity(tableName = "listen_stats")
data class ListenStat(
    @PrimaryKey val podcastId: Long,
    val title: String,
    /** Real time spent listening. */
    val listenedMs: Long = 0,
    /** Episode time covered; minus listenedMs = time saved by speed + skip silence. */
    val contentMs: Long = 0,
)

/** Rule-based ("smart") playlist. Episodes are worked out live from the rules, never stored. */
@Entity(tableName = "playlists")
data class SmartPlaylist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Comma-separated podcast ids; empty = all shows. */
    val podcastIds: String = "",
    val favouritesOnly: Boolean = false,
    val unplayedOnly: Boolean = true,
    val downloadedOnly: Boolean = false,
    /** Episode length limits in minutes; 0 = no limit. */
    val minMinutes: Int = 0,
    val maxMinutes: Int = 0,
    /** Only episodes published in the last N days; 0 = any age. */
    val maxAgeDays: Int = 0,
    /** NEWEST, OLDEST, SHORTEST, LONGEST */
    val sort: String = "NEWEST",
    val limit: Int = 100,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val showIds: List<Long> get() = podcastIds.split(',').mapNotNull { it.trim().toLongOrNull() }
}
