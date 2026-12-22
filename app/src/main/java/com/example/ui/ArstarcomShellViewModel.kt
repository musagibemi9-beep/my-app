package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.config.ArstarcomConfig
import com.example.config.ArstarcomDestination
import com.example.config.ShellChromeMode
import com.example.network.ArstarcomBackendClient
import com.example.network.BackendSnapshotState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface WebViewCommand {
    val id: Long

    data class LoadUrl(override val id: Long, val url: String) : WebViewCommand
    data class Reload(override val id: Long) : WebViewCommand
    data class GoBack(override val id: Long) : WebViewCommand
}

data class ArstarcomShellUiState(
    val baseUrl: String = ArstarcomConfig.baseUrl,
    val currentUrl: String = ArstarcomDestination.HOME.fullUrl(),
    val activeDestination: ArstarcomDestination = ArstarcomDestination.HOME,
    val chromeMode: ShellChromeMode = ShellChromeMode.WORKSPACE,
    val pageTitle: String = ArstarcomDestination.HOME.label,
    val moduleSearchQuery: String = "",
    val isLoading: Boolean = true,
    val loadingProgress: Int = 0,
    val isPullRefreshing: Boolean = false,
    val webScrolledToTop: Boolean = true,
    val canGoBack: Boolean = false,
    val webErrorMessage: String? = null,
    val systemBrowserAuthProvider: String? = null,
    val stagedSharedMediaUris: List<Uri> = emptyList(),
    val sharedMediaConsentGranted: Boolean = false,
    val snackbarMessage: String? = null,
    val showModulesSheet: Boolean = false,
    val showStatusSheet: Boolean = false,
    val backendSnapshot: BackendSnapshotState = BackendSnapshotState.Idle,
    val pendingCommand: WebViewCommand? = null
)

class ArstarcomShellViewModel(
    private val backendClient: ArstarcomBackendClient = ArstarcomBackendClient(),
    private val baseUrl: String = ArstarcomConfig.baseUrl,
    autoRefreshHealth: Boolean = true
) : ViewModel() {

    private var nextCommandId = 1L

    private val _uiState = MutableStateFlow(
        ArstarcomShellUiState(
            baseUrl = baseUrl,
            currentUrl = ArstarcomDestination.HOME.fullUrl(baseUrl),
            activeDestination = ArstarcomDestination.HOME,
            chromeMode = ShellChromeMode.WORKSPACE,
            pageTitle = ArstarcomDestination.HOME.label
        )
    )
    val uiState: StateFlow<ArstarcomShellUiState> = _uiState.asStateFlow()

    init {
        if (autoRefreshHealth) {
            refreshBackendStatus()
        }
    }

    fun navigateTo(destination: ArstarcomDestination) {
        val targetUrl = destination.fullUrl(baseUrl)
        val mode = ArstarcomConfig.chromeModeForPath(destination.path.substringBefore('?'))
        _uiState.update { state ->
            state.copy(
                currentUrl = targetUrl,
                activeDestination = destination,
                chromeMode = mode,
                pageTitle = destination.label,
                moduleSearchQuery = "",
                webErrorMessage = null,
                showModulesSheet = false,
                pendingCommand = WebViewCommand.LoadUrl(nextId(), targetUrl)
            )
        }
    }

    /**
     * Validates and loads an incoming verified Android App Link (ACTION_VIEW).
     * Rejects any URL that does not match the exact trusted ARSTARCOM HTTPS origin.
     */
    fun openVerifiedAppLink(rawUrl: String): Boolean {
        if (!ArstarcomConfig.isAllowedAppLink(rawUrl, baseUrl)) {
            postSnackbar("Blocked untrusted deep link origin.")
            return false
        }
        val resolved = ArstarcomConfig.resolveUrlContext(rawUrl)
        _uiState.update { state ->
            state.copy(
                currentUrl = rawUrl,
                activeDestination = resolved?.destination ?: state.activeDestination,
                chromeMode = resolved?.chromeMode ?: state.chromeMode,
                pageTitle = resolved?.title ?: state.pageTitle,
                moduleSearchQuery = "",
                webErrorMessage = null,
                showModulesSheet = false,
                pendingCommand = WebViewCommand.LoadUrl(nextId(), rawUrl)
            )
        }
        return true
    }

    fun onModuleSearchQueryChanged(query: String) {
        _uiState.update { it.copy(moduleSearchQuery = query) }
    }

    fun loadExternalSharedText(sharedText: String) {
        val clean = sharedText.trim()
        if (clean.isEmpty()) return
        val targetUrl = ArstarcomConfig.buildSharedCreateUrl(clean, baseUrl)
        _uiState.update { state ->
            state.copy(
                currentUrl = targetUrl,
                activeDestination = ArstarcomDestination.CREATE,
                chromeMode = ShellChromeMode.WORKSPACE,
                pageTitle = ArstarcomDestination.CREATE.label,
                moduleSearchQuery = "",
                webErrorMessage = null,
                showModulesSheet = false,
                pendingCommand = WebViewCommand.LoadUrl(nextId(), targetUrl)
            )
        }
    }

    /**
     * Stages shared photos/videos from Android Share Sheet without auto-uploading or auto-attaching.
     * Explicit user consent via approveSharedMediaForNextUpload() is required before file chooser use.
     */
    fun stageSharedMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val createUrl = ArstarcomDestination.CREATE.fullUrl(baseUrl)
        _uiState.update { state ->
            state.copy(
                currentUrl = createUrl,
                activeDestination = ArstarcomDestination.CREATE,
                chromeMode = ShellChromeMode.WORKSPACE,
                pageTitle = ArstarcomDestination.CREATE.label,
                stagedSharedMediaUris = uris.take(10),
                sharedMediaConsentGranted = false,
                webErrorMessage = null,
                showModulesSheet = false,
                pendingCommand = WebViewCommand.LoadUrl(nextId(), createUrl)
            )
        }
    }

    fun approveSharedMediaForNextUpload() {
        _uiState.update { state ->
            if (state.stagedSharedMediaUris.isEmpty()) state
            else state.copy(sharedMediaConsentGranted = true)
        }
    }

    /**
     * Returns staged URIs ONLY when the user has explicitly granted upload consent, then clears staging.
     */
    fun consumeApprovedSharedMedia(): List<Uri>? {
        val current = _uiState.value
        if (!current.sharedMediaConsentGranted || current.stagedSharedMediaUris.isEmpty()) {
            return null
        }
        val approved = current.stagedSharedMediaUris
        _uiState.update {
            it.copy(
                stagedSharedMediaUris = emptyList(),
                sharedMediaConsentGranted = false
            )
        }
        return approved
    }

    fun discardSharedMedia() {
        _uiState.update {
            it.copy(
                stagedSharedMediaUris = emptyList(),
                sharedMediaConsentGranted = false
            )
        }
    }

    fun reloadPage() {
        _uiState.update { state ->
            state.copy(
                webErrorMessage = null,
                isLoading = true,
                pendingCommand = WebViewCommand.Reload(nextId())
            )
        }
    }

    fun triggerPullToRefresh() {
        _uiState.update { state ->
            state.copy(
                webErrorMessage = null,
                isPullRefreshing = true,
                isLoading = true,
                pendingCommand = WebViewCommand.Reload(nextId())
            )
        }
    }

    fun onWebScrollTopChanged(atTop: Boolean) {
        if (_uiState.value.webScrolledToTop != atTop) {
            _uiState.update { it.copy(webScrolledToTop = atTop) }
        }
    }

    fun requestWebBack() {
        _uiState.update { state ->
            state.copy(pendingCommand = WebViewCommand.GoBack(nextId()))
        }
    }

    fun markCommandConsumed(commandId: Long) {
        _uiState.update { state ->
            if (state.pendingCommand?.id == commandId) {
                state.copy(pendingCommand = null)
            } else {
                state
            }
        }
    }

    fun onWebUrlChanged(url: String, canGoBack: Boolean) {
        val resolved = ArstarcomConfig.resolveUrlContext(url)
        _uiState.update { state ->
            state.copy(
                currentUrl = url,
                activeDestination = resolved?.destination ?: state.activeDestination,
                chromeMode = resolved?.chromeMode ?: state.chromeMode,
                pageTitle = resolved?.title ?: state.pageTitle,
                canGoBack = canGoBack
            )
        }
    }

    fun onWebTitleChanged(title: String?) {
        val clean = title?.trim().orEmpty()
        if (clean.isNotEmpty() && !clean.startsWith("http")) {
            _uiState.update { it.copy(pageTitle = clean) }
        }
    }

    fun onWebProgressChanged(progress: Int) {
        _uiState.update { state ->
            state.copy(
                loadingProgress = progress.coerceIn(0, 100),
                isLoading = progress < 100,
                isPullRefreshing = if (progress >= 100) false else state.isPullRefreshing
            )
        }
    }

    fun onWebPageFinished(url: String, canGoBack: Boolean) {
        val resolved = ArstarcomConfig.resolveUrlContext(url)
        _uiState.update { state ->
            state.copy(
                currentUrl = url,
                activeDestination = resolved?.destination ?: state.activeDestination,
                chromeMode = resolved?.chromeMode ?: state.chromeMode,
                pageTitle = resolved?.title ?: state.pageTitle,
                isLoading = false,
                isPullRefreshing = false,
                loadingProgress = 100,
                canGoBack = canGoBack
            )
        }
    }

    fun onWebError(description: String) {
        _uiState.update { state ->
            state.copy(
                isLoading = false,
                isPullRefreshing = false,
                webErrorMessage = description.ifBlank { "Unable to connect to ARSTARCOM." }
            )
        }
    }

    fun onSystemBrowserAuthOpened(providerLabel: String) {
        _uiState.update { it.copy(systemBrowserAuthProvider = providerLabel) }
    }

    fun dismissSystemBrowserAuthNotice() {
        _uiState.update { it.copy(systemBrowserAuthProvider = null) }
    }

    fun postSnackbar(message: String) {
        if (message.isNotBlank()) {
            _uiState.update { it.copy(snackbarMessage = message) }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun setModulesSheetVisible(visible: Boolean) {
        _uiState.update { state ->
            state.copy(
                showModulesSheet = visible,
                moduleSearchQuery = if (visible) state.moduleSearchQuery else ""
            )
        }
    }

    fun setStatusSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showStatusSheet = visible) }
        if (visible && _uiState.value.backendSnapshot !is BackendSnapshotState.Ready) {
            refreshBackendStatus()
        }
    }

    fun refreshBackendStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(backendSnapshot = BackendSnapshotState.Loading) }
            val result = backendClient.fetchLiveSnapshot()
            _uiState.update { state ->
                result.fold(
                    onSuccess = { snapshot ->
                        state.copy(backendSnapshot = BackendSnapshotState.Ready(snapshot))
                    },
                    onFailure = { error ->
                        state.copy(
                            backendSnapshot = BackendSnapshotState.Error(
                                error.message ?: "Failed to query production status"
                            )
                        )
                    }
                )
            }
        }
    }

    private fun nextId(): Long = nextCommandId++

    companion object {
        fun factory(
            backendClient: ArstarcomBackendClient = ArstarcomBackendClient(),
            baseUrl: String = ArstarcomConfig.baseUrl
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ArstarcomShellViewModel(
                    backendClient = backendClient,
                    baseUrl = baseUrl
                ) as T
            }
        }
    }
}
