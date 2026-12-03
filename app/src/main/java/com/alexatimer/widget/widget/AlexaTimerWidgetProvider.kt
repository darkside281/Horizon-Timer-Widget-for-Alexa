package com.alexatimer.widget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import com.alexatimer.widget.R
import com.alexatimer.widget.data.AlexaTimer
import com.alexatimer.widget.data.SessionStore
import com.alexatimer.widget.data.TimerRepository
import com.alexatimer.widget.data.TimerStatus
import com.alexatimer.widget.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlexaTimerWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        TimerRefreshScheduler.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        TimerRefreshScheduler.cancel(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateAllWidgets(context)
        TimerRefreshScheduler.schedule(context)

        val store = SessionStore(context)
        if (store.isSignedIn && !store.demoModeEnabled) {
            triggerAsyncRefresh(context)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_MANUAL_REFRESH -> {
                updateAllWidgets(context, statusOverride = "Syncing...")
                TimerRefreshScheduler.schedule(context)
                triggerAsyncRefresh(context)
            }
            ACTION_POLL_TIMERS, ACTION_TIMER_EXPIRED -> {
                // Immediately repaint from cache first so any just-expired timer disappears right at 00:00
                updateAllWidgets(context)
                TimerRefreshScheduler.schedule(context)
                triggerAsyncRefresh(context)
            }
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> {
                TimerRefreshScheduler.schedule(context)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                updateAllWidgets(context)
                TimerRefreshScheduler.schedule(context)
                val store = SessionStore(context)
                if (store.isSignedIn && !store.demoModeEnabled) {
                    triggerAsyncRefresh(context)
                }
            }
        }
    }

    private fun triggerAsyncRefresh(context: Context) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                TimerRepository.refreshAndSave(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MANUAL_REFRESH = "com.alexatimer.widget.ACTION_MANUAL_REFRESH"
        const val ACTION_POLL_TIMERS = "com.alexatimer.widget.ACTION_POLL_TIMERS"
        const val ACTION_TIMER_EXPIRED = "com.alexatimer.widget.ACTION_TIMER_EXPIRED"

        private val ROW_CONTAINER_IDS = intArrayOf(
            R.id.timer_row_1,
            R.id.timer_row_2,
            R.id.timer_row_3
        )
        private val ROW_DOT_IDS = intArrayOf(
            R.id.timer_dot_1,
            R.id.timer_dot_2,
            R.id.timer_dot_3
        )
        private val ROW_LABEL_IDS = intArrayOf(
            R.id.timer_label_1,
            R.id.timer_label_2,
            R.id.timer_label_3
        )
        private val ROW_DEVICE_IDS = intArrayOf(
            R.id.timer_device_1,
            R.id.timer_device_2,
            R.id.timer_device_3
        )
        private val ROW_CHRONO_IDS = intArrayOf(
            R.id.timer_chrono_1,
            R.id.timer_chrono_2,
            R.id.timer_chrono_3
        )
        private val ROW_PAUSED_IDS = intArrayOf(
            R.id.timer_paused_1,
            R.id.timer_paused_2,
            R.id.timer_paused_3
        )

        @Volatile
        var lastUpdateStatus: String = "Not pushed yet"

        fun getWidgetCount(context: Context): Int {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, AlexaTimerWidgetProvider::class.java)
            return manager.getAppWidgetIds(component).size
        }

        fun updateAllWidgets(context: Context, statusOverride: String? = null) {
            val appContext = context.applicationContext
            val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            try {
                val manager = AppWidgetManager.getInstance(appContext)
                val component = ComponentName(appContext, AlexaTimerWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) {
                    lastUpdateStatus = "0 widgets linked (${timeFmt.format(Date())})"
                    return
                }

                val views = buildRemoteViews(appContext, statusOverride)
                manager.updateAppWidget(ids, views)
                lastUpdateStatus = "Pushed to ${ids.size} widget(s) at ${timeFmt.format(Date())}"
            } catch (e: Exception) {
                lastUpdateStatus = "Error: ${e.javaClass.simpleName}: ${e.message}"
            }
        }

        private fun buildRemoteViews(context: Context, statusOverride: String? = null): RemoteViews {
            val store = SessionStore(context)
            val nowMillis = System.currentTimeMillis()

            // Header subtitle (sync status)
            val subtitle = statusOverride ?: when {
                store.demoModeEnabled -> "Demo mode"
                store.sessionExpired -> "Session expired"
                !store.isSignedIn -> "Not signed in"
                store.lastSyncMillis > 0L -> {
                    val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    "Synced ${fmt.format(Date(store.lastSyncMillis))}"
                }
                else -> "Ready"
            }

            // Determine whether we have active timers or an empty/auth state.
            // Using a separate layout resource for empty states forces Android's launcher to
            // inflate a fresh view hierarchy instead of reapplying over a stale Chronometer.
            val emptyMessage: String? = when {
                !store.demoModeEnabled && store.sessionExpired ->
                    "Amazon session expired.\nTap to sign in again."
                !store.demoModeEnabled && !store.isSignedIn ->
                    "Tap to sign in to Amazon\nor enable Demo Mode."
                else -> null
            }

            val timers = if (emptyMessage == null) {
                store.getCachedTimers().filterNot { it.isExpired(nowMillis) }
            } else {
                emptyList()
            }

            if (emptyMessage != null || timers.isEmpty()) {
                val views = RemoteViews(context.packageName, R.layout.widget_alexa_timers_empty)
                bindHeaderAndClicks(context, views, subtitle)
                val message = emptyMessage ?: "No active Alexa timers"
                views.setTextViewText(R.id.widget_empty_text, message)
                return views
            }

            val views = RemoteViews(context.packageName, R.layout.widget_alexa_timers)
            bindHeaderAndClicks(context, views, subtitle)

            // Hide empty text and all timer rows initially
            val elapsedNow = SystemClock.elapsedRealtime()
            views.setViewVisibility(R.id.widget_empty_text, View.GONE)
            for (i in ROW_CONTAINER_IDS.indices) {
                views.setViewVisibility(ROW_CONTAINER_IDS[i], View.GONE)
            }
            views.setViewVisibility(R.id.timer_more_text, View.GONE)

            val visibleCount = minOf(timers.size, ROW_CONTAINER_IDS.size)

            for (i in 0 until visibleCount) {
                val timer = timers[i]
                views.setViewVisibility(ROW_CONTAINER_IDS[i], View.VISIBLE)
                views.setTextViewText(ROW_LABEL_IDS[i], timer.label)
                if (timer.deviceName.isNotBlank()) {
                    views.setViewVisibility(ROW_DEVICE_IDS[i], View.VISIBLE)
                    views.setTextViewText(ROW_DEVICE_IDS[i], timer.deviceName)
                } else {
                    views.setViewVisibility(ROW_DEVICE_IDS[i], View.GONE)
                }

                if (timer.status == TimerStatus.RUNNING) {
                    val remaining = timer.currentRemainingMillis(nowMillis)
                    val baseElapsed = elapsedNow + remaining
                    val endTimePattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
                    val endTimeText = SimpleDateFormat(endTimePattern, Locale.getDefault())
                        .format(Date(timer.endTimeMillis))
                    views.setImageViewResource(ROW_DOT_IDS[i], R.drawable.dot_running)
                    views.setViewVisibility(ROW_CHRONO_IDS[i], View.VISIBLE)
                    views.setViewVisibility(ROW_PAUSED_IDS[i], View.GONE)
                    views.setChronometerCountDown(ROW_CHRONO_IDS[i], true)
                    views.setChronometer(ROW_CHRONO_IDS[i], baseElapsed, "%s / $endTimeText", true)
                } else {
                    val pausedText = "${AlexaTimer.formatDuration(timer.remainingMillis)} (Paused)"
                    views.setImageViewResource(ROW_DOT_IDS[i], R.drawable.dot_paused)
                    views.setViewVisibility(ROW_CHRONO_IDS[i], View.GONE)
                    views.setViewVisibility(ROW_PAUSED_IDS[i], View.VISIBLE)
                    views.setTextViewText(ROW_PAUSED_IDS[i], pausedText)
                }
            }

            if (timers.size > ROW_CONTAINER_IDS.size) {
                val extra = timers.size - ROW_CONTAINER_IDS.size
                views.setViewVisibility(R.id.timer_more_text, View.VISIBLE)
                views.setTextViewText(
                    R.id.timer_more_text,
                    "+$extra more ${if (extra == 1) "timer" else "timers"}"
                )
            }

            return views
        }

        private fun bindHeaderAndClicks(context: Context, views: RemoteViews, subtitle: String) {
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_header_left, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_body_container, openAppPendingIntent)

            val refreshIntent = Intent(context, AlexaTimerWidgetProvider::class.java).apply {
                action = ACTION_MANUAL_REFRESH
                setPackage(context.packageName)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                context,
                1002,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPendingIntent)
            views.setTextViewText(R.id.widget_subtitle, subtitle)
        }
    }
}
