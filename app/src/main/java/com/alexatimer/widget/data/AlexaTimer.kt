package com.alexatimer.widget.data

import org.json.JSONArray
import org.json.JSONObject

enum class TimerStatus {
    RUNNING,
    PAUSED
}

data class AlexaTimer(
    val id: String,
    val label: String,
    val status: TimerStatus,
    val endTimeMillis: Long,
    val remainingMillis: Long,
    val originalDurationMillis: Long,
    val deviceSerialNumber: String,
    val deviceName: String = ""
) {
    fun currentRemainingMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return when (status) {
            TimerStatus.RUNNING -> (endTimeMillis - nowMillis).coerceAtLeast(0L)
            TimerStatus.PAUSED -> remainingMillis.coerceAtLeast(0L)
        }
    }

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        return status == TimerStatus.RUNNING && endTimeMillis <= nowMillis
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("status", status.name)
        put("endTimeMillis", endTimeMillis)
        put("remainingMillis", remainingMillis)
        put("originalDurationMillis", originalDurationMillis)
        put("deviceSerialNumber", deviceSerialNumber)
        put("deviceName", deviceName)
    }

    companion object {
        fun fromJson(obj: JSONObject): AlexaTimer {
            val statusName = obj.optString("status", TimerStatus.RUNNING.name)
            val status = runCatching { TimerStatus.valueOf(statusName) }.getOrDefault(TimerStatus.RUNNING)
            return AlexaTimer(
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

        fun listToJson(timers: List<AlexaTimer>): String {
            val array = JSONArray()
            timers.forEach { array.put(it.toJson()) }
            return array.toString()
        }

        fun listFromJson(json: String?): List<AlexaTimer> {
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

        fun sampleTimers(nowMillis: Long = System.currentTimeMillis()): List<AlexaTimer> = listOf(
            AlexaTimer(
                id = "demo-1",
                label = "Pasta",
                status = TimerStatus.RUNNING,
                endTimeMillis = nowMillis + 8 * 60_000L + 35_000L,
                remainingMillis = 8 * 60_000L + 35_000L,
                originalDurationMillis = 12 * 60_000L,
                deviceSerialNumber = "DEMO_ECHO_KITCHEN",
                deviceName = "Kitchen"
            ),
            AlexaTimer(
                id = "demo-2",
                label = "Laundry",
                status = TimerStatus.RUNNING,
                endTimeMillis = nowMillis + 42 * 60_000L + 10_000L,
                remainingMillis = 42 * 60_000L + 10_000L,
                originalDurationMillis = 60 * 60_000L,
                deviceSerialNumber = "DEMO_ECHO_LIVING",
                deviceName = "Living Room"
            ),
            AlexaTimer(
                id = "demo-3",
                label = "Tea",
                status = TimerStatus.PAUSED,
                endTimeMillis = 0L,
                remainingMillis = 2 * 60_000L + 15_000L,
                originalDurationMillis = 4 * 60_000L,
                deviceSerialNumber = "DEMO_ECHO_KITCHEN",
                deviceName = "Kitchen"
            )
        )
    }
}
