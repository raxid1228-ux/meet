package com.example.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val versionTag: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val releasePageUrl: String
)

object AppUpdateChecker {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/raxid1228-ux/meet/releases/latest"
    private const val FALLBACK_RELEASES_URL =
        "https://github.com/raxid1228-ux/meet/releases/latest"
    private const val UPDATE_CHANNEL_ID = "zerek_app_updates"
    private const val UPDATE_NOTIFICATION_ID = 6001
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 6000

    suspend fun checkForUpdate(
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "ZerekYighin-Android/${currentVersionName}")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("GitHub API returned HTTP $code")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseLatestReleaseJson(body, currentVersionName)
            } finally {
                connection.disconnect()
            }
        }
    }

    fun parseLatestReleaseJson(
        jsonText: String,
        currentVersionName: String
    ): AppUpdateInfo? {
        val root = JSONObject(jsonText)
        if (root.optBoolean("draft", false)) return null

        val rawTag = root.optString("tag_name", "").trim()
        val remoteVersion = normalizeVersion(rawTag)
        if (remoteVersion.isBlank() || !isNewerVersion(remoteVersion, currentVersionName)) {
            return null
        }

        val releaseUrl = root.optString("html_url", "").trim().ifBlank { FALLBACK_RELEASES_URL }
        val title = root.optString("name", "").trim().ifBlank { "زېرەك يىغىن $rawTag" }
        val notes = root.optString("body", "").trim()

        var preferredApkUrl: String? = null
        var anyApkUrl: String? = null
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name", "")
                val downloadUrl = asset.optString("browser_download_url", "").trim()
                if (assetName.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                    if (anyApkUrl == null) anyApkUrl = downloadUrl
                    if (!assetName.endsWith("-release.apk", ignoreCase = true) && preferredApkUrl == null) {
                        preferredApkUrl = downloadUrl
                    }
                }
            }
        }

        val finalDownloadUrl = preferredApkUrl ?: anyApkUrl ?: releaseUrl
        return AppUpdateInfo(
            versionTag = if (rawTag.startsWith("v", ignoreCase = true)) rawTag else "v$remoteVersion",
            versionName = remoteVersion,
            title = title,
            releaseNotes = notes,
            apkDownloadUrl = finalDownloadUrl,
            releasePageUrl = releaseUrl
        )
    }

    fun normalizeVersion(version: String): String {
        return version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
            .substringBefore("+")
            .trim()
    }

    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = normalizeVersion(remoteVersion).split(".").map { it.toIntOrNull() ?: 0 }
        val currentParts = normalizeVersion(currentVersion).split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    fun openApkUpdate(context: Context, update: AppUpdateInfo, openReleasePage: Boolean = false): Boolean {
        val primaryUrl = if (openReleasePage) update.releasePageUrl else update.apkDownloadUrl
        val primaryIntent = Intent(Intent.ACTION_VIEW, Uri.parse(primaryUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedPrimary = runCatching {
            context.startActivity(primaryIntent)
        }.isSuccess
        if (launchedPrimary) return true

        val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(update.releasePageUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallbackIntent)
        }.isSuccess
    }

    fun postUpdateNotificationIfPermitted(context: Context, update: AppUpdateInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                context.getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.update_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(update.apkDownloadUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("زېرەك يىغىن يېڭى نەشرى بار (${update.versionTag})")
            .setContentText("يېڭى نەشرىنى چۈشۈرۈپ قاچىلاش ئۈچۈن بېسىڭ.")
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            manager.notify(UPDATE_NOTIFICATION_ID, notification)
        }
    }
}
