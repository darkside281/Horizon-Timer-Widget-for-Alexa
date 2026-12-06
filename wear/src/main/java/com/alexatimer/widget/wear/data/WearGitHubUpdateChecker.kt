package com.alexatimer.widget.wear.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

sealed class WearUpdateCheckResult {
    data class UpToDate(val currentVersion: String) : WearUpdateCheckResult()
    data class UpdateAvailable(
        val latestVersion: String,
        val apkName: String,
        val apkDownloadUrl: String,
        val releasePageUrl: String
    ) : WearUpdateCheckResult()
    data class Error(val message: String) : WearUpdateCheckResult()
}

object WearGitHubUpdateChecker {

    const val REPO_URL = "https://github.com/darkside281/Horizon-Timer-Widget-for-Alexa"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/darkside281/Horizon-Timer-Widget-for-Alexa/releases/latest"

    private const val PREFS_NAME = "horizon_wear_updates"
    private const val KEY_LAST_AUTO_CHECK_MILLIS = "last_auto_check_millis"
    private const val AUTO_CHECK_INTERVAL_MILLIS = 6 * 60 * 60 * 1000L // 6 hours

    fun shouldRunAutoCheck(context: Context, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_AUTO_CHECK_MILLIS, 0L)
        return (nowMillis - last) >= AUTO_CHECK_INTERVAL_MILLIS
    }

    fun markAutoCheckRan(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_LAST_AUTO_CHECK_MILLIS, nowMillis).apply()
    }

    /**
     * Checks the latest GitHub release and ONLY reports an update if:
     * 1. The release tag is newer than [currentVersion], AND
     * 2. The release contains an `.apk` asset with "wear" in its filename (never phone APKs).
     */
    suspend fun checkForWearUpdate(currentVersion: String): WearUpdateCheckResult =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "HorizonAlexaTimersWear/$currentVersion")
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.use { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()

                if (code !in 200..299) {
                    return@withContext WearUpdateCheckResult.Error("GitHub HTTP $code")
                }

                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").trim()
                val releasePageUrl = json.optString("html_url", "$REPO_URL/releases").trim()
                val assets = json.optJSONArray("assets") ?: JSONArray()

                var wearApkName: String? = null
                var wearApkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true) &&
                        name.contains("wear", ignoreCase = true)
                    ) {
                        val url = asset.optString("browser_download_url", "")
                        if (url.isNotBlank()) {
                            wearApkName = name
                            wearApkUrl = url
                            break
                        }
                    }
                }

                val latestClean = tagName.removePrefix("v").removePrefix("V")
                val currentClean = currentVersion.removePrefix("v").removePrefix("V")

                if (latestClean.isNotEmpty() &&
                    isNewerVersion(latestClean, currentClean) &&
                    wearApkUrl != null &&
                    wearApkName != null
                ) {
                    WearUpdateCheckResult.UpdateAvailable(
                        latestVersion = tagName.ifBlank { latestClean },
                        apkName = wearApkName,
                        apkDownloadUrl = wearApkUrl,
                        releasePageUrl = releasePageUrl
                    )
                } else {
                    WearUpdateCheckResult.UpToDate(currentVersion)
                }
            } catch (e: Exception) {
                WearUpdateCheckResult.Error(e.message ?: "Unable to reach GitHub")
            } finally {
                connection?.disconnect()
            }
        }

    suspend fun downloadWearApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "horizon-wear-update.apk")
            if (apkFile.exists()) apkFile.delete()

            connection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "HorizonAlexaTimersWear")
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Download HTTP $code"))
            }

            val totalBytes = connection.contentLengthLong
            var downloadedBytes = 0L
            var lastReportedPct = -1

            connection.inputStream.use { input ->
                FileOutputStream(apkFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }

            onProgress(100)
            Result.success(apkFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return runCatching {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(settingsIntent)
                return false
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.wear.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)
    }

    internal fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = latest.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val currentParts = current.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }
}
