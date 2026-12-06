package com.alexatimer.widget.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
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
    private const val RELEASES_API =
        "https://api.github.com/repos/darkside281/Horizon-Timer-Widget-for-Alexa/releases?per_page=15"

    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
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

            val releases = JSONArray(body)
            val currentClean = currentVersion.removePrefix("v").removePrefix("V")

            // Find the newest non-draft/non-prerelease GitHub release that contains a Phone APK
            // (skipping Wear-only releases that only attach a wear/watch APK).
            for (r in 0 until releases.length()) {
                val release = releases.optJSONObject(r) ?: continue
                if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) {
                    continue
                }

                val assets = release.optJSONArray("assets") ?: JSONArray()
                var phoneApkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true) &&
                        !name.contains("wear", ignoreCase = true) &&
                        !name.contains("watch", ignoreCase = true)
                    ) {
                        phoneApkUrl = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                        break
                    }
                }

                // Skip releases without a Phone APK (e.g. Wear OS-only releases)
                if (phoneApkUrl == null) continue

                val tagName = release.optString("tag_name", "").trim()
                val releasePageUrl = release.optString("html_url", "$REPO_URL/releases").trim()
                val latestClean = tagName.removePrefix("v").removePrefix("V")

                return@withContext if (latestClean.isNotEmpty() && isNewerVersion(latestClean, currentClean)) {
                    UpdateCheckResult.UpdateAvailable(
                        latestVersion = tagName.ifBlank { latestClean },
                        apkDownloadUrl = phoneApkUrl,
                        releasePageUrl = releasePageUrl
                    )
                } else {
                    UpdateCheckResult.UpToDate(currentVersion)
                }
            }

            UpdateCheckResult.UpToDate(currentVersion)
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
