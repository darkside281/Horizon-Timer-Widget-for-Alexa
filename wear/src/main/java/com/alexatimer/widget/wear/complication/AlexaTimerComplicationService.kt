package com.alexatimer.widget.wear.complication

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.alexatimer.widget.wear.data.WatchStateStore
import com.alexatimer.widget.wear.data.WatchTimer
import com.alexatimer.widget.wear.data.WatchTimerStatus
import com.alexatimer.widget.wear.ui.MainActivity
import java.time.Instant

class AlexaTimerComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val sampleEnd = Instant.now().plusSeconds(8 * 60 + 35)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = TimeDifferenceComplicationText.Builder(
                    TimeDifferenceStyle.SHORT_SINGLE_UNIT,
                    CountDownTimeReference(sampleEnd)
                ).build(),
                contentDescription = PlainComplicationText.Builder("Alexa Timer").build()
            )
                .setTitle(PlainComplicationText.Builder("Pasta").build())
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = TimeDifferenceComplicationText.Builder(
                    TimeDifferenceStyle.STOPWATCH,
                    CountDownTimeReference(sampleEnd)
                ).build(),
                contentDescription = PlainComplicationText.Builder("Alexa Timer").build()
            )
                .setTitle(PlainComplicationText.Builder("Pasta · Kitchen").build())
                .build()

            else -> null
        }
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val state = WatchStateStore.load(applicationContext)
        val nowMillis = System.currentTimeMillis()
        val liveTimers = state.timers.filterNot { it.isExpired(nowMillis) }
        val nextTimer = liveTimers.firstOrNull { it.status == WatchTimerStatus.RUNNING }
            ?: liveTimers.firstOrNull()

        val tapAction = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (nextTimer == null) {
            val emptyText = PlainComplicationText.Builder("--:--").build()
            val emptyTitle = PlainComplicationText.Builder("Alexa").build()
            return when (request.complicationType) {
                ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                    text = emptyText,
                    contentDescription = PlainComplicationText.Builder("No active Alexa timers").build()
                )
                    .setTitle(emptyTitle)
                    .setTapAction(tapAction)
                    .build()

                ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                    text = PlainComplicationText.Builder("No active timers").build(),
                    contentDescription = PlainComplicationText.Builder("No active Alexa timers").build()
                )
                    .setTitle(emptyTitle)
                    .setTapAction(tapAction)
                    .build()

                else -> null
            }
        }

        val isRunning = nextTimer.status == WatchTimerStatus.RUNNING && nextTimer.endTimeMillis > nowMillis
        val titleText = if (state.showDeviceName && nextTimer.deviceName.isNotBlank()) {
            "${nextTimer.label} · ${nextTimer.deviceName}"
        } else {
            nextTimer.label
        }

        return when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> {
                val text = if (isRunning) {
                    TimeDifferenceComplicationText.Builder(
                        TimeDifferenceStyle.SHORT_SINGLE_UNIT,
                        CountDownTimeReference(Instant.ofEpochMilli(nextTimer.endTimeMillis))
                    ).build()
                } else {
                    PlainComplicationText.Builder(
                        WatchTimer.formatDuration(nextTimer.remainingMillis)
                    ).build()
                }
                ShortTextComplicationData.Builder(
                    text = text,
                    contentDescription = PlainComplicationText.Builder("Alexa timer ${nextTimer.label}").build()
                )
                    .setTitle(PlainComplicationText.Builder(nextTimer.label).build())
                    .setTapAction(tapAction)
                    .build()
            }

            ComplicationType.LONG_TEXT -> {
                val text = if (isRunning) {
                    TimeDifferenceComplicationText.Builder(
                        TimeDifferenceStyle.STOPWATCH,
                        CountDownTimeReference(Instant.ofEpochMilli(nextTimer.endTimeMillis))
                    ).build()
                } else {
                    PlainComplicationText.Builder(
                        "${WatchTimer.formatDuration(nextTimer.remainingMillis)} (Paused)"
                    ).build()
                }
                LongTextComplicationData.Builder(
                    text = text,
                    contentDescription = PlainComplicationText.Builder("Alexa timer ${nextTimer.label}").build()
                )
                    .setTitle(PlainComplicationText.Builder(titleText).build())
                    .setTapAction(tapAction)
                    .build()
            }

            else -> null
        }
    }
}
