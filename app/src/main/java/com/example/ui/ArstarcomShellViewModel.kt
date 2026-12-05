package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.config.ArstarcomConfig
import com.example.config.ArstarcomDestination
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
    val pageTitle: String = ArstarcomDestination.HOME.label,
    val isLoading: Boolean = true,
    val loadingProgress: Int = 0,
    val canGoBack: Boolean = false,
    val webErrorMessage: String? = null,
    val googleOAuthNoticeVisible: Boolean = false,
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
        _uiState.update { state ->
            state.copy(
                currentUrl = targetUrl,
                activeDestination = destination,
                pageTitle = destination.label,
                webErrorMessage = null,
                showModulesSheet = false,
                pendingCommand = WebViewCommand.LoadUrl(nextId(), targetUrl)
            )
        }
    }

    fun loadExternalSharedText(sharedText: String) {
        val clean = sharedText.trim()
        if (clean.isEmpty()) return
        val targetUrl = ArstarcomConfig.buildSharedCreateUrl(clean, baseUrl)
        _uiState.update { state ->
            state.copy(
                currentUrl = targetUrl,
                activeDestination = ArstarcomDestination.CREATE,
                pageTitle = ArstarcomDestination.CREATE.label,
                webErrorMessage = null,
                showModulesSheet = false,
                pendingCommand = WebViewCommand.LoadUrl(nextId(), targetUrl)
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
        val matched = ArstarcomConfig.matchDestination(url)
        _uiState.update { state ->
            state.copy(
                currentUrl = url,
                activeDestination = matched ?: state.activeDestination,
                pageTitle = matched?.label ?: state.pageTitle,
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
                isLoading = progress < 100
            )
        }
    }

    fun onWebPageFinished(url: String, canGoBack: Boolean) {
        val matched = ArstarcomConfig.matchDestination(url)
        _uiState.update { state ->
            state.copy(
                currentUrl = url,
                activeDestination = matched ?: state.activeDestination,
                isLoading = false,
                loadingProgress = 100,
                canGoBack = canGoBack
            )
        }
    }

    fun onWebError(description: String) {
        _uiState.update { state ->
            state.copy(
                isLoading = false,
                webErrorMessage = description.ifBlank { "Unable to connect to ARSTARCOM." }
            )
        }
    }

    fun onGoogleOAuthRoutedExternally() {
        _uiState.update { it.copy(googleOAuthNoticeVisible = true) }
    }

    fun dismissGoogleOAuthNotice() {
        _uiState.update { it.copy(googleOAuthNoticeVisible = false) }
    }

    fun setModulesSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showModulesSheet = visible) }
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
