package com.alexatimer.widget.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

class SessionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var region: AlexaRegion
        get() = AlexaRegion.fromCode(prefs.getString(KEY_REGION, AlexaRegion.US.code))
        set(value) {
            prefs.edit().putString(KEY_REGION, value.code).apply()
        }

    var cookieHeader: String?
        get() = prefs.getString(KEY_COOKIE_HEADER, null)
        set(value) {
            prefs.edit().putString(KEY_COOKIE_HEADER, value).apply()
        }

    var csrfToken: String?
        get() = prefs.getString(KEY_CSRF_TOKEN, null)
        set(value) {
            prefs.edit().putString(KEY_CSRF_TOKEN, value).apply()
        }

    var pollIntervalMinutes: Int
        get() = prefs.getInt(KEY_POLL_INTERVAL_MINUTES, 2).coerceIn(1, 60)
        set(value) {
            prefs.edit().putInt(KEY_POLL_INTERVAL_MINUTES, value.coerceIn(1, 60)).apply()
        }

    var demoModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_DEMO_MODE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_DEMO_MODE, value).apply()
        }

    var lastSyncMillis: Long
        get() = prefs.getLong(KEY_LAST_SYNC_MILLIS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_SYNC_MILLIS, value).apply()
        }

    var lastError: String?
        get() = prefs.getString(KEY_LAST_ERROR, null)
        set(value) {
            prefs.edit().putString(KEY_LAST_ERROR, value).apply()
        }

    var lastDebugInfo: String
        get() = prefs.getString(KEY_LAST_DEBUG_INFO, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_LAST_DEBUG_INFO, value).apply()
        }

    var sessionExpired: Boolean
        get() = prefs.getBoolean(KEY_SESSION_EXPIRED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SESSION_EXPIRED, value).apply()
        }

    var watchMaxTileTimers: Int
        get() = prefs.getInt(KEY_WATCH_MAX_TILE_TIMERS, 3).coerceIn(1, 3)
        set(value) {
            prefs.edit().putInt(KEY_WATCH_MAX_TILE_TIMERS, value.coerceIn(1, 3)).apply()
        }

    var watchShowDeviceName: Boolean
        get() = prefs.getBoolean(KEY_WATCH_SHOW_DEVICE_NAME, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WATCH_SHOW_DEVICE_NAME, value).apply()
        }

    var watchShowFinishTime: Boolean
        get() = prefs.getBoolean(KEY_WATCH_SHOW_FINISH_TIME, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WATCH_SHOW_FINISH_TIME, value).apply()
        }

    val isSignedIn: Boolean
        get() = !cookieHeader.isNullOrBlank() && !sessionExpired

    fun saveSession(region: AlexaRegion, cookieHeader: String, csrfToken: String?) {
        prefs.edit()
            .putString(KEY_REGION, region.code)
            .putString(KEY_COOKIE_HEADER, cookieHeader)
            .putString(KEY_CSRF_TOKEN, csrfToken)
            .putBoolean(KEY_SESSION_EXPIRED, false)
            .putString(KEY_LAST_ERROR, null)
            .apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_COOKIE_HEADER)
            .remove(KEY_CSRF_TOKEN)
            .remove(KEY_CACHED_TIMERS)
            .putLong(KEY_LAST_SYNC_MILLIS, 0L)
            .putBoolean(KEY_SESSION_EXPIRED, false)
            .putString(KEY_LAST_ERROR, null)
            .apply()
    }

    fun saveCachedTimers(timers: List<AlexaTimer>, syncTimeMillis: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(KEY_CACHED_TIMERS, AlexaTimer.listToJson(timers))
            .putLong(KEY_LAST_SYNC_MILLIS, syncTimeMillis)
            .putBoolean(KEY_SESSION_EXPIRED, false)
            .putString(KEY_LAST_ERROR, null)
            .commit()
    }

    fun getCachedTimers(): List<AlexaTimer> {
        if (demoModeEnabled) {
            return AlexaTimer.sampleTimers()
        }
        val now = System.currentTimeMillis()
        return AlexaTimer.listFromJson(prefs.getString(KEY_CACHED_TIMERS, null))
            .filterNot { it.isExpired(now - 5_000L) }
    }

    fun saveDeviceNames(map: Map<String, String>) {
        if (map.isEmpty()) return
        val obj = JSONObject()
        map.forEach { (serial, name) -> obj.put(serial, name) }
        prefs.edit().putString(KEY_DEVICE_NAMES, obj.toString()).apply()
    }

    fun getDeviceNames(): Map<String, String> {
        val raw = prefs.getString(KEY_DEVICE_NAMES, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val value = obj.optString(key, "")
                    if (value.isNotBlank()) put(key, value)
                }
            }
        }.getOrDefault(emptyMap())
    }

    companion object {
        private const val PREFS_NAME = "alexa_timer_widget_prefs"
        private const val KEY_REGION = "region"
        private const val KEY_COOKIE_HEADER = "cookie_header"
        private const val KEY_CSRF_TOKEN = "csrf_token"
        private const val KEY_POLL_INTERVAL_MINUTES = "poll_interval_minutes"
        private const val KEY_DEMO_MODE = "demo_mode"
        private const val KEY_CACHED_TIMERS = "cached_timers"
        private const val KEY_DEVICE_NAMES = "device_names"
        private const val KEY_LAST_SYNC_MILLIS = "last_sync_millis"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_LAST_DEBUG_INFO = "last_debug_info"
        private const val KEY_SESSION_EXPIRED = "session_expired"
        private const val KEY_WATCH_MAX_TILE_TIMERS = "watch_max_tile_timers"
        private const val KEY_WATCH_SHOW_DEVICE_NAME = "watch_show_device_name"
        private const val KEY_WATCH_SHOW_FINISH_TIME = "watch_show_finish_time"
    }
}
