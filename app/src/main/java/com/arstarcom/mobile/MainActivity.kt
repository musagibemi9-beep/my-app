package com.arstarcom.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arstarcom.mobile.auth.OAuthRedirect
import com.arstarcom.mobile.ui.ArstarcomNativeApp
import com.arstarcom.mobile.ui.ArstarcomNativeViewModel
import com.example.config.ArstarcomConfig
import com.example.ui.ArstarcomShellViewModel
import com.example.ui.components.ArstarcomCompactTopBar
import com.example.ui.components.ProductionStatusSheet
import com.example.ui.theme.ArstarcomTheme
import com.example.ui.web.ArstarcomWebView
import com.example.ui.web.openInCustomTab

/**
 * ARSTARCOM Android entry point.
 *
 * Two surfaces share one production backend and one Supabase identity:
 *  - the native experience (OAuth 2.1/PKCE bearer tokens) is the default;
 *  - the full web console is available for platform-only modules (Design Studio,
 *    Brand Brain, CRM inbox, Admin) and shares the WebView cookie session.
 *
 * Incoming deep links (`arstarcom://oauth/callback`) complete the native
 * authorization; `ACTION_SEND` text shares land in the authenticated Create Studio.
 */
class MainActivity : ComponentActivity() {

    private val graph: ArstarcomGraph by lazy { ArstarcomGraph.create(applicationContext) }
    private val oauthBrowser: CustomTabsOAuthBrowser by lazy { CustomTabsOAuthBrowser(this) }

    private val nativeViewModel: ArstarcomNativeViewModel by viewModels {
        ArstarcomNativeViewModel.factory(
            oauth = graph.oauth,
            sessionManager = graph.sessionManager,
            store = graph.store,
            repository = graph.repository,
            baseUrl = graph.baseUrl
        )
    }

    private val shellViewModel: ArstarcomShellViewModel by viewModels {
        ArstarcomShellViewModel.factory(baseUrl = ArstarcomConfig.baseUrl)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        consumeIntent(intent)

        setContent {
            ArstarcomTheme {
                var showWebConsole by remember { mutableStateOf(false) }

                if (showWebConsole) {
                    WebConsoleSurface(
                        viewModel = shellViewModel,
                        onBackToNative = {
                            showWebConsole = false
                            nativeViewModel.refreshAll()
                        }
                    )
                } else {
                    ArstarcomNativeApp(
                        viewModel = nativeViewModel,
                        onOpenWebConsole = { showWebConsole = true },
                        onLaunchSignIn = { url -> oauthBrowser.launchAuthorization(url) }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        intent.dataString?.takeIf(OAuthRedirect::isConsentRedirect)?.let { redirect ->
            nativeViewModel.onAuthorizationRedirect(redirect)
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let(::launchCreateStudio)
        }
    }

    /** Share-sheet text opens the authenticated Create Studio on production. */
    private fun launchCreateStudio(sharedText: String) {
        if (sharedText.isBlank()) return
        val encoded = java.net.URLEncoder.encode(sharedText.trim().take(2000), Charsets.UTF_8.name())
        openInCustomTab(this, "${ArstarcomConfig.baseUrl.trimEnd('/')}/dashboard/create?shared=$encoded")
    }

    override fun onDestroy() {
        super.onDestroy()
        android.webkit.CookieManager.getInstance().flush()
    }
}

@Composable
private fun WebConsoleSurface(
    viewModel: ArstarcomShellViewModel,
    onBackToNative: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showStatus by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (showStatus) showStatus = false else onBackToNative()
    }

    Scaffold(
        topBar = {
            Column {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBackToNative) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to native app")
                        }
                        Text("ARSTARCOM Console", style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = onBackToNative) { Text("Exit") }
                    }
                }
                ArstarcomCompactTopBar(
                    pageTitle = state.pageTitle,
                    canGoBack = false,
                    isLoading = state.isLoading,
                    loadingProgress = state.loadingProgress,
                    backendSnapshot = state.backendSnapshot,
                    onBack = {},
                    onRefresh = viewModel::reloadPage,
                    onOpenStatus = { showStatus = true },
                    onOpenInBrowser = {}
                )
                HorizontalDivider()
            }
        }
    ) { padding ->
        ArstarcomWebView(
            initialUrl = state.currentUrl,
            baseUrl = state.baseUrl,
            pendingCommand = state.pendingCommand,
            onCommandConsumed = viewModel::markCommandConsumed,
            onUrlChanged = viewModel::onWebUrlChanged,
            onTitleChanged = viewModel::onWebTitleChanged,
            onProgressChanged = viewModel::onWebProgressChanged,
            onPageFinished = viewModel::onWebPageFinished,
            onWebError = viewModel::onWebError,
            onGoogleOAuthOpened = viewModel::onGoogleOAuthRoutedExternally,
            modifier = Modifier.fillMaxSize().padding(padding)
        )
    }

    if (showStatus) {
        ProductionStatusSheet(
            state = state.backendSnapshot,
            onRefresh = viewModel::refreshBackendStatus,
            onDismiss = { showStatus = false }
        )
    }
}
