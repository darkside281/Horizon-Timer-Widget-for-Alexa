package com.alexatimer.widget.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.alexatimer.widget.data.AlexaApiClient
import com.alexatimer.widget.data.AlexaFetchResult
import com.alexatimer.widget.data.AlexaRegion
import com.alexatimer.widget.data.SessionStore
import com.alexatimer.widget.widget.AlexaTimerWidgetProvider
import com.alexatimer.widget.widget.TimerRefreshScheduler
import kotlinx.coroutines.launch

class AlexaLoginActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val store = SessionStore(this)
        val regionCode = intent.getStringExtra(EXTRA_REGION_CODE)
        val region = if (regionCode != null) AlexaRegion.fromCode(regionCode) else store.region

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                AlexaLoginScreen(
                    region = region,
                    onCancel = { finish() },
                    onSessionVerified = { cookies, csrf, timers, debugInfo ->
                        store.saveSession(region, cookies, csrf)
                        store.demoModeEnabled = false
                        store.lastDebugInfo = debugInfo
                        store.saveCachedTimers(timers)
                        TimerRefreshScheduler.schedule(this)
                        AlexaTimerWidgetProvider.updateAllWidgets(this)
                        setResult(RESULT_OK)
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_REGION_CODE = "region_code"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AlexaLoginScreen(
    region: AlexaRegion,
    onCancel: () -> Unit,
    onSessionVerified: (cookies: String, csrf: String?, timers: List<com.alexatimer.widget.data.AlexaTimer>, debugInfo: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var loadProgress by remember { mutableIntStateOf(0) }
    var statusMessage by remember {
        mutableStateOf("Sign in to Amazon (${region.amazonDomain}), then tap Verify & Save.")
    }
    var isVerifying by remember { mutableStateOf(false) }

    fun collectAndVerify(autoTriggered: Boolean) {
        if (isVerifying) return
        val cm = CookieManager.getInstance()
        cm.flush()
        val mergedCookies = AlexaApiClient.mergeCookies(
            cm.getCookie("https://www.${region.amazonDomain}"),
            cm.getCookie("https://${region.amazonDomain}"),
            cm.getCookie(region.alexaWebUrl),
            cm.getCookie("https://${region.alexaHost}")
        )
        if (mergedCookies.isBlank()) {
            if (!autoTriggered) {
                statusMessage = "No Amazon cookies found yet. Finish signing in first."
            }
            return
        }

        val csrf = AlexaApiClient.extractCookieValue(mergedCookies, "csrf")
        isVerifying = true
        statusMessage = "Verifying Alexa timer access..."

        scope.launch {
            when (val result = AlexaApiClient.fetchTimers(region, mergedCookies, csrf)) {
                is AlexaFetchResult.Success -> {
                    onSessionVerified(mergedCookies, csrf, result.timers, result.debugInfo)
                }
                is AlexaFetchResult.AuthExpired -> {
                    isVerifying = false
                    statusMessage = if (autoTriggered) {
                        "Continue signing in to Amazon, then tap Verify & Save."
                    } else {
                        "Not authenticated yet (${result.reason}). Complete sign-in and try again."
                    }
                }
                is AlexaFetchResult.Error -> {
                    isVerifying = false
                    statusMessage = "Verification failed: ${result.message}"
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Amazon Sign-In (${region.code})") },
                navigationIcon = {
                    TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                },
                actions = {
                    Button(
                        onClick = { collectAndVerify(autoTriggered = false) },
                        enabled = !isVerifying,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(if (isVerifying) "Checking..." else "Verify & Save")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (loadProgress in 1..99 || isVerifying) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Surface(
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)

                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = AlexaApiClient.USER_AGENT

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = false

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                val currentUrl = url.orEmpty()
                                val onAlexaHost = currentUrl.contains(region.alexaHost, ignoreCase = true) ||
                                    currentUrl.contains("alexa.${region.amazonDomain}", ignoreCase = true)
                                val isSignInPage = currentUrl.contains("/ap/signin", ignoreCase = true) ||
                                    currentUrl.contains("/ap/mfa", ignoreCase = true) ||
                                    currentUrl.contains("/ap/cvf", ignoreCase = true)
                                if (onAlexaHost && !isSignInPage) {
                                    collectAndVerify(autoTriggered = true)
                                }
                            }
                        }

                        loadUrl(region.alexaWebUrl)
                    }
                }
            )
        }
    }
}
