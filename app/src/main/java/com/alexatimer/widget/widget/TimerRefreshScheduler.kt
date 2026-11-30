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
        val pollIntervalMillis = store.pollIntervalMinutes * 60_000L
        val nowMillis = System.currentTimeMillis()

        // If a running timer will expire before the next poll, wake up right when it ends
        // so the widget clears it immediately instead of counting into negative numbers.
        val soonestExpiryDelay = store.getCachedTimers()
            .filter { it.status == TimerStatus.RUNNING && it.endTimeMillis > nowMillis }
            .minOfOrNull { it.endTimeMillis - nowMillis + 2_000L }

        val delayMillis = if (soonestExpiryDelay != null && soonestExpiryDelay < pollIntervalMillis) {
            soonestExpiryDelay.coerceAtLeast(3_000L)
        } else {
            pollIntervalMillis
        }

        val triggerAtElapsed = SystemClock.elapsedRealtime() + delayMillis
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildPollPendingIntent(appContext)

        alarmManager.cancel(pendingIntent)

        val canScheduleExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()

        if (soonestExpiryDelay != null && canScheduleExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsed,
                pendingIntent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsed,
                pendingIntent
            )
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(buildPollPendingIntent(appContext))
    }

    private fun buildPollPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AlexaTimerWidgetProvider::class.java).apply {
            action = AlexaTimerWidgetProvider.ACTION_POLL_TIMERS
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_POLL,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
