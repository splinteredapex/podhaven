package com.podhaven.app.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.podhaven.app.PodhavenApp

/** Refreshes all feeds, auto-downloads new episodes of favourite shows, then tidies storage. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PodhavenApp
        val settings = app.settings.current()
        if (settings.forceOffline) return Result.success()
        for (p in app.db.podcasts().all()) {
            runCatching {
                app.repo.refresh(p)
                if (p.autoDownload) {
                    val keep = (p.keepLatest ?: settings.keepLatestPerShow).coerceAtLeast(1)
                    app.db.episodes().latestUnplayed(p.id, keep)
                        .filter { !it.isDownloaded }
                        .forEach { app.downloads.enqueue(it.id, auto = true) }
                }
            }
        }
        app.downloads.applyStorageRules()
        return Result.success()
    }
}
