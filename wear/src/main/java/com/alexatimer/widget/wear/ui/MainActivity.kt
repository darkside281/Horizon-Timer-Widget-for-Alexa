package com.alexatimer.widget.wear.ui

import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.rememberActiveFocusRequester
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.alexatimer.widget.wear.data.WatchStateStore
import com.alexatimer.widget.wear.data.WatchTimer
import com.alexatimer.widget.wear.data.WatchTimerStatus
import com.alexatimer.widget.wear.data.WearGitHubUpdateChecker
import com.alexatimer.widget.wear.data.WearUpdateCheckResult
import com.alexatimer.widget.wear.sync.PhoneSyncClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgTop = Color(0xFF141B38)
private val BgDark = Color(0xFF090D1C)
private val CardDark = Color(0xFF151E34)
private val CardBorder = Color(0x3338BDF8)
private val AccentCyan = Color(0xFF38BDF8)
private val AccentTeal = Color(0xFF2DD4BF)
private val AccentAmber = Color(0xFFF59E0B)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchStateStore.load(this)
        setContent {
            MaterialTheme {
                WearAppRoot()
            }
        }
    }
}

@Composable
private fun WearAppRoot() {
    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.4.2"
        }.getOrDefault("1.4.2")
    }

    var showAbout by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<WearUpdateCheckResult?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }

    // Automatic Wear-only update check on launch (throttled to every 6 hours)
    LaunchedEffect(Unit) {
        if (WearGitHubUpdateChecker.shouldRunAutoCheck(context)) {
            WearGitHubUpdateChecker.markAutoCheckRan(context)
            val result = WearGitHubUpdateChecker.checkForWearUpdate(appVersion)
            if (result is WearUpdateCheckResult.UpdateAvailable) {
                updateResult = result
            }
        }
    }

    if (showAbout) {
        BackHandler { showAbout = false }
        WearAboutScreen(
            appVersion = appVersion,
            updateResult = updateResult,
            isCheckingUpdate = isCheckingUpdate,
            onUpdateResultChanged = { updateResult = it },
            onCheckingChanged = { isCheckingUpdate = it },
            onBack = { showAbout = false }
        )
    } else {
        WearTimersScreen(
            availableUpdate = updateResult as? WearUpdateCheckResult.UpdateAvailable,
            onOpenAbout = { showAbout = true }
        )
    }
}

@OptIn(ExperimentalWearFoundationApi::class)
@Composable
private fun WearTimersScreen(
    availableUpdate: WearUpdateCheckResult.UpdateAvailable?,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val watchState by WatchStateStore.state.collectAsState()
    val listState = rememberScalingLazyListState()
    val focusRequester = rememberActiveFocusRequester()

    var isSyncing by remember { mutableStateOf(false) }
    var syncHint by remember { mutableStateOf("") }
    var expiryCheckMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val backgroundBrush = remember {
        Brush.verticalGradient(colors = listOf(BgTop, BgDark))
    }

    LaunchedEffect(Unit) {
        WatchStateStore.load(context)
        PhoneSyncClient.pullLatestFromDataLayer(context)
    }

    LaunchedEffect(watchState.lastSyncMillis, watchState.timers) {
        if (isSyncing) {
            isSyncing = false
            syncHint = ""
        }
        expiryCheckMillis = System.currentTimeMillis()
    }

    val liveTimers = remember(watchState.timers, expiryCheckMillis) {
        watchState.timers.filterNot { it.isExpired(expiryCheckMillis) }
    }
    LaunchedEffect(liveTimers) {
        val soonestEnd = liveTimers
            .filter { it.status == WatchTimerStatus.RUNNING }
            .minOfOrNull { it.endTimeMillis }
        if (soonestEnd != null) {
            val waitMs = (soonestEnd - System.currentTimeMillis() + 500L).coerceAtLeast(1_000L)
            delay(waitMs)
            expiryCheckMillis = System.currentTimeMillis()
        }
    }

    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundBrush)
                .rotaryScrollable(
                    behavior = RotaryScrollableDefaults.behavior(scrollableState = listState),
                    focusRequester = focusRequester
                ),
            state = listState,
            autoCentering = AutoCenteringParams(itemIndex = 0),
            contentPadding = PaddingValues(top = 26.dp, bottom = 36.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item(key = "header") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Alexa Timers",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    val subtitle = remember(syncHint, watchState.demoMode, watchState.lastSyncMillis) {
                        when {
                            syncHint.isNotBlank() -> syncHint
                            watchState.demoMode -> "Demo Mode"
                            watchState.lastSyncMillis > 0L -> {
                                val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                                "Synced ${fmt.format(Date(watchState.lastSyncMillis))}"
                            }
                            else -> "Configured on phone"
                        }
                    }
                    Text(
                        text = subtitle,
                        color = TextMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (availableUpdate != null) {
                item(key = "update_banner") {
                    CompactChip(
                        onClick = onOpenAbout,
                        label = {
                            Text(
                                text = "Update ${availableUpdate.latestVersion}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        colors = ChipDefaults.primaryChipColors(
                            backgroundColor = AccentCyan,
                            contentColor = BgDark
                        )
                    )
                }
            }

            if (!watchState.hasReceivedSync) {
                item(key = "waiting") {
                    StatusCard(
                        title = "Waiting for phone",
                        body = "Open Horizon on your phone and tap Sync to Watch."
                    )
                }
            } else if (!watchState.demoMode && (watchState.sessionExpired || !watchState.isSignedIn)) {
                item(key = "auth_needed") {
                    StatusCard(
                        title = if (watchState.sessionExpired) "Session expired" else "Not signed in",
                        body = "Sign in to Amazon in the Horizon app on your phone."
                    )
                }
                item(key = "open_phone") {
                    CompactChip(
                        onClick = {
                            scope.launch {
                                val sent = PhoneSyncClient.requestOpenPhoneApp(context)
                                syncHint = if (sent) "Opened on phone" else "Phone not connected"
                            }
                        },
                        label = { Text("Open on Phone", fontSize = 12.sp) },
                        colors = ChipDefaults.primaryChipColors(
                            backgroundColor = AccentCyan,
                            contentColor = BgDark
                        )
                    )
                }
            } else if (liveTimers.isEmpty()) {
                item(key = "empty") {
                    StatusCard(
                        title = "No active timers",
                        body = "Ask Alexa to set a timer on an Echo speaker."
                    )
                }
            } else {
                items(liveTimers, key = { it.id }) { timer ->
                    WearTimerCard(
                        timer = timer,
                        is24Hour = is24Hour,
                        showDeviceName = watchState.showDeviceName,
                        showFinishTime = watchState.showFinishTime
                    )
                }
            }

            item(key = "refresh") {
                Spacer(modifier = Modifier.height(2.dp))
                CompactChip(
                    onClick = {
                        if (!isSyncing) {
                            isSyncing = true
                            syncHint = "Syncing..."
                            scope.launch {
                                val sent = PhoneSyncClient.requestPhoneRefresh(context)
                                if (!sent) {
                                    PhoneSyncClient.pullLatestFromDataLayer(context)
                                    syncHint = "Phone not connected"
                                    isSyncing = false
                                } else {
                                    delay(5_000L)
                                    if (isSyncing) {
                                        isSyncing = false
                                        syncHint = ""
                                    }
                                }
                            }
                        }
                    },
                    icon = if (isSyncing) {
                        {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                indicatorColor = AccentCyan
                            )
                        }
                    } else null,
                    label = {
                        Text(
                            text = if (isSyncing) "Syncing" else "Refresh",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = CardDark,
                        contentColor = AccentCyan
                    )
                )
            }

            item(key = "about") {
                CompactChip(
                    onClick = onOpenAbout,
                    label = {
                        Text(
                            text = if (availableUpdate != null) "About • Update" else "About",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = CardDark,
                        contentColor = TextMuted
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalWearFoundationApi::class)
@Composable
private fun WearAboutScreen(
    appVersion: String,
    updateResult: WearUpdateCheckResult?,
    isCheckingUpdate: Boolean,
    onUpdateResultChanged: (WearUpdateCheckResult?) -> Unit,
    onCheckingChanged: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberScalingLazyListState()
    val focusRequester = rememberActiveFocusRequester()

    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var downloadStatus by remember { mutableStateOf("") }
    var downloadedFile by remember { mutableStateOf<File?>(null) }

    val backgroundBrush = remember {
        Brush.verticalGradient(colors = listOf(BgTop, BgDark))
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundBrush)
                .rotaryScrollable(
                    behavior = RotaryScrollableDefaults.behavior(scrollableState = listState),
                    focusRequester = focusRequester
                ),
            state = listState,
            autoCentering = AutoCenteringParams(itemIndex = 0),
            contentPadding = PaddingValues(top = 26.dp, bottom = 36.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item(key = "about_header") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Horizon Alexa",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Wear OS v$appVersion",
                        color = AccentCyan,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            item(key = "about_info") {
                StatusCard(
                    title = "Wear Companion",
                    body = "Live Echo timers synced from your phone. Auto-updater only checks Wear APKs."
                )
            }

            item(key = "check_update_btn") {
                CompactChip(
                    onClick = {
                        if (!isCheckingUpdate && !isDownloading) {
                            onCheckingChanged(true)
                            downloadStatus = ""
                            scope.launch {
                                val res = WearGitHubUpdateChecker.checkForWearUpdate(appVersion)
                                WearGitHubUpdateChecker.markAutoCheckRan(context)
                                onUpdateResultChanged(res)
                                onCheckingChanged(false)
                            }
                        }
                    },
                    icon = if (isCheckingUpdate) {
                        {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                indicatorColor = AccentCyan
                            )
                        }
                    } else null,
                    label = {
                        Text(
                            text = if (isCheckingUpdate) "Checking..." else "Check Updates",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = CardDark,
                        contentColor = AccentCyan
                    )
                )
            }

            when (val res = updateResult) {
                is WearUpdateCheckResult.UpToDate -> {
                    item(key = "up_to_date") {
                        Text(
                            text = "Up to date (v${res.currentVersion})",
                            color = AccentTeal,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                is WearUpdateCheckResult.UpdateAvailable -> {
                    item(key = "update_details") {
                        StatusCard(
                            title = "Update ${res.latestVersion}",
                            body = res.apkName
                        )
                    }
                    item(key = "install_btn") {
                        CompactChip(
                            onClick = {
                                if (isDownloading) return@CompactChip
                                val existing = downloadedFile
                                if (existing != null && existing.exists()) {
                                    val launched = WearGitHubUpdateChecker.launchApkInstaller(context, existing)
                                    downloadStatus = if (launched) {
                                        "Installer opened"
                                    } else {
                                        "Allow unknown apps, then tap Install"
                                    }
                                    return@CompactChip
                                }
                                isDownloading = true
                                downloadProgress = 0
                                downloadStatus = "Downloading Wear APK..."
                                scope.launch {
                                    val result = WearGitHubUpdateChecker.downloadWearApk(
                                        context = context,
                                        downloadUrl = res.apkDownloadUrl,
                                        onProgress = { pct -> downloadProgress = pct }
                                    )
                                    isDownloading = false
                                    result.onSuccess { file ->
                                        downloadedFile = file
                                        val launched = WearGitHubUpdateChecker.launchApkInstaller(context, file)
                                        downloadStatus = if (launched) {
                                            "Installer opened"
                                        } else {
                                            "Allow unknown apps, then tap Install"
                                        }
                                    }.onFailure { err ->
                                        downloadStatus = err.message ?: "Download failed"
                                    }
                                }
                            },
                            icon = if (isDownloading) {
                                {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        indicatorColor = BgDark
                                    )
                                }
                            } else null,
                            label = {
                                val label = when {
                                    isDownloading -> "Downloading $downloadProgress%"
                                    downloadedFile != null -> "Install ${res.latestVersion}"
                                    else -> "Download & Install"
                                }
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            colors = ChipDefaults.primaryChipColors(
                                backgroundColor = AccentCyan,
                                contentColor = BgDark
                            )
                        )
                    }
                }
                is WearUpdateCheckResult.Error -> {
                    item(key = "update_error") {
                        Text(
                            text = res.message,
                            color = AccentAmber,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                null -> Unit
            }

            if (downloadStatus.isNotBlank()) {
                item(key = "download_status") {
                    Text(
                        text = downloadStatus,
                        color = TextMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            item(key = "back_btn") {
                Spacer(modifier = Modifier.height(2.dp))
                CompactChip(
                    onClick = onBack,
                    label = { Text("Back", fontSize = 12.sp) },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = CardDark,
                        contentColor = TextPrimary
                    )
                )
            }
        }
    }
}

@Composable
private fun WearTimerCard(
    timer: WatchTimer,
    is24Hour: Boolean,
    showDeviceName: Boolean,
    showFinishTime: Boolean
) {
    val isPaused = timer.status == WatchTimerStatus.PAUSED
    val endTimeText = remember(timer.endTimeMillis, isPaused, showFinishTime, is24Hour) {
        if (showFinishTime && !isPaused && timer.endTimeMillis > 0L) {
            val pattern = if (is24Hour) "HH:mm" else "h:mm a"
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timer.endTimeMillis))
        } else {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardDark)
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isPaused) AccentAmber else AccentTeal)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = timer.label,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            LiveCountdownText(timer = timer)
            if (endTimeText != null) {
                Text(
                    text = endTimeText,
                    color = TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }

        if (showDeviceName && timer.deviceName.isNotBlank()) {
            Text(
                text = timer.deviceName,
                color = TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Isolated 1-second ticker so only this single Text recomposes while running,
 * keeping ScalingLazyColumn scrolling at a steady 60fps.
 */
@Composable
private fun LiveCountdownText(timer: WatchTimer) {
    val isPaused = timer.status == WatchTimerStatus.PAUSED
    var displayText by remember(timer.id, timer.endTimeMillis, timer.remainingMillis, isPaused) {
        mutableStateOf(
            if (isPaused) {
                "${WatchTimer.formatDuration(timer.remainingMillis)} (Paused)"
            } else {
                WatchTimer.formatDuration(timer.currentRemainingMillis())
            }
        )
    }

    if (!isPaused) {
        LaunchedEffect(timer.id, timer.endTimeMillis) {
            while (true) {
                val now = System.currentTimeMillis()
                val remaining = timer.currentRemainingMillis(now)
                displayText = WatchTimer.formatDuration(remaining)
                if (remaining <= 0L) break
                val delayMs = (remaining % 1_000L).let { if (it in 1L..999L) it else 1_000L }
                delay(delayMs)
            }
        }
    }

    Text(
        text = displayText,
        color = if (isPaused) AccentAmber else AccentCyan,
        style = TextStyle(
            fontSize = 19.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum"
        ),
        maxLines = 1
    )
}

@Composable
private fun StatusCard(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardDark)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Text(
            text = body,
            color = TextMuted,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
    }
}
