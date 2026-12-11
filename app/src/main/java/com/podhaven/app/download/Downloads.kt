package com.podhaven.app.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.podhaven.app.data.db.AppDatabase
import com.podhaven.app.data.db.DownloadState
import com.podhaven.app.data.prefs.SettingsStore
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.TimeUnit

class Downloads(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val nowPlaying: StateFlow<Long?>,
) {
    private val wm get() = WorkManager.getInstance(context)
    val dir: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "episodes").apply { mkdirs() }

    private fun workName(id: Long) = "dl-$id"

    /** @param auto true for automatic downloads, which honour the Wi-Fi-only setting. */
    suspend fun enqueue(episodeId: Long, auto: Boolean = false) {
        val ep = db.episodes().get(episodeId) ?: return
        if (ep.isDownloaded) return
        val wifiOnly = auto && settings.current().wifiOnlyDownloads
        db.episodes().setDownloadState(episodeId, DownloadState.QUEUED)
        db.episodes().setDownloadError(episodeId, null)
        com.podhaven.app.util.AppLog.i("Download", "Queued #$episodeId auto=$auto wifiOnly=$wifiOnly")
        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to episodeId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .addTag(DownloadWorker.TAG)
            .build()
        wm.enqueueUniqueWork(workName(episodeId), ExistingWorkPolicy.KEEP, req)
    }

    suspend fun cancel(episodeId: Long) {
        wm.cancelUniqueWork(workName(episodeId))
        File(dir, "$episodeId.part").delete()
        db.episodes().clearDownload(episodeId)
    }

    suspend fun delete(episodeId: Long) {
        if (episodeId == nowPlaying.value) return
        val ep = db.episodes().get(episodeId) ?: return
        ep.localPath?.let { File(it).delete() }
        db.episodes().clearDownload(episodeId)
    }

    fun usedBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0

    /** Smart storage rules: auto-delete played, keep latest N per show, storage cap. */
    suspend fun applyStorageRules() {
        val s = settings.current()
        val protected = db.queue().ids().toHashSet().apply { nowPlaying.value?.let { add(it) } }
        val downloaded = db.episodes().allDownloaded()

        if (s.autoDeletePlayed) {
            downloaded.filter { it.played && it.id !in protected }.forEach { delete(it.id) }
        }

        val shows = db.podcasts().all().associateBy { it.id }
        db.episodes().allDownloaded().groupBy { it.podcastId }.forEach { (pid, eps) ->
            val keep = shows[pid]?.keepLatest ?: s.keepLatestPerShow
            if (keep <= 0) return@forEach
            eps.sortedByDescending { it.pubDate }.drop(keep)
                .filter { it.id !in protected }
                .forEach { delete(it.id) }
        }

        val cap = s.storageCapMb.toLong() * 1024 * 1024
        if (cap > 0) {
            var used = usedBytes()
            if (used > cap) {
                val victims = db.episodes().allDownloaded()
                    .filter { it.id !in protected }
                    .sortedWith(compareByDescending<com.podhaven.app.data.db.Episode> { it.played }.thenBy { it.pubDate })
                for (v in victims) {
                    if (used <= cap) break
                    used -= v.localPath?.let { File(it).length() } ?: 0
                    delete(v.id)
                }
            }
        }
    }

    /** Re-enqueue anything left half-done by a crash or reboot. */
    suspend fun resumePending() {
        db.episodes().pendingDownloads().forEach { enqueue(it.id) }
    }

    fun schedulePeriodicRefresh(hours: Int) {
        val req = PeriodicWorkRequestBuilder<RefreshWorker>(hours.coerceAtLeast(1).toLong(), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /**
     * Refresh on app open / return, so Library is never stale. Skipped offline, and when feeds were
     * checked in the last [minAgeMs] (by this, pull-to-refresh or the periodic job).
     */
    fun refreshIfStale(isOffline: Boolean, minAgeMs: Long = 5 * 60_000L) {
        if (isOffline) return
        val last = context.getSharedPreferences("app", Context.MODE_PRIVATE).getLong(LAST_REFRESH, 0L)
        if (System.currentTimeMillis() - last < minAgeMs) return
        refreshNow()
    }

    fun refreshNow() {
        wm.enqueueUniqueWork(
            "refresh-now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    companion object {
        /** Prefs key ("app" file): when every feed was last checked. Written by RefreshWorker. */
        const val LAST_REFRESH = "last_feed_refresh"
    }
}
