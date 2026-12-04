package com.podhaven.app.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.podhaven.app.PodhavenApp
import com.podhaven.app.R
import com.podhaven.app.data.net.Patreon
import com.podhaven.app.util.AppLog
import com.podhaven.app.data.db.DownloadState
import com.podhaven.app.data.net.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_ID = "episode_id"
        const val TAG = "download"
        private const val CHANNEL = "downloads"
    }

    private val app get() = applicationContext as PodhavenApp

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getLong(KEY_ID, -1)
        val dao = app.db.episodes()
        val ep = dao.get(id) ?: return@withContext Result.failure()
        if (ep.isDownloaded) return@withContext Result.success()

        runCatching { setForeground(foregroundInfo(ep.title, 0)) }
        AppLog.i("Download", "Start #$id '${ep.title}' attempt ${runAttemptCount + 1} ${AppLog.url(ep.audioUrl)}")
        dao.setDownloadState(id, DownloadState.DOWNLOADING, 0)

        val dir = app.downloads.dir
        val part = File(dir, "$id.part")
        val ext = ep.audioUrl.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "mp3")
            .filter { it.isLetterOrDigit() }.take(4).lowercase().ifBlank { "mp3" }
        val target = File(dir, "$id.$ext")

        try {
            val existing = if (part.exists()) part.length() else 0L
            val req = Request.Builder().url(ep.audioUrl).apply {
                if (existing > 0) header("Range", "bytes=$existing-")
            }.build()
            Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw HttpCodeException(r.code)
                val append = r.code == 206
                if (!append) part.delete()
                val body = r.body ?: error("Empty body")
                val total = (if (append) existing else 0L) + body.contentLength().coerceAtLeast(0)
                var done = if (append) existing else 0L
                var lastPct = -1
                var lastWrite = 0L
                body.byteStream().use { input ->
                    FileOutputStream(part, append).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (isStopped) throw CancellationException()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = ((done * 100) / total).toInt()
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (pct != lastPct && pct % 2 == 0 && now - lastWrite >= 1000) {
                                    lastPct = pct; lastWrite = now
                                    dao.setDownloadState(id, DownloadState.DOWNLOADING, pct)
                                    runCatching { setForeground(foregroundInfo(ep.title, pct)) }
                                }
                            }
                        }
                    }
                }
            }
            if (!part.renameTo(target)) error("Could not save file")
            dao.setDownloaded(id, target.absolutePath, target.length())
            dao.setDownloadError(id, null)
            AppLog.i("Download", "Done #$id ${target.length() / 1024} KB")
            app.downloads.applyStorageRules()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = friendlyReason(e)
            AppLog.e("Download", "Failed #$id '${ep.title}' attempt ${runAttemptCount + 1}: $reason ${AppLog.url(ep.audioUrl)}", e)
            dao.setDownloadError(id, reason)
            // Signed links (e.g. Patreon) expire: refresh the feed for a fresh audio URL before retrying.
            if (e is HttpCodeException && Patreon.isExpiredLink(e.code)) {
                runCatching { app.db.podcasts().get(ep.podcastId)?.let { app.repo.refresh(it, force = true) } }
            }
            if (runAttemptCount < 3) {
                dao.setDownloadState(id, DownloadState.QUEUED)
                Result.retry()
            } else {
                dao.setDownloadState(id, DownloadState.FAILED)
                notifyFailed(ep.title, reason)
                Result.failure()
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Downloading", 0)

    private fun notifyFailed(title: String, reason: String) = runCatching {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        val n = androidx.core.app.NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download failed: $title")
            .setContentText(reason)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(reason))
            .setAutoCancel(true)
            .build()
        nm.notify(("fail" + title).hashCode(), n)
    }

    private fun foregroundInfo(title: String, pct: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(applicationContext.getString(R.string.app_name))
            .setProgress(100, pct, pct == 0)
            .setOngoing(true)
            .setSilent(true)
            .build()
        val notifId = 10_000 + (inputData.getLong(KEY_ID, 0) % 10_000).toInt()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else ForegroundInfo(notifId, n)
    }
}

private class HttpCodeException(val code: Int) : Exception("HTTP $code")

/** Plain-English reason for a failed download. */
internal fun friendlyReason(e: Throwable): String = when {
    e is HttpCodeException && (e.code == 401 || e.code == 403) -> "The server refused access (HTTP ${e.code}). The link may have expired or be region-locked."
    e is HttpCodeException && e.code == 404 -> "The episode file no longer exists on the server (HTTP 404)."
    e is HttpCodeException && e.code == 410 -> "The episode link has expired (HTTP 410)."
    e is HttpCodeException && e.code == 429 -> "The server is rate-limiting downloads (HTTP 429). Try later."
    e is HttpCodeException -> "The server returned an error (HTTP ${e.code})."
    e is java.net.UnknownHostException -> "Couldn't reach the server. Check your connection."
    e is java.net.SocketTimeoutException -> "The server took too long to respond."
    e is javax.net.ssl.SSLException -> "Secure connection failed (${e.message ?: "SSL error"})."
    e is java.net.UnknownServiceException -> "Blocked insecure (http) link: ${e.message}"
    e is java.io.IOException && e.message?.contains("ENOSPC", true) == true -> "Your phone is out of storage."
    else -> "${e.javaClass.simpleName}: ${e.message ?: "unknown error"}"
}
