package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.config.ArstarcomDestination
import com.example.config.ShellChromeMode
import com.example.ui.components.ArstarcomBottomNavigationBar
import com.example.ui.components.ArstarcomCompactTopBar
import com.example.ui.components.ArstarcomNavigationRail
import com.example.ui.components.ModulesLauncherSheet
import com.example.ui.components.OfflineRecoveryOverlay
import com.example.ui.components.ProductionStatusSheet
import com.example.ui.components.SharedMediaConsentBanner
import com.example.ui.components.SystemBrowserAuthBanner
import com.example.ui.web.ArstarcomWebView
import com.example.ui.web.openInCustomTab

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArstarcomShellApp(
    viewModel: ArstarcomShellViewModel,
    webContent: @Composable (ArstarcomShellUiState, Modifier) -> Unit = { state, mod ->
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
            onSystemBrowserAuthOpened = viewModel::onSystemBrowserAuthOpened,
            onConsumeApprovedSharedMedia = viewModel::consumeApprovedSharedMedia,
            onScrollTopChanged = viewModel::onWebScrollTopChanged,
            onSnackbarMessage = viewModel::postSnackbar,
            modifier = mod
        )
    }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val pullToRefreshState = rememberPullToRefreshState()

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearSnackbar()
    }

    val showWorkspaceNavigation = state.chromeMode == ShellChromeMode.WORKSPACE
    val showImmersiveDirectoryShortcut = state.chromeMode == ShellChromeMode.IMMERSIVE_STUDIO

    BackHandler(
        enabled = state.showModulesSheet ||
            state.showStatusSheet ||
            state.canGoBack ||
            (state.chromeMode == ShellChromeMode.WORKSPACE && state.activeDestination != ArstarcomDestination.HOME)
    ) {
        when {
            state.showModulesSheet -> viewModel.setModulesSheetVisible(false)
            state.showStatusSheet -> viewModel.setStatusSheetVisible(false)
            state.canGoBack -> viewModel.requestWebBack()
            else -> viewModel.navigateTo(ArstarcomDestination.HOME)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                ArstarcomCompactTopBar(
                    pageTitle = state.pageTitle,
                    canGoBack = state.canGoBack,
                    showDirectoryShortcut = showImmersiveDirectoryShortcut,
                    isLoading = state.isLoading,
                    loadingProgress = state.loadingProgress,
                    backendSnapshot = state.backendSnapshot,
                    onBack = viewModel::requestWebBack,
                    onOpenDirectory = { viewModel.setModulesSheetVisible(true) },
                    onRefresh = viewModel::reloadPage,
                    onOpenStatus = { viewModel.setStatusSheetVisible(true) },
                    onOpenInBrowser = { openInCustomTab(context, state.currentUrl) }
                )
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = !useNavigationRail && showWorkspaceNavigation,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    ArstarcomBottomNavigationBar(
                        activeDestination = state.activeDestination,
                        onSelectDestination = viewModel::navigateTo,
                        onOpenModules = { viewModel.setModulesSheetVisible(true) }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                AnimatedVisibility(
                    visible = useNavigationRail && showWorkspaceNavigation,
                    enter = expandHorizontally() + fadeIn(),
                    exit = shrinkHorizontally() + fadeOut()
                ) {
                    ArstarcomNavigationRail(
                        activeDestination = state.activeDestination,
                        onSelectDestination = viewModel::navigateTo,
                        onOpenModules = { viewModel.setModulesSheetVisible(true) }
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    state.systemBrowserAuthProvider?.let { provider ->
                        SystemBrowserAuthBanner(
                            providerLabel = provider,
                            onDismiss = viewModel::dismissSystemBrowserAuthNotice
                        )
                    }

                    if (state.stagedSharedMediaUris.isNotEmpty()) {
                        SharedMediaConsentBanner(
                            count = state.stagedSharedMediaUris.size,
                            consentGranted = state.sharedMediaConsentGranted,
                            onApprove = viewModel::approveSharedMediaForNextUpload,
                            onDiscard = viewModel::discardSharedMedia
                        )
                    }

                    val allowPullToRefresh = state.webScrolledToTop &&
                        state.chromeMode != ShellChromeMode.IMMERSIVE_STUDIO

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .pullToRefresh(
                                isRefreshing = state.isPullRefreshing,
                                state = pullToRefreshState,
                                enabled = allowPullToRefresh,
                                onRefresh = viewModel::triggerPullToRefresh
                            )
                    ) {
                        WebViewportWithErrorOverlay(
                            state = state,
                            webContent = webContent,
                            onRetry = viewModel::reloadPage,
                            onOpenInBrowser = { openInCustomTab(context, state.currentUrl) }
                        )
                        PullToRefreshDefaults.Indicator(
                            state = pullToRefreshState,
                            isRefreshing = state.isPullRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                }
            }
        }
    }

    if (state.showModulesSheet) {
        ModulesLauncherSheet(
            activeDestination = state.activeDestination,
            searchQuery = state.moduleSearchQuery,
            onSearchQueryChanged = viewModel::onModuleSearchQueryChanged,
            onSelectDestination = viewModel::navigateTo,
            onOpenStatus = { viewModel.setStatusSheetVisible(true) },
            onDismiss = { viewModel.setModulesSheetVisible(false) }
        )
    }

    if (state.showStatusSheet) {
        ProductionStatusSheet(
            state = state.backendSnapshot,
            onRefresh = viewModel::refreshBackendStatus,
            onDismiss = { viewModel.setStatusSheetVisible(false) }
        )
    }
}

@Composable
private fun WebViewportWithErrorOverlay(
    state: ArstarcomShellUiState,
    webContent: @Composable (ArstarcomShellUiState, Modifier) -> Unit,
    onRetry: () -> Unit,
    onOpenInBrowser: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        webContent(state, Modifier.fillMaxSize())

        val error = state.webErrorMessage
        if (error != null) {
            OfflineRecoveryOverlay(
                errorMessage = error,
                currentUrl = state.currentUrl,
                onRetry = onRetry,
                onOpenInBrowser = onOpenInBrowser,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
