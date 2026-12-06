package com.alexatimer.widget.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

sealed class UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class UpdateAvailable(
        val latestVersion: String,
        val apkDownloadUrl: String?,
        val releasePageUrl: String
    ) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object GitHubUpdateChecker {

    const val REPO_URL = "https://github.com/darkside281/Horizon-Timer-Widget-for-Alexa"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/darkside281/Horizon-Timer-Widget-for-Alexa/releases/latest"

    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "HorizonTimerWidgetForAlexa/$currentVersion")
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()

            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code")
            }

            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val releasePageUrl = json.optString("html_url", "$REPO_URL/releases").trim()
            val assets = json.optJSONArray("assets") ?: JSONArray()

            var apkUrl: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true) &&
                    !name.contains("wear", ignoreCase = true) &&
                    !name.contains("watch", ignoreCase = true)
                ) {
                    apkUrl = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                    break
                }
            }

            val latestClean = tagName.removePrefix("v").removePrefix("V")
            val currentClean = currentVersion.removePrefix("v").removePrefix("V")

            if (latestClean.isNotEmpty() && isNewerVersion(latestClean, currentClean)) {
                UpdateCheckResult.UpdateAvailable(
                    latestVersion = tagName.ifBlank { latestClean },
                    apkDownloadUrl = apkUrl,
                    releasePageUrl = releasePageUrl
                )
            } else {
                UpdateCheckResult.UpToDate(currentVersion)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "Unable to check GitHub for updates")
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
