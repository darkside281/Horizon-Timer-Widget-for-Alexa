package com.alexatimer.widget.wear.tile

import android.text.format.DateFormat
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.DynamicBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.alexatimer.widget.wear.data.WatchState
import com.alexatimer.widget.wear.data.WatchStateStore
import com.alexatimer.widget.wear.data.WatchTimer
import com.alexatimer.widget.wear.data.WatchTimerStatus
import com.alexatimer.widget.wear.sync.PhoneSyncClient
import com.alexatimer.widget.wear.ui.MainActivity
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

class AlexaTimerTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest
    ): ListenableFuture<TileBuilders.Tile> {
        if (requestParams.currentState.lastClickableId == ID_CLICK_REFRESH) {
            serviceScope.launch {
                PhoneSyncClient.requestPhoneRefresh(applicationContext)
            }
        }

        val state = WatchStateStore.load(applicationContext)
        val nowMillis = System.currentTimeMillis()
        val liveTimers = state.timers.filterNot { it.isExpired(nowMillis) }

        val deviceParams = requestParams.deviceConfiguration
        val layout = buildTileLayout(state, liveTimers, nowMillis, deviceParams)

        // Schedule a tile refresh soon after the earliest running timer expires (or every 5m)
        val nextExpiryMs = liveTimers
            .filter { it.status == WatchTimerStatus.RUNNING }
            .minOfOrNull { (it.endTimeMillis - nowMillis).coerceAtLeast(30_000L) }
            ?: 300_000L

        val timeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(
                        LayoutElementBuilders.Layout.Builder()
                            .setRoot(layout)
                            .build()
                    )
                    .build()
            )
            .build()

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(nextExpiryMs.coerceAtMost(300_000L))
            .setTileTimeline(timeline)
            .build()

        return Futures.immediateFuture(tile)
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> {
        return Futures.immediateFuture(
            ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build()
        )
    }

    private fun buildTileLayout(
        state: WatchState,
        liveTimers: List<WatchTimer>,
        nowMillis: Long,
        deviceParams: DeviceParameters
    ): LayoutElementBuilders.LayoutElement {
        val openAppClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_CLICK_OPEN_APP)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .build()
                    )
                    .build()
            )
            .build()

        val refreshClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_CLICK_REFRESH)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val titleElement = Text.Builder(this, "Alexa Timers")
            .setTypography(Typography.TYPOGRAPHY_CAPTION1)
            .setColor(argb(COLOR_TEXT_MUTED))
            .build()

        val contentColumn = LayoutElementBuilders.Column.Builder()
            .setWidth(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(openAppClickable)
                    .build()
            )

        val emptyMessage = when {
            !state.hasReceivedSync -> "Sync from Horizon app\non your phone"
            !state.demoMode && state.sessionExpired -> "Session expired\nSign in on phone"
            !state.demoMode && !state.isSignedIn -> "Not signed in\nOpen app on phone"
            liveTimers.isEmpty() -> "No active timers"
            else -> null
        }

        if (emptyMessage != null) {
            contentColumn.addContent(
                Text.Builder(this, emptyMessage)
                    .setTypography(Typography.TYPOGRAPHY_BODY2)
                    .setColor(argb(COLOR_TEXT_MUTED))
                    .setMaxLines(2)
                    .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
                    .build()
            )
        } else {
            val maxVisible = state.maxTileTimers.coerceIn(1, 3)
            val visibleTimers = liveTimers.take(maxVisible)
            visibleTimers.forEachIndexed { index, timer ->
                if (index > 0) {
                    contentColumn.addContent(
                        LayoutElementBuilders.Spacer.Builder()
                            .setHeight(dp(4f))
                            .build()
                    )
                }
                contentColumn.addContent(
                    buildTimerRow(
                        timer = timer,
                        nowMillis = nowMillis,
                        showDeviceName = state.showDeviceName,
                        showFinishTime = state.showFinishTime,
                        compact = visibleTimers.size >= 3
                    )
                )
            }
            if (liveTimers.size > visibleTimers.size) {
                val extra = liveTimers.size - visibleTimers.size
                contentColumn.addContent(
                    LayoutElementBuilders.Spacer.Builder().setHeight(dp(3f)).build()
                )
                contentColumn.addContent(
                    Text.Builder(this, "+$extra more")
                        .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                        .setColor(argb(COLOR_TEXT_MUTED))
                        .build()
                )
            }
        }

        val refreshChip = CompactChip.Builder(this, "Refresh", refreshClickable, deviceParams)
            .setChipColors(ChipColors(argb(COLOR_CARD), argb(COLOR_CYAN)))
            .build()

        return PrimaryLayout.Builder(deviceParams)
            .setResponsiveContentInsetEnabled(true)
            .setPrimaryLabelTextContent(titleElement)
            .setContent(contentColumn.build())
            .setPrimaryChipContent(refreshChip)
            .build()
    }

    private fun buildTimerRow(
        timer: WatchTimer,
        nowMillis: Long,
        showDeviceName: Boolean,
        showFinishTime: Boolean,
        compact: Boolean
    ): LayoutElementBuilders.LayoutElement {
        val isPaused = timer.status == WatchTimerStatus.PAUSED
        val remainingMillis = timer.currentRemainingMillis(nowMillis)
        val staticDuration = WatchTimer.formatDuration(remainingMillis)

        val endTimeSuffix = if (showFinishTime && !isPaused && timer.endTimeMillis > 0L) {
            val pattern = if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a"
            " · " + SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timer.endTimeMillis))
        } else {
            ""
        }

        val labelText = if (showDeviceName && timer.deviceName.isNotBlank()) {
            "${timer.label} (${timer.deviceName})"
        } else {
            timer.label
        }

        val countdownProp = if (!isPaused && timer.endTimeMillis > nowMillis) {
            buildLiveCountdownStringProp(
                endTimeMillis = timer.endTimeMillis,
                staticFallback = "$staticDuration$endTimeSuffix",
                suffix = endTimeSuffix
            )
        } else {
            TypeBuilders.StringProp.Builder("$staticDuration (Paused)").build()
        }

        val layoutConstraint = TypeBuilders.StringLayoutConstraint.Builder(
            if (endTimeSuffix.isNotEmpty()) "0:00:00$endTimeSuffix" else "0:00:00"
        )
            .setAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
            .build()

        val countdownText = LayoutElementBuilders.Text.Builder()
            .setText(countdownProp)
            .setLayoutConstraintsForDynamicText(layoutConstraint)
            .setMaxLines(1)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(
                        androidx.wear.protolayout.DimensionBuilders.sp(if (compact) 14f else 17f)
                    )
                    .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                    .setColor(argb(if (isPaused) COLOR_AMBER else COLOR_CYAN))
                    .build()
            )
            .build()

        val labelElement = Text.Builder(this, labelText)
            .setTypography(if (compact) Typography.TYPOGRAPHY_CAPTION2 else Typography.TYPOGRAPHY_CAPTION1)
            .setColor(argb(COLOR_TEXT_PRIMARY))
            .setMaxLines(1)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE)
            .build()

        val inner = LayoutElementBuilders.Column.Builder()
            .setWidth(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(labelElement)
            .addContent(countdownText)
            .build()

        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(wrap())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(COLOR_CARD))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder()
                                    .setRadius(dp(12f))
                                    .build()
                            )
                            .build()
                    )
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(dp(8f))
                            .setEnd(dp(8f))
                            .setTop(dp(if (compact) 3f else 5f))
                            .setBottom(dp(if (compact) 3f else 5f))
                            .build()
                    )
                    .build()
            )
            .addContent(inner)
            .build()
    }

    private fun buildLiveCountdownStringProp(
        endTimeMillis: Long,
        staticFallback: String,
        suffix: String
    ): TypeBuilders.StringProp {
        val now = DynamicBuilders.DynamicInstant.platformTimeWithSecondsPrecision()
        val target = DynamicBuilders.DynamicInstant.withSecondsPrecision(
            Instant.ofEpochMilli(endTimeMillis)
        )
        val duration = now.durationUntil(target)
        val twoDigits = DynamicBuilders.DynamicInt32.IntFormatter.Builder()
            .setMinIntegerDigits(2)
            .build()

        val hoursPart = duration.hoursPart
        val minutesStr = duration.minutesPart.format(twoDigits)
        val secondsStr = duration.secondsPart.format(twoDigits)

        val mmSs = minutesStr
            .concat(DynamicBuilders.DynamicString.constant(":"))
            .concat(secondsStr)

        val hhMmSs = hoursPart.format()
            .concat(DynamicBuilders.DynamicString.constant(":"))
            .concat(mmSs)

        val formatted = DynamicBuilders.DynamicString.onCondition(hoursPart.gt(0))
            .use(hhMmSs)
            .elseUse(mmSs)

        val withSuffix = if (suffix.isNotEmpty()) {
            formatted.concat(DynamicBuilders.DynamicString.constant(suffix))
        } else {
            formatted
        }

        val finalDynamic = DynamicBuilders.DynamicString.onCondition(duration.secondsPart.lt(0))
            .use(DynamicBuilders.DynamicString.constant("00:00"))
            .elseUse(withSuffix)

        return TypeBuilders.StringProp.Builder(staticFallback)
            .setDynamicValue(finalDynamic)
            .build()
    }

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val ID_CLICK_OPEN_APP = "open_app"
        private const val ID_CLICK_REFRESH = "refresh_timers"

        private const val COLOR_CARD = 0xFF151E34.toInt()
        private const val COLOR_CYAN = 0xFF38BDF8.toInt()
        private const val COLOR_AMBER = 0xFFF59E0B.toInt()
        private const val COLOR_TEXT_PRIMARY = 0xFFF8FAFC.toInt()
        private const val COLOR_TEXT_MUTED = 0xFF94A3B8.toInt()
    }
}
