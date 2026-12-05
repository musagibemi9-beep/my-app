package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.config.ArstarcomDestination
import com.example.ui.components.ArstarcomBottomNavigationBar
import com.example.ui.components.ArstarcomCompactTopBar
import com.example.ui.components.ArstarcomNavigationRail
import com.example.ui.components.GoogleOAuthNoticeBanner
import com.example.ui.components.ModulesLauncherSheet
import com.example.ui.components.OfflineRecoveryOverlay
import com.example.ui.components.ProductionStatusSheet
import com.example.ui.web.ArstarcomWebView
import com.example.ui.web.openInCustomTab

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
            onGoogleOAuthOpened = viewModel::onGoogleOAuthRoutedExternally,
            modifier = mod
        )
    }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    BackHandler(
        enabled = state.showModulesSheet ||
            state.showStatusSheet ||
            state.canGoBack ||
            state.activeDestination != ArstarcomDestination.HOME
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
            topBar = {
                ArstarcomCompactTopBar(
                    pageTitle = state.pageTitle,
                    canGoBack = state.canGoBack,
                    isLoading = state.isLoading,
                    loadingProgress = state.loadingProgress,
                    backendSnapshot = state.backendSnapshot,
                    onBack = viewModel::requestWebBack,
                    onRefresh = viewModel::reloadPage,
                    onOpenStatus = { viewModel.setStatusSheetVisible(true) },
                    onOpenInBrowser = { openInCustomTab(context, state.currentUrl) }
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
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
                if (useNavigationRail) {
                    ArstarcomNavigationRail(
                        activeDestination = state.activeDestination,
                        onSelectDestination = viewModel::navigateTo,
                        onOpenModules = { viewModel.setModulesSheetVisible(true) }
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    if (state.googleOAuthNoticeVisible) {
                        GoogleOAuthNoticeBanner(
                            onDismiss = viewModel::dismissGoogleOAuthNotice
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        webContent(state, Modifier.fillMaxSize())

                        val error = state.webErrorMessage
                        if (error != null) {
                            OfflineRecoveryOverlay(
                                errorMessage = error,
                                currentUrl = state.currentUrl,
                                onRetry = viewModel::reloadPage,
                                onOpenInBrowser = { openInCustomTab(context, state.currentUrl) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showModulesSheet) {
        ModulesLauncherSheet(
            activeDestination = state.activeDestination,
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
