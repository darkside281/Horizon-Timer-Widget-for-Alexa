package com.alexatimer.widget.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.alexatimer.widget.data.SessionStore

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
        val intervalMillis = store.pollIntervalMinutes * 60_000L
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildPollPendingIntent(appContext)

        alarmManager.cancel(pendingIntent)
        alarmManager.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + intervalMillis,
            intervalMillis,
            pendingIntent
        )
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(buildPollPendingIntent(appContext))
    }

    private fun buildPollPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AlexaTimerWidgetProvider::class.java).apply {
            action = AlexaTimerWidgetProvider.ACTION_POLL_TIMERS
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_POLL,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
