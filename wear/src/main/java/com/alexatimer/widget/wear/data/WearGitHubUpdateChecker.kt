package com.alexatimer.widget.wear.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

sealed class WearUpdateCheckResult {
    data class UpToDate(val currentVersion: String) : WearUpdateCheckResult()
    data class UpdateAvailable(
        val latestVersion: String,
        val apkName: String
    ) : WearUpdateCheckResult()
    data class Error(val message: String) : WearUpdateCheckResult()
}

object WearGitHubUpdateChecker {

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
                val assets = json.optJSONArray("assets") ?: JSONArray()

                var wearApkName: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true) &&
                        name.contains("wear", ignoreCase = true)
                    ) {
                        wearApkName = name
                        break
                    }
                }

                val latestClean = tagName.removePrefix("v").removePrefix("V")
                val currentClean = currentVersion.removePrefix("v").removePrefix("V")

                if (latestClean.isNotEmpty() &&
                    isNewerVersion(latestClean, currentClean) &&
                    wearApkName != null
                ) {
                    WearUpdateCheckResult.UpdateAvailable(
                        latestVersion = tagName.ifBlank { latestClean },
                        apkName = wearApkName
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
