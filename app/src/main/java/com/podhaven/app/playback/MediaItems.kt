package com.podhaven.app.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.podhaven.app.data.db.EpisodeWithPodcast
import java.io.File

object MediaItems {
    const val ROOT = "root"
    const val QUEUE = "queue"
    const val DOWNLOADS = "downloads"
    const val RECENT = "recent"

    fun folder(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS)
                .build(),
        )
        .build()

    /** Builds a playable item, preferring the downloaded file. */
    fun episode(e: EpisodeWithPodcast): MediaItem {
        val ep = e.episode
        val uri: Uri = ep.localPath?.takeIf { ep.isDownloaded && File(it).exists() }?.let { Uri.fromFile(File(it)) }
            ?: ep.audioUrl.toUri()
        return MediaItem.Builder()
            .setMediaId(ep.id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(ep.title)
                    .setArtist(e.podcastTitle)
                    .setAlbumTitle(e.podcastTitle)
                    .setArtworkUri(e.art?.toUri())
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                    .setDurationMs(ep.durationMs.takeIf { it > 0 })
                    .build(),
            )
            .build()
    }
}
