package com.alexatimer.widget.wear

import android.content.Context
import com.alexatimer.widget.data.AlexaTimer
import com.alexatimer.widget.data.SessionStore
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

object WatchSyncManager {

    const val PATH_WATCH_STATE = "/horizon/watch_state"
    const val PATH_REQUEST_REFRESH = "/horizon/request_refresh"
    const val PATH_OPEN_PHONE_APP = "/horizon/open_phone_app"

    const val KEY_TIMERS_JSON = "timers_json"
    const val KEY_LAST_SYNC_MILLIS = "last_sync_millis"
    const val KEY_IS_SIGNED_IN = "is_signed_in"
    const val KEY_SESSION_EXPIRED = "session_expired"
    const val KEY_DEMO_MODE = "demo_mode"
    const val KEY_STATUS_MESSAGE = "status_message"
    const val KEY_MAX_TILE_TIMERS = "max_tile_timers"
    const val KEY_SHOW_DEVICE_NAME = "show_device_name"
    const val KEY_SHOW_FINISH_TIME = "show_finish_time"
    const val KEY_UPDATED_AT_MILLIS = "updated_at_millis"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun pushStateToWatchAsync(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            pushStateToWatch(appContext)
        }
    }

    suspend fun pushStateToWatch(context: Context): Boolean {
        val appContext = context.applicationContext
        val store = SessionStore(appContext)
        val nowMillis = System.currentTimeMillis()
        val timers = if (store.demoModeEnabled || store.isSignedIn) {
            store.getCachedTimers().filterNot { it.isExpired(nowMillis) }
        } else {
            emptyList()
        }

        return runCatching {
            val request = PutDataMapRequest.create(PATH_WATCH_STATE).apply {
                dataMap.putString(KEY_TIMERS_JSON, AlexaTimer.listToJson(timers))
                dataMap.putLong(KEY_LAST_SYNC_MILLIS, store.lastSyncMillis)
                dataMap.putBoolean(KEY_IS_SIGNED_IN, store.isSignedIn)
                dataMap.putBoolean(KEY_SESSION_EXPIRED, store.sessionExpired)
                dataMap.putBoolean(KEY_DEMO_MODE, store.demoModeEnabled)
                dataMap.putString(KEY_STATUS_MESSAGE, store.lastError.orEmpty())
                dataMap.putInt(KEY_MAX_TILE_TIMERS, store.watchMaxTileTimers)
                dataMap.putBoolean(KEY_SHOW_DEVICE_NAME, store.watchShowDeviceName)
                dataMap.putBoolean(KEY_SHOW_FINISH_TIME, store.watchShowFinishTime)
                dataMap.putLong(KEY_UPDATED_AT_MILLIS, nowMillis)
            }.asPutDataRequest().setUrgent()

            Wearable.getDataClient(appContext).putDataItem(request).await()
            true
        }.getOrDefault(false)
    }

    suspend fun getConnectedWatchNames(context: Context): List<String> {
        val appContext = context.applicationContext
        return runCatching {
            Wearable.getNodeClient(appContext)
                .connectedNodes
                .await()
                .map { node -> node.displayName.ifBlank { node.id } }
        }.getOrDefault(emptyList())
    }
}
