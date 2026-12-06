package com.alexatimer.widget.data

import android.content.Context
import com.alexatimer.widget.wear.WatchSyncManager
import com.alexatimer.widget.widget.AlexaTimerWidgetProvider
import com.alexatimer.widget.widget.TimerRefreshScheduler

object TimerRepository {

    suspend fun refreshAndSave(context: Context): AlexaFetchResult {
        val store = SessionStore(context)
        if (store.demoModeEnabled) {
            val sample = AlexaTimer.sampleTimers()
            AlexaTimerWidgetProvider.updateAllWidgets(context)
            WatchSyncManager.pushStateToWatch(context)
            return AlexaFetchResult.Success(sample)
        }

        val cookies = store.cookieHeader
        if (cookies.isNullOrBlank()) {
            AlexaTimerWidgetProvider.updateAllWidgets(context)
            WatchSyncManager.pushStateToWatch(context)
            return AlexaFetchResult.AuthExpired("Not signed in")
        }

        val result = AlexaApiClient.fetchTimers(
            region = store.region,
            cookieHeader = cookies,
            csrfToken = store.csrfToken
        )

        store.lastDebugInfo = result.debugInfo

        when (result) {
            is AlexaFetchResult.Success -> {
                var deviceNames = store.getDeviceNames()
                val needsDeviceLookup = result.timers.any {
                    it.deviceSerialNumber.isNotBlank() && !deviceNames.containsKey(it.deviceSerialNumber)
                }
                if (needsDeviceLookup || deviceNames.isEmpty()) {
                    val fetched = AlexaApiClient.fetchDeviceNameMap(
                        region = store.region,
                        cookieHeader = cookies,
                        csrfToken = store.csrfToken
                    )
                    if (fetched.isNotEmpty()) {
                        deviceNames = fetched
                        store.saveDeviceNames(fetched)
                    }
                }
                val enrichedTimers = result.timers.map { timer ->
                    val resolvedName = deviceNames[timer.deviceSerialNumber].orEmpty()
                    if (resolvedName.isNotEmpty()) timer.copy(deviceName = resolvedName) else timer
                }
                store.saveCachedTimers(enrichedTimers)
                AlexaTimerWidgetProvider.updateAllWidgets(context)
                WatchSyncManager.pushStateToWatch(context)
                TimerRefreshScheduler.schedule(context)
                return result.copy(timers = enrichedTimers)
            }
            is AlexaFetchResult.AuthExpired -> {
                store.sessionExpired = true
                store.lastError = result.reason
            }
            is AlexaFetchResult.Error -> {
                store.lastError = result.message
            }
        }

        AlexaTimerWidgetProvider.updateAllWidgets(context)
        WatchSyncManager.pushStateToWatch(context)
        return result
    }
}
