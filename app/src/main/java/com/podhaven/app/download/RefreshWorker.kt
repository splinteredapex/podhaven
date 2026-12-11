package com.podhaven.app.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.podhaven.app.PodhavenApp
import kotlinx.coroutines.launch

/** Refreshes all feeds, auto-downloads new episodes of favourite shows, then tidies storage. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PodhavenApp
        val settings = app.settings.current()
        if (app.connectivity.isOffline) return Result.success()
        // Four shows at a time; stop early if the connection drops.
        var complete = true
        for (batch in app.db.podcasts().all().chunked(4)) {
            if (app.connectivity.isOffline) { complete = false; break }
            kotlinx.coroutines.coroutineScope { batch.map { p -> launch {
            runCatching {
                app.repo.refresh(p)
                if (p.autoDownload) {
                    val keep = (p.keepLatest ?: settings.keepLatestPerShow).coerceAtLeast(1)
                    app.db.episodes().latestUnplayed(p.id, keep)
                        .filter { !it.isDownloaded }
                        .forEach { app.downloads.enqueue(it.id, auto = true) }
                }
            }
            } } }
        }
        if (complete) app.getSharedPreferences("app", Context.MODE_PRIVATE).edit()
            .putLong(Downloads.LAST_REFRESH, System.currentTimeMillis()).apply()
        app.downloads.applyStorageRules()
        return Result.success()
    }
}
