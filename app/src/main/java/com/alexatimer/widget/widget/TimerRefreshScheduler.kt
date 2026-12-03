package com.alexatimer.widget.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.alexatimer.widget.data.SessionStore
import com.alexatimer.widget.data.TimerStatus

object TimerRefreshScheduler {

    private const val REQUEST_CODE_POLL = 1001
    private const val REQUEST_CODE_EXPIRY = 1003

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    fun schedule(context: Context) {
        val appContext = context.applicationContext
        val widgetManager = AppWidgetManager.getInstance(appContext)
        val widgetIds = widgetManager.getAppWidgetIds(
            ComponentName(appContext, AlexaTimerWidgetProvider::class.java)
        )
        if (widgetIds.isEmpty()) {
            cancel(appContext)
            return
        }

        val store = SessionStore(appContext)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // 1. Schedule regular periodic background poll
        val pollIntervalMillis = store.pollIntervalMinutes * 60_000L
        val pollPendingIntent = buildPendingIntent(
            appContext,
            AlexaTimerWidgetProvider.ACTION_POLL_TIMERS,
            REQUEST_CODE_POLL
        )
        alarmManager.cancel(pollPendingIntent)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + pollIntervalMillis,
            pollPendingIntent
        )

        // 2. Schedule dedicated exact wake-up right when the soonest running timer reaches 00:00
        val expiryPendingIntent = buildPendingIntent(
            appContext,
            AlexaTimerWidgetProvider.ACTION_TIMER_EXPIRED,
            REQUEST_CODE_EXPIRY
        )
        alarmManager.cancel(expiryPendingIntent)

        val nowMillis = System.currentTimeMillis()
        val soonestEndMillis = store.getCachedTimers()
            .filter { it.status == TimerStatus.RUNNING && it.endTimeMillis > nowMillis }
            .minOfOrNull { it.endTimeMillis }

        if (soonestEndMillis != null) {
            val delayMillis = (soonestEndMillis - nowMillis + 1_000L).coerceAtLeast(1_500L)
            val triggerAtElapsed = SystemClock.elapsedRealtime() + delayMillis
            if (canScheduleExact(appContext)) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsed,
                    expiryPendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsed,
                    expiryPendingIntent
                )
            }
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(
            buildPendingIntent(appContext, AlexaTimerWidgetProvider.ACTION_POLL_TIMERS, REQUEST_CODE_POLL)
        )
        alarmManager.cancel(
            buildPendingIntent(appContext, AlexaTimerWidgetProvider.ACTION_TIMER_EXPIRED, REQUEST_CODE_EXPIRY)
        )
    }

    private fun buildPendingIntent(context: Context, actionName: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, AlexaTimerWidgetProvider::class.java).apply {
            action = actionName
            setPackage(context.packageName)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
