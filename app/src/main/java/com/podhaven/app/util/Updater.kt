package com.podhaven.app.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.podhaven.app.BuildConfig
import com.podhaven.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

/**
 * Self-update from the public GitHub repo splinteredapex/podhaven-releases: main holds update.json
 * ({"versionCode", "versionName", "apk", "notes"}) and Podhaven.apk. Android itself refuses an
 * update signed with a different key, so a tampered APK can't replace the app.
 */
object Updater {
    const val MANIFEST_URL = "https://raw.githubusercontent.com/splinteredapex/podhaven-releases/main/update.json"

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            // Cache-buster: GitHub's CDN otherwise serves a copy up to 5 minutes old.
            val url = "$MANIFEST_URL?t=${System.currentTimeMillis() / 60_000}"
            AppLog.i("Update", "Checking $MANIFEST_URL")
            Http.client.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache").build()).execute().use { r ->
                if (!r.isSuccessful) { AppLog.w("Update", "Manifest HTTP ${r.code}"); return@withContext null }
                val o = JSONObject(r.body!!.string())
                val info = UpdateInfo(o.getInt("versionCode"), o.getString("versionName"), o.getString("apk"), o.optString("notes"))
                AppLog.i("Update", "Latest ${info.versionName} (${info.versionCode}), installed ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                info.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
            }
        } catch (e: Exception) {
            AppLog.w("Update", "Check failed", e); null
        }
    }

    /** Downloads the APK into the app cache, reporting 0-100. */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "Podhaven-${info.versionName}.apk")
        Http.client.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { r ->
            if (!r.isSuccessful) error("Download returned HTTP ${r.code}")
            val body = r.body!!
            val total = body.contentLength()
            var done = 0L
            body.byteStream().use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0) onProgress(((done * 100) / total).toInt())
                    }
                }
            }
        }
        AppLog.i("Update", "Downloaded ${out.length() / 1024} KB")
        out
    }

    /** Hands the APK to Android's installer. First time, Android asks to allow installs from Podhaven. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
