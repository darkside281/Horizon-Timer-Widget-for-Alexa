package com.alexatimer.widget.wear.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WatchState(
    val timers: List<WatchTimer> = emptyList(),
    val lastSyncMillis: Long = 0L,
    val isSignedIn: Boolean = false,
    val sessionExpired: Boolean = false,
    val demoMode: Boolean = false,
    val statusMessage: String = "",
    val maxTileTimers: Int = 3,
    val showDeviceName: Boolean = true,
    val showFinishTime: Boolean = true,
    val hasReceivedSync: Boolean = false
)

object WatchStateStore {

    private const val PREFS_NAME = "horizon_wear_state"
    private const val KEY_TIMERS_JSON = "timers_json"
    private const val KEY_LAST_SYNC_MILLIS = "last_sync_millis"
    private const val KEY_IS_SIGNED_IN = "is_signed_in"
    private const val KEY_SESSION_EXPIRED = "session_expired"
    private const val KEY_DEMO_MODE = "demo_mode"
    private const val KEY_STATUS_MESSAGE = "status_message"
    private const val KEY_MAX_TILE_TIMERS = "max_tile_timers"
    private const val KEY_SHOW_DEVICE_NAME = "show_device_name"
    private const val KEY_SHOW_FINISH_TIME = "show_finish_time"
    private const val KEY_HAS_RECEIVED_SYNC = "has_received_sync"

    private val _state = MutableStateFlow(WatchState())
    val state: StateFlow<WatchState> = _state.asStateFlow()

    fun load(context: Context): WatchState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val loaded = WatchState(
            timers = WatchTimer.listFromJson(prefs.getString(KEY_TIMERS_JSON, null)),
            lastSyncMillis = prefs.getLong(KEY_LAST_SYNC_MILLIS, 0L),
            isSignedIn = prefs.getBoolean(KEY_IS_SIGNED_IN, false),
            sessionExpired = prefs.getBoolean(KEY_SESSION_EXPIRED, false),
            demoMode = prefs.getBoolean(KEY_DEMO_MODE, false),
            statusMessage = prefs.getString(KEY_STATUS_MESSAGE, "").orEmpty(),
            maxTileTimers = prefs.getInt(KEY_MAX_TILE_TIMERS, 3).coerceIn(1, 3),
            showDeviceName = prefs.getBoolean(KEY_SHOW_DEVICE_NAME, true),
            showFinishTime = prefs.getBoolean(KEY_SHOW_FINISH_TIME, true),
            hasReceivedSync = prefs.getBoolean(KEY_HAS_RECEIVED_SYNC, false)
        )
        _state.value = loaded
        return loaded
    }

    fun save(
        context: Context,
        timersJson: String,
        lastSyncMillis: Long,
        isSignedIn: Boolean,
        sessionExpired: Boolean,
        demoMode: Boolean,
        statusMessage: String,
        maxTileTimers: Int,
        showDeviceName: Boolean,
        showFinishTime: Boolean
    ): WatchState {
        val clampedMax = maxTileTimers.coerceIn(1, 3)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_TIMERS_JSON, timersJson)
            .putLong(KEY_LAST_SYNC_MILLIS, lastSyncMillis)
            .putBoolean(KEY_IS_SIGNED_IN, isSignedIn)
            .putBoolean(KEY_SESSION_EXPIRED, sessionExpired)
            .putBoolean(KEY_DEMO_MODE, demoMode)
            .putString(KEY_STATUS_MESSAGE, statusMessage)
            .putInt(KEY_MAX_TILE_TIMERS, clampedMax)
            .putBoolean(KEY_SHOW_DEVICE_NAME, showDeviceName)
            .putBoolean(KEY_SHOW_FINISH_TIME, showFinishTime)
            .putBoolean(KEY_HAS_RECEIVED_SYNC, true)
            .commit()

        val updated = WatchState(
            timers = WatchTimer.listFromJson(timersJson),
            lastSyncMillis = lastSyncMillis,
            isSignedIn = isSignedIn,
            sessionExpired = sessionExpired,
            demoMode = demoMode,
            statusMessage = statusMessage,
            maxTileTimers = clampedMax,
            showDeviceName = showDeviceName,
            showFinishTime = showFinishTime,
            hasReceivedSync = true
        )
        _state.value = updated
        return updated
    }
}
