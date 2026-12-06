package com.alexatimer.widget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alexatimer.widget.R
import com.alexatimer.widget.data.AlexaFetchResult
import com.alexatimer.widget.data.AlexaRegion
import com.alexatimer.widget.data.AlexaTimer
import com.alexatimer.widget.data.GitHubUpdateChecker
import com.alexatimer.widget.data.SessionStore
import com.alexatimer.widget.data.TimerRepository
import com.alexatimer.widget.data.TimerStatus
import com.alexatimer.widget.data.UpdateCheckResult
import com.alexatimer.widget.wear.WatchSyncManager
import com.alexatimer.widget.widget.AlexaTimerWidgetProvider
import com.alexatimer.widget.widget.TimerRefreshScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        AlexaTimerWidgetProvider.updateAllWidgets(this)
        TimerRefreshScheduler.schedule(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF38BDF8),
                    onPrimary = Color(0xFF090D1C),
                    secondary = Color(0xFF2DD4BF),
                    onSecondary = Color(0xFF090D1C),
                    tertiary = Color(0xFFA855F7),
                    background = Color(0xFF0F172A),
                    onBackground = Color(0xFFF8FAFC),
                    surface = Color(0xFF151E34),
                    onSurface = Color(0xFFF8FAFC),
                    onSurfaceVariant = Color(0xFFCBD5E1)
                )
            ) {
                MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val store = remember { SessionStore(context) }
    val scope = rememberCoroutineScope()

    var selectedRegion by remember { mutableStateOf(store.region) }
    var isSignedIn by remember { mutableStateOf(store.isSignedIn) }
    var sessionExpired by remember { mutableStateOf(store.sessionExpired) }
    var demoMode by remember { mutableStateOf(store.demoModeEnabled) }
    var pollInterval by remember { mutableIntStateOf(store.pollIntervalMinutes) }
    var timers by remember { mutableStateOf(store.getCachedTimers()) }
    var lastSyncMillis by remember { mutableLongStateOf(store.lastSyncMillis) }
    var statusText by remember { mutableStateOf(store.lastError ?: "") }
    var isRefreshing by remember { mutableStateOf(false) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showAbout by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var watchMaxTileTimers by remember { mutableIntStateOf(store.watchMaxTileTimers) }
    var watchShowDeviceName by remember { mutableStateOf(store.watchShowDeviceName) }
    var watchShowFinishTime by remember { mutableStateOf(store.watchShowFinishTime) }
    var connectedWatches by remember { mutableStateOf<List<String>>(emptyList()) }
    var isSyncingWatch by remember { mutableStateOf(false) }
    var watchSyncMessage by remember { mutableStateOf("") }

    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.1.0"
        }.getOrDefault("1.1.0")
    }

    fun reloadFromStore() {
        selectedRegion = store.region
        isSignedIn = store.isSignedIn
        sessionExpired = store.sessionExpired
        demoMode = store.demoModeEnabled
        pollInterval = store.pollIntervalMinutes
        timers = store.getCachedTimers()
        lastSyncMillis = store.lastSyncMillis
        statusText = store.lastError.orEmpty()
    }

    fun refreshNow() {
        if (isRefreshing) return
        isRefreshing = true
        statusText = "Fetching timers..."
        scope.launch {
            val result = TimerRepository.refreshAndSave(context)
            reloadFromStore()
            statusText = when (result) {
                is AlexaFetchResult.Success -> "Found ${result.timers.size} active timer(s)"
                is AlexaFetchResult.AuthExpired -> result.reason
                is AlexaFetchResult.Error -> result.message
            }
            isRefreshing = false
        }
    }

    val loginLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        reloadFromStore()
        if (store.isSignedIn) {
            statusText = "Signed in to ${store.region.displayName}"
            WatchSyncManager.pushStateToWatchAsync(context)
        }
    }

    // Check connected Wear OS watches on launch
    LaunchedEffect(Unit) {
        connectedWatches = WatchSyncManager.getConnectedWatchNames(context)
    }

    // 1-second ticker to update countdown preview in the companion app
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    // Refresh on launch if signed in
    LaunchedEffect(isSignedIn, demoMode) {
        if (isSignedIn && !demoMode) {
            refreshNow()
        }
    }

    val horizonBackground = Brush.linearGradient(
        colors = listOf(
            Color(0xFF1E1B4B),
            Color(0xFF0F172A),
            Color(0xFF042F2E)
        )
    )

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xCC0F172A)
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_horizon_logo),
                            contentDescription = "Horizon logo",
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Horizon Timer Widget for Alexa",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { showAbout = true }) {
                        Text("About", color = Color(0xFF38BDF8))
                    }
                }
            )
        }
    ) { padding ->
        if (showAbout) {
            AlertDialog(
                onDismissRequest = { showAbout = false },
                containerColor = Color(0xFF151E34),
                titleContentColor = Color(0xFFF8FAFC),
                textContentColor = Color(0xFFCBD5E1),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_horizon_logo),
                            contentDescription = "Horizon logo",
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Horizon Timer Widget for Alexa",
                                fontSize = 13.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Version $appVersion",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Displays live-ticking countdown timers, finish times, and Echo device names for Alexa on your Android home screen.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Privacy: Your Amazon session cookies are stored only on this device and are used solely to fetch your active Echo timers directly from Amazon.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                        Text(
                            text = "Disclaimer: Amazon and Alexa are trademarks of Amazon.com, Inc. or its affiliates. This is an unofficial, independent open-source project not affiliated with Amazon.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        OutlinedButton(
                            onClick = {
                                if (!isCheckingUpdate) {
                                    isCheckingUpdate = true
                                    updateResult = null
                                    scope.launch {
                                        updateResult = GitHubUpdateChecker.checkForUpdate(appVersion)
                                        isCheckingUpdate = false
                                    }
                                }
                            },
                            enabled = !isCheckingUpdate,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isCheckingUpdate) "Checking GitHub..." else "Check for Updates")
                        }

                        when (val res = updateResult) {
                            is UpdateCheckResult.UpToDate -> {
                                Text(
                                    text = "You're up to date (v${res.currentVersion}).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF2DD4BF)
                                )
                            }
                            is UpdateCheckResult.UpdateAvailable -> {
                                Text(
                                    text = "New version available: ${res.latestVersion}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF38BDF8)
                                )
                                Button(
                                    onClick = {
                                        val targetUrl = res.apkDownloadUrl ?: res.releasePageUrl
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Download ${res.latestVersion} APK")
                                }
                            }
                            is UpdateCheckResult.Error -> {
                                Text(
                                    text = "Update check failed: ${res.message}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFF59E0B)
                                )
                            }
                            null -> Unit
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAbout = false }) {
                        Text("Close", color = Color(0xFF38BDF8))
                    }
                }
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(horizonBackground)
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Account & Connection Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xCC090D1C),
                    contentColor = Color(0xFFF8FAFC)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Amazon Alexa Account",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    val connectionLabel = when {
                        demoMode -> "Demo Mode active (showing sample timers)"
                        sessionExpired -> "Session expired — please sign in again"
                        isSignedIn -> "Connected to ${selectedRegion.alexaHost}"
                        else -> "Not signed in"
                    }
                    val connectionColor = when {
                        demoMode -> Color(0xFFF59E0B)
                        sessionExpired -> Color(0xFFEF4444)
                        isSignedIn -> Color(0xFF2DD4BF)
                        else -> Color(0xFF94A3B8)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(connectionColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = connectionLabel,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    // Region picker
                    var regionExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = regionExpanded,
                        onExpandedChange = { regionExpanded = !regionExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedRegion.displayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Amazon Region") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = regionExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = regionExpanded,
                            onDismissRequest = { regionExpanded = false }
                        ) {
                            AlexaRegion.entries.forEach { region ->
                                DropdownMenuItem(
                                    text = { Text(region.displayName) },
                                    onClick = {
                                        selectedRegion = region
                                        store.region = region
                                        regionExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val intent = Intent(context, AlexaLoginActivity::class.java).apply {
                                    putExtra(AlexaLoginActivity.EXTRA_REGION_CODE, selectedRegion.code)
                                }
                                loginLauncher.launch(intent)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isSignedIn) "Re-Sign In" else "Sign In to Amazon")
                        }

                        if (isSignedIn || sessionExpired) {
                            OutlinedButton(
                                onClick = {
                                    store.clearSession()
                                    CookieManager.getInstance().removeAllCookies(null)
                                    CookieManager.getInstance().flush()
                                    AlexaTimerWidgetProvider.updateAllWidgets(context)
                                    WatchSyncManager.pushStateToWatchAsync(context)
                                    reloadFromStore()
                                    statusText = "Signed out"
                                }
                            ) {
                                Text("Sign Out")
                            }
                        }
                    }
                }
            }

            // Active Timers Preview Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xCC090D1C),
                    contentColor = Color(0xFFF8FAFC)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Active Timers",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                            val syncLine = if (demoMode) {
                                "Sample countdowns"
                            } else if (lastSyncMillis > 0L) {
                                "Last synced ${timeFmt.format(Date(lastSyncMillis))}"
                            } else {
                                "Not synced yet"
                            }
                            Text(
                                text = syncLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        OutlinedButton(
                            onClick = { refreshNow() },
                            enabled = !isRefreshing && (isSignedIn || demoMode)
                        ) {
                            Text(if (isRefreshing) "Syncing..." else "Refresh")
                        }
                    }

                    if (statusText.isNotBlank()) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                    }

                    val liveTimers = timers.filterNot { it.isExpired(nowMillis) }
                    if (liveTimers.isEmpty()) {
                        Text(
                            text = "No running Alexa timers right now.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        liveTimers.forEach { timer ->
                            TimerPreviewRow(timer = timer, nowMillis = nowMillis)
                        }
                    }
                }
            }

            // Widget Settings & Actions Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xCC090D1C),
                    contentColor = Color(0xFFF8FAFC)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Widget Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Demo Mode", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Preview sample timers on your home screen widget without signing in",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Switch(
                            checked = demoMode,
                            onCheckedChange = { enabled ->
                                demoMode = enabled
                                store.demoModeEnabled = enabled
                                timers = store.getCachedTimers()
                                AlexaTimerWidgetProvider.updateAllWidgets(context)
                                WatchSyncManager.pushStateToWatchAsync(context)
                            }
                        )
                    }

                    Text(
                        text = "Background Sync Interval",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 5, 15).forEach { minutes ->
                            FilterChip(
                                selected = pollInterval == minutes,
                                onClick = {
                                    pollInterval = minutes
                                    store.pollIntervalMinutes = minutes
                                    TimerRefreshScheduler.schedule(context)
                                },
                                label = { Text("${minutes}m") }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val exactAlarmEnabled = remember(nowMillis) {
                        TimerRefreshScheduler.canScheduleExact(context)
                    }
                    if (!exactAlarmEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Enable Exact 00:00 Auto-Refresh")
                        }
                    } else {
                        Text(
                            text = "Auto-refresh at 00:00 enabled",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF2DD4BF)
                        )
                    }

                    Button(
                        onClick = {
                            val appWidgetManager = AppWidgetManager.getInstance(context)
                            val provider = ComponentName(context, AlexaTimerWidgetProvider::class.java)
                            if (appWidgetManager.isRequestPinAppWidgetSupported) {
                                appWidgetManager.requestPinAppWidget(provider, null, null)
                            } else {
                                Toast.makeText(
                                    context,
                                    "Long-press your home screen and add \"Horizon Timer Widget for Alexa\" from Widgets.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Add Widget to Home Screen")
                    }
                }
            }

            // Pixel Watch / Wear OS Companion Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xCC090D1C),
                    contentColor = Color(0xFFF8FAFC)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Pixel Watch / Wear OS",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    val watchConnected = connectedWatches.isNotEmpty()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (watchConnected) Color(0xFF2DD4BF) else Color(0xFF94A3B8))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (watchConnected) {
                                "Connected: ${connectedWatches.joinToString(", ")}"
                            } else {
                                "No Wear OS watch currently connected"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Text(
                        text = "Watch Tile Timer Limit",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3).forEach { count ->
                            FilterChip(
                                selected = watchMaxTileTimers == count,
                                onClick = {
                                    watchMaxTileTimers = count
                                    store.watchMaxTileTimers = count
                                    WatchSyncManager.pushStateToWatchAsync(context)
                                    watchSyncMessage = "Tile limit updated to $count"
                                },
                                label = { Text("$count ${if (count == 1) "timer" else "timers"}") }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show Echo Device Name", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Display speaker name (e.g. Kitchen) on the watch Tile and app",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Switch(
                            checked = watchShowDeviceName,
                            onCheckedChange = { enabled ->
                                watchShowDeviceName = enabled
                                store.watchShowDeviceName = enabled
                                WatchSyncManager.pushStateToWatchAsync(context)
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show Finish Time", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Show exact end clock time alongside each watch countdown",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Switch(
                            checked = watchShowFinishTime,
                            onCheckedChange = { enabled ->
                                watchShowFinishTime = enabled
                                store.watchShowFinishTime = enabled
                                WatchSyncManager.pushStateToWatchAsync(context)
                            }
                        )
                    }

                    if (watchSyncMessage.isNotBlank()) {
                        Text(
                            text = watchSyncMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF38BDF8)
                        )
                    }

                    Button(
                        onClick = {
                            if (!isSyncingWatch) {
                                isSyncingWatch = true
                                watchSyncMessage = "Syncing to watch..."
                                scope.launch {
                                    connectedWatches = WatchSyncManager.getConnectedWatchNames(context)
                                    val ok = WatchSyncManager.pushStateToWatch(context)
                                    watchSyncMessage = if (ok) {
                                        if (connectedWatches.isNotEmpty()) {
                                            "Synced settings & timers to ${connectedWatches.first()}"
                                        } else {
                                            "Queued sync — will deliver when watch reconnects"
                                        }
                                    } else {
                                        "Wear OS Data Layer unavailable on this device"
                                    }
                                    isSyncingWatch = false
                                }
                            }
                        },
                        enabled = !isSyncingWatch,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isSyncingWatch) "Syncing to Watch..." else "Sync to Watch Now")
                    }

                    Text(
                        text = "Tip: Add the Horizon Alexa Timers Tile in the Google Watch app (Tiles -> +) or swipe on your Pixel Watch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun TimerPreviewRow(timer: AlexaTimer, nowMillis: Long) {
    val context = LocalContext.current
    val remaining = timer.currentRemainingMillis(nowMillis)
    val isPaused = timer.status == TimerStatus.PAUSED
    val endTimeText = if (!isPaused && timer.endTimeMillis > 0L) {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timer.endTimeMillis))
    } else {
        null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF151E34))
            .border(1.dp, Color(0x2638BDF8), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isPaused) Color(0xFFF59E0B) else Color(0xFF2DD4BF))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = timer.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                if (timer.deviceName.isNotBlank()) {
                    Text(
                        text = timer.deviceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }
        val timeDisplay = when {
            isPaused -> "${AlexaTimer.formatDuration(remaining)} (Paused)"
            endTimeText != null -> "${AlexaTimer.formatDuration(remaining)} / $endTimeText"
            else -> AlexaTimer.formatDuration(remaining)
        }
        Text(
            text = timeDisplay,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = if (isPaused) Color(0xFFF59E0B) else Color(0xFF38BDF8)
        )
    }
}
