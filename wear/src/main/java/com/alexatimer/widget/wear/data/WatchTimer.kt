package com.alexatimer.widget.wear.data

import org.json.JSONArray
import org.json.JSONObject

enum class WatchTimerStatus {
    RUNNING,
    PAUSED
}

data class WatchTimer(
    val id: String,
    val label: String,
    val status: WatchTimerStatus,
    val endTimeMillis: Long,
    val remainingMillis: Long,
    val originalDurationMillis: Long,
    val deviceSerialNumber: String,
    val deviceName: String = ""
) {
    fun currentRemainingMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return when (status) {
            WatchTimerStatus.RUNNING -> (endTimeMillis - nowMillis).coerceAtLeast(0L)
            WatchTimerStatus.PAUSED -> remainingMillis.coerceAtLeast(0L)
        }
    }

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        return status == WatchTimerStatus.RUNNING && endTimeMillis <= nowMillis
    }

    companion object {
        fun fromJson(obj: JSONObject): WatchTimer {
            val statusName = obj.optString("status", WatchTimerStatus.RUNNING.name)
            val status = runCatching { WatchTimerStatus.valueOf(statusName) }
                .getOrDefault(WatchTimerStatus.RUNNING)
            return WatchTimer(
                id = obj.optString("id", ""),
                label = obj.optString("label", "Timer").ifBlank { "Timer" },
                status = status,
                endTimeMillis = obj.optLong("endTimeMillis", 0L),
                remainingMillis = obj.optLong("remainingMillis", 0L),
                originalDurationMillis = obj.optLong("originalDurationMillis", 0L),
                deviceSerialNumber = obj.optString("deviceSerialNumber", ""),
                deviceName = obj.optString("deviceName", "")
            )
        }

        fun listFromJson(json: String?): List<WatchTimer> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(json)
                buildList {
                    for (i in 0 until array.length()) {
                        add(fromJson(array.getJSONObject(i)))
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun formatDuration(millis: Long): String {
            val totalSeconds = (millis.coerceAtLeast(0L) + 999L) / 1000L
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return if (hours > 0) {
                String.format("%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format("%02d:%02d", minutes, seconds)
            }
        }
    }
}
