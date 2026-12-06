package com.alexatimer.widget.wear.sync

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.alexatimer.widget.wear.complication.AlexaTimerComplicationService
import com.alexatimer.widget.wear.data.WatchStateStore
import com.alexatimer.widget.wear.tile.AlexaTimerTileService
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

object PhoneSyncClient {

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

    fun applyDataMap(context: Context, dataMap: DataMap) {
        WatchStateStore.save(
            context = context,
            timersJson = dataMap.getString(KEY_TIMERS_JSON, "[]"),
            lastSyncMillis = dataMap.getLong(KEY_LAST_SYNC_MILLIS, 0L),
            isSignedIn = dataMap.getBoolean(KEY_IS_SIGNED_IN, false),
            sessionExpired = dataMap.getBoolean(KEY_SESSION_EXPIRED, false),
            demoMode = dataMap.getBoolean(KEY_DEMO_MODE, false),
            statusMessage = dataMap.getString(KEY_STATUS_MESSAGE, ""),
            maxTileTimers = dataMap.getInt(KEY_MAX_TILE_TIMERS, 3),
            showDeviceName = dataMap.getBoolean(KEY_SHOW_DEVICE_NAME, true),
            showFinishTime = dataMap.getBoolean(KEY_SHOW_FINISH_TIME, true)
        )
        notifyWatchSurfaces(context)
    }

    fun notifyWatchSurfaces(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            TileService.getUpdater(appContext)
                .requestUpdate(AlexaTimerTileService::class.java)
        }
        runCatching {
            ComplicationDataSourceUpdateRequester.create(
                appContext,
                ComponentName(appContext, AlexaTimerComplicationService::class.java)
            ).requestUpdateAll()
        }
    }

    suspend fun pullLatestFromDataLayer(context: Context): Boolean {
        val appContext = context.applicationContext
        return runCatching {
            val uri = Uri.Builder()
                .scheme("wear")
                .path(PATH_WATCH_STATE)
                .build()
            val items = Wearable.getDataClient(appContext).getDataItems(uri).await()
            var applied = false
            try {
                for (item in items) {
                    if (item.uri.path == PATH_WATCH_STATE) {
                        val map = DataMapItem.fromDataItem(item).dataMap
                        applyDataMap(appContext, map)
                        applied = true
                    }
                }
            } finally {
                items.release()
            }
            applied
        }.getOrDefault(false)
    }

    suspend fun requestPhoneRefresh(context: Context): Boolean {
        return sendMessageToConnectedNodes(context, PATH_REQUEST_REFRESH)
    }

    suspend fun requestOpenPhoneApp(context: Context): Boolean {
        return sendMessageToConnectedNodes(context, PATH_OPEN_PHONE_APP)
    }

    private suspend fun sendMessageToConnectedNodes(context: Context, path: String): Boolean {
        val appContext = context.applicationContext
        return runCatching {
            val nodes = Wearable.getNodeClient(appContext).connectedNodes.await()
            if (nodes.isEmpty()) return false
            val messageClient = Wearable.getMessageClient(appContext)
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, path, ByteArray(0)).await()
            }
            true
        }.getOrDefault(false)
    }
}
