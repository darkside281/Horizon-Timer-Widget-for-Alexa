package com.alexatimer.widget.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

sealed class AlexaFetchResult {
    abstract val debugInfo: String

    data class Success(
        val timers: List<AlexaTimer>,
        override val debugInfo: String = ""
    ) : AlexaFetchResult()

    data class AuthExpired(
        val reason: String,
        override val debugInfo: String = ""
    ) : AlexaFetchResult()

    data class Error(
        val message: String,
        override val debugInfo: String = ""
    ) : AlexaFetchResult()
}

object AlexaApiClient {

    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    suspend fun fetchTimers(
        region: AlexaRegion,
        cookieHeader: String,
        csrfToken: String?
    ): AlexaFetchResult = withContext(Dispatchers.IO) {
        if (cookieHeader.isBlank()) {
            return@withContext AlexaFetchResult.AuthExpired("Not signed in", "No saved cookies.")
        }

        val endpoints = region.notificationsEndpoints
        val debugLines = mutableListOf<String>()
        var lastResult: AlexaFetchResult? = null
        val cacheBuster = System.currentTimeMillis()

        for (baseEndpoint in endpoints) {
            val endpoint = "$baseEndpoint?cached=false&_=$cacheBuster"
            val attempt = fetchFromEndpoint(region, endpoint, cookieHeader, csrfToken)
            debugLines.add(attempt.debugInfo)

            if (attempt is AlexaFetchResult.Success) {
                if (attempt.timers.isNotEmpty() || baseEndpoint == endpoints.last()) {
                    if (attempt.timers.isEmpty()) {
                        debugLines.add(fetchDevicesSummary(region, cookieHeader, csrfToken))
                    }
                    return@withContext attempt.copy(debugInfo = debugLines.joinToString("\n---\n"))
                }
                // Got HTTP 200 with 0 timers on first host; try fallback host too just in case.
                lastResult = attempt
            } else {
                lastResult = attempt
            }
        }

        val combinedDebug = debugLines.joinToString("\n---\n")
        when (val r = lastResult) {
            is AlexaFetchResult.Success -> r.copy(debugInfo = combinedDebug)
            is AlexaFetchResult.AuthExpired -> r.copy(debugInfo = combinedDebug)
            is AlexaFetchResult.Error -> r.copy(debugInfo = combinedDebug)
            null -> AlexaFetchResult.Error("No endpoints configured", combinedDebug)
        }
    }

    private fun fetchFromEndpoint(
        region: AlexaRegion,
        endpoint: String,
        cookieHeader: String,
        csrfToken: String?
    ): AlexaFetchResult {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(endpoint)
            val resolvedCsrf = csrfToken?.takeIf { it.isNotBlank() }
                ?: extractCookieValue(cookieHeader, "csrf")

            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Cookie", cookieHeader)
                setRequestProperty("Accept", "application/json; charset=utf-8")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "${region.alexaWebUrl}/spa/index.html")
                setRequestProperty("Origin", region.alexaWebUrl)
                if (!resolvedCsrf.isNullOrBlank()) {
                    setRequestProperty("csrf", resolvedCsrf)
                }
            }

            val code = connection.responseCode
            val location = connection.getHeaderField("Location").orEmpty()

            if (code == 401 || code == 403 || (code in 300..399 && location.contains("signin", ignoreCase = true))) {
                return AlexaFetchResult.AuthExpired(
                    reason = "Amazon session expired (HTTP $code)",
                    debugInfo = "URL: $endpoint\nHTTP: $code\nLocation: $location\nHas csrf: ${!resolvedCsrf.isNullOrBlank()}"
                )
            }

            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use {
                BufferedReader(InputStreamReader(it)).readText()
            }.orEmpty()

            if (code !in 200..299) {
                return AlexaFetchResult.Error(
                    message = "Alexa API returned HTTP $code",
                    debugInfo = "URL: $endpoint\nHTTP: $code\nHas csrf: ${!resolvedCsrf.isNullOrBlank()}\nBody: ${body.take(300)}"
                )
            }

            val trimmed = body.trim()
            if (trimmed.startsWith("<") || trimmed.contains("ap/signin", ignoreCase = true)) {
                return AlexaFetchResult.AuthExpired(
                    reason = "Session redirected to Amazon sign-in",
                    debugInfo = "URL: $endpoint\nHTTP: $code (HTML sign-in page returned)"
                )
            }

            val nowMillis = System.currentTimeMillis()
            val (timers, parseDebug) = parseNotificationsJsonWithDebug(trimmed, nowMillis)
            val fullDebug = buildString {
                appendLine("URL: $endpoint")
                appendLine("HTTP: $code | Has csrf: ${!resolvedCsrf.isNullOrBlank()}")
                append(parseDebug)
            }
            return AlexaFetchResult.Success(timers, fullDebug)
        } catch (e: Exception) {
            return AlexaFetchResult.Error(
                message = e.message ?: "Network error while fetching Alexa timers",
                debugInfo = "URL: $endpoint\nException: ${e.javaClass.simpleName}: ${e.message}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun fetchDeviceNameMap(
        region: AlexaRegion,
        cookieHeader: String,
        csrfToken: String?
    ): Map<String, String> = withContext(Dispatchers.IO) {
        if (cookieHeader.isBlank()) return@withContext emptyMap()
        var connection: HttpURLConnection? = null
        try {
            val endpoint = "https://alexa.${region.amazonDomain}/api/devices-v2/device?cached=true"
            val resolvedCsrf = csrfToken?.takeIf { it.isNotBlank() }
                ?: extractCookieValue(cookieHeader, "csrf")
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Cookie", cookieHeader)
                setRequestProperty("Accept", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "${region.alexaWebUrl}/spa/index.html")
                if (!resolvedCsrf.isNullOrBlank()) {
                    setRequestProperty("csrf", resolvedCsrf)
                }
            }
            val code = connection.responseCode
            if (code !in 200..299) return@withContext emptyMap()
            val body = connection.inputStream.use { BufferedReader(InputStreamReader(it)).readText() }
            val devices = JSONObject(body).optJSONArray("devices") ?: JSONArray()
            buildMap {
                for (i in 0 until devices.length()) {
                    val d = devices.optJSONObject(i) ?: continue
                    val serial = d.optString("serialNumber", "").trim()
                    val name = d.optString("accountName", "").trim()
                    if (serial.isNotEmpty() && name.isNotEmpty()) {
                        put(serial, name)
                    }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchDevicesSummary(
        region: AlexaRegion,
        cookieHeader: String,
        csrfToken: String?
    ): String {
        var connection: HttpURLConnection? = null
        return try {
            val endpoint = "https://alexa.${region.amazonDomain}/api/devices-v2/device?cached=false"
            val resolvedCsrf = csrfToken?.takeIf { it.isNotBlank() }
                ?: extractCookieValue(cookieHeader, "csrf")
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Cookie", cookieHeader)
                setRequestProperty("Accept", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "${region.alexaWebUrl}/spa/index.html")
                if (!resolvedCsrf.isNullOrBlank()) {
                    setRequestProperty("csrf", resolvedCsrf)
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            if (code !in 200..299) {
                return "Devices check: HTTP $code"
            }
            val devices = JSONObject(body).optJSONArray("devices") ?: JSONArray()
            val names = buildList {
                for (i in 0 until minOf(devices.length(), 8)) {
                    val d = devices.optJSONObject(i) ?: continue
                    val name = d.optString("accountName", "?")
                    val family = d.optString("deviceFamily", "?")
                    val online = d.optBoolean("online", false)
                    add("$name ($family, online=$online)")
                }
            }
            "Devices (${devices.length()}): ${names.joinToString(", ")}"
        } catch (e: Exception) {
            "Devices check failed: ${e.message}"
        } finally {
            connection?.disconnect()
        }
    }

    fun parseNotificationsJson(jsonText: String, nowMillis: Long = System.currentTimeMillis()): List<AlexaTimer> {
        return parseNotificationsJsonWithDebug(jsonText, nowMillis).first
    }

    private fun parseNotificationsJsonWithDebug(
        jsonText: String,
        nowMillis: Long
    ): Pair<List<AlexaTimer>, String> {
        val root = JSONObject(jsonText)
        val keys = root.keys().asSequence().toList()
        val notifications = root.optJSONArray("notifications") ?: JSONArray()
        val results = mutableListOf<AlexaTimer>()
        val debug = StringBuilder()
        debug.appendLine("JSON keys: $keys | Total notifications: ${notifications.length()} | now=$nowMillis")

        for (i in 0 until notifications.length()) {
            val item = notifications.optJSONObject(i) ?: continue
            val type = item.optString("type", "")
            val rawStatus = item.optString("status", "")
            val rawLabel = if (item.isNull("timerLabel")) "" else item.optString("timerLabel", "")
            val triggerTimeMillis = parseTimestampMillis(item, "triggerTime")
            val alarmTimeMillis = parseTimestampMillis(item, "alarmTime")
            val lastUpdatedMillis = parseTimestampMillis(item, "lastUpdatedDate")
            val remainingMillis = item.optLong("remainingTime", 0L).coerceAtLeast(0L)
            val originalDurationMillis = item.optLong("originalDurationInMillis", 0L)
                .takeIf { it > 0L }
                ?: item.optLong("originalTime", 0L).coerceAtLeast(0L)

            if (i < 10) {
                debug.appendLine(
                    "  [$i] type=$type status=$rawStatus label='$rawLabel' trigger=$triggerTimeMillis alarm=$alarmTimeMillis rem=$remainingMillis upd=$lastUpdatedMillis"
                )
            }

            if (!type.equals("Timer", ignoreCase = true)) continue

            val status = when {
                rawStatus.equals("ON", ignoreCase = true) ||
                    rawStatus.equals("RUNNING", ignoreCase = true) ||
                    rawStatus.equals("ACTIVE", ignoreCase = true) -> TimerStatus.RUNNING
                rawStatus.equals("PAUSED", ignoreCase = true) -> TimerStatus.PAUSED
                else -> continue
            }

            val id = item.optString("id", "timer-$i")
            val label = rawLabel.trim().ifEmpty { "Timer" }
            val deviceSerial = item.optString("deviceSerialNumber", "")

            val endTimeMillis = when (status) {
                TimerStatus.RUNNING -> {
                    when {
                        triggerTimeMillis > 0L -> triggerTimeMillis
                        alarmTimeMillis > 0L -> alarmTimeMillis
                        remainingMillis > 0L && lastUpdatedMillis > 0L && (lastUpdatedMillis + remainingMillis) > nowMillis ->
                            lastUpdatedMillis + remainingMillis
                        remainingMillis > 0L -> nowMillis + remainingMillis
                        else -> 0L
                    }
                }
                TimerStatus.PAUSED -> 0L
            }

            if (status == TimerStatus.RUNNING && endTimeMillis <= nowMillis - 5_000L) {
                debug.appendLine("    -> skipped as expired (endTime=$endTimeMillis <= now-5s)")
                continue
            }

            val effectiveRemaining = if (status == TimerStatus.RUNNING) {
                (endTimeMillis - nowMillis).coerceAtLeast(0L)
            } else {
                remainingMillis
            }

            results.add(
                AlexaTimer(
                    id = id,
                    label = label,
                    status = status,
                    endTimeMillis = endTimeMillis,
                    remainingMillis = effectiveRemaining,
                    originalDurationMillis = originalDurationMillis,
                    deviceSerialNumber = deviceSerial
                )
            )
        }

        val sorted = results.sortedWith(
            compareBy<AlexaTimer> { it.status != TimerStatus.RUNNING }
                .thenBy { it.currentRemainingMillis(nowMillis) }
        )
        debug.appendLine("Parsed active timers: ${sorted.size}")
        return sorted to debug.toString().trim()
    }

    private fun parseTimestampMillis(obj: JSONObject, key: String): Long {
        if (obj.isNull(key)) return 0L
        val raw = obj.opt(key) ?: return 0L
        val parsed = when (raw) {
            is Number -> raw.toLong()
            is String -> {
                raw.toLongOrNull() ?: runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L)
            }
            else -> 0L
        }
        // Normalize epoch seconds to epoch milliseconds if needed
        return if (parsed in 1_000_000_000L..9_999_999_999L) parsed * 1000L else parsed
    }

    fun mergeCookies(vararg cookieStrings: String?): String {
        val map = linkedMapOf<String, String>()
        for (raw in cookieStrings) {
            if (raw.isNullOrBlank()) continue
            raw.split(";").forEach { part ->
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val name = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    if (name.isNotEmpty()) {
                        map[name] = value
                    }
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun extractCookieValue(cookieHeader: String?, name: String): String? {
        if (cookieHeader.isNullOrBlank()) return null
        return cookieHeader.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }
}
