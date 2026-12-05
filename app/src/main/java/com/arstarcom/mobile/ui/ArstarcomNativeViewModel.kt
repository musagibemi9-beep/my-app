package com.arstarcom.mobile.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.arstarcom.mobile.auth.ArstarcomOAuthClient
import com.arstarcom.mobile.auth.AuthorizationRequest
import com.arstarcom.mobile.auth.OAuth2PkceFlow
import com.arstarcom.mobile.auth.OAuthCallbackResult
import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.auth.RegisteredClient
import com.arstarcom.mobile.auth.TokenResponse
import com.arstarcom.mobile.data.ArstarcomRepository
import com.arstarcom.mobile.data.ContentItem
import com.arstarcom.mobile.data.PublishOutcome
import com.arstarcom.mobile.data.QueueSettings
import com.arstarcom.mobile.data.SessionManager
import com.arstarcom.mobile.data.SessionStore
import com.arstarcom.mobile.data.WorkspaceProfile
import com.arstarcom.mobile.data.WorkspaceSnapshot
import com.arstarcom.mobile.data.Brand
import com.example.BuildConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class NativeTab { DASHBOARD, LIBRARY, PUBLISH, QUEUE, ACCOUNT }

data class Notice(
    val message: String,
    val isError: Boolean = false,
    val actions: List<NoticeAction> = emptyList(),
    val id: Long = System.nanoTime()
)

data class NoticeAction(val label: String, val kind: NoticeActionKind)

enum class NoticeActionKind { REAUTHORIZE, RETRY, DISMISS, SIGN_IN }

data class LibraryFilter(val label: String, val status: String?)

data class NativeUiState(
    val baseUrl: String = BuildConfig.ARSTARCOM_BASE_URL,
    val tab: NativeTab = NativeTab.DASHBOARD,
    val isSignedIn: Boolean = false,
    val isAuthorizing: Boolean = false,
    val isRefreshing: Boolean = false,
    val profile: WorkspaceProfile? = null,
    val brands: List<Brand> = emptyList(),
    val selectedBrandId: String? = null,
    val snapshot: WorkspaceSnapshot? = null,
    val content: List<ContentItem> = emptyList(),
    val contentFilter: String? = null,
    val queueSettings: QueueSettings? = null,
    val grantedScopes: List<String> = emptyList(),
    val canPublish: Boolean = false,
    val pendingPublishId: String? = null,
    val lastPublish: PublishOutcome? = null,
    val notices: List<Notice> = emptyList(),
    val draftTitle: String = "",
    val draftCaption: String = "",
    val isSavingDraft: Boolean = false,
    val sessionExpiresAtEpochMs: Long? = null
) {
    val selectedBrand: Brand? get() = brands.firstOrNull { it.id == selectedBrandId } ?: brands.firstOrNull()
    val isEmptyWorkspace: Boolean
        get() = isSignedIn && !isRefreshing && snapshot == null && profile != null && content.isEmpty()

    val canWriteDrafts: Boolean get() = grantedScopes.isEmpty() || grantedScopes.any { it == "brandmind:drafts" || it == "brandmind:write" }
}

class ArstarcomNativeViewModel(
    private val oauth: ArstarcomOAuthClient,
    private val sessionManager: SessionManager,
    private val store: SessionStore,
    private val repository: ArstarcomRepository,
    private val baseUrl: String = BuildConfig.ARSTARCOM_BASE_URL
) : ViewModel() {

    private val _state = MutableStateFlow(NativeUiState(baseUrl = baseUrl))
    val state: StateFlow<NativeUiState> = _state.asStateFlow()

    private var pendingAuth: AuthorizationRequest? = null
    private var pendingEndpoints: OAuthEndpoints? = null
    private var pendingClientId: String? = null
    private var pendingRedirectUri: String? = null
    private var loopbackServer: com.arstarcom.mobile.auth.LoopbackRedirectServer? = null
    private var refreshJob: Job? = null

    init {
        restoreSession()
    }

    // ------------------------------------------------------------------ auth

    private fun restoreSession() {
        val session = store.session()
        if (session == null) return
        _state.update {
            it.copy(
                isSignedIn = true,
                grantedScopes = session.scopes,
                canPublish = session.publishUnlocked,
                sessionExpiresAtEpochMs = session.accessTokenExpiresAtEpochMs
            )
        }
        refreshAll()
    }

    /**
     * Starts the real OAuth 2.1 + PKCE authorization: discovers production
     * endpoints, ensures a dynamically-registered public client exists for this
     * install, then returns the URL the platform browser must open.
     */
    /**
     * Starts the real OAuth 2.1 + PKCE authorization: discovers production
     * endpoints, ensures a dynamically-registered public client exists for this
     * install, then hands the consent URL to [onAuthorizationUrl].
     */
    fun beginSignIn(onAuthorizationUrl: (String) -> Unit) {
        if (_state.value.isAuthorizing) return
        _state.update { it.copy(isAuthorizing = true) }
        viewModelScope.launch {
            val endpoints = oauth.discover(BuildConfig.ARSTARCOM_BASE_URL).getOrElse {
                showNotice("Cannot reach ARSTARCOM sign-in: ${it.message}", isError = true, retry = true)
                _state.update { s -> s.copy(isAuthorizing = false) }
                return@launch
            }
            store.saveEndpoints(endpoints)
            pendingEndpoints = endpoints

            // RFC 8252 §7.3: production accepts only https/localhost redirect URIs,
            // so the app listens on a loopback port and registers that exact URI.
            val server = loopbackServer ?: com.arstarcom.mobile.auth.LoopbackRedirectServer().also {
                loopbackServer = it
                runCatching { it.start() }.onFailure { error ->
                    showNotice("Cannot open the secure sign-in listener: ${error.message}", isError = true, retry = true)
                    _state.update { s -> s.copy(isAuthorizing = false) }
                    return@launch
                }
            }
            val redirectUri = com.arstarcom.mobile.auth.OAuth2PkceFlow.loopbackRedirectUri(server.port)
            pendingRedirectUri = redirectUri

            val client: RegisteredClient = store.registeredClient()
                ?.takeIf { it.redirectUris.contains(redirectUri) }
                ?: oauth.registerClient(endpoints, redirectUri).getOrElse {
                    showNotice("App authorization could not be registered: ${it.message}", isError = true, retry = true)
                    _state.update { s -> s.copy(isAuthorizing = false) }
                    return@launch
                }.also(store::saveRegisteredClient)

            pendingClientId = client.clientId
            val request = OAuth2PkceFlow.buildAuthorizationRequest(
                authorizationEndpoint = endpoints.authorizationEndpoint,
                clientId = client.clientId,
                scopes = REQUESTED_SCOPES,
                redirectUri = redirectUri
            )
            pendingAuth = request
            _state.update { it.copy(isAuthorizing = false) }

            server.awaitCallback { captured -> onLoopbackCallback(captured) }
            onAuthorizationUrl(request.authorizationUrl)
        }
    }

    private fun onLoopbackCallback(captured: com.arstarcom.mobile.auth.LoopbackRedirectServer.Captured?) {
        if (captured == null) {
            showNotice("Sign-in was cancelled or timed out", isError = true, signIn = true)
            return
        }
        onAuthorizationRedirect(captured.rawCallbackUrl)
    }

    /** Called from the Activity when Chrome Custom Tabs returns the deep link. */
    fun onAuthorizationRedirect(redirectUri: String) {
        val request = pendingAuth
        val endpoints = pendingEndpoints
        val clientId = pendingClientId
        val redirectTarget = pendingRedirectUri
        if (request == null || endpoints == null || clientId == null) {
            showNotice("Authorization response received without a pending request", isError = true)
            return
        }
        when (val parsed = OAuth2PkceFlow.parseCallback(redirectUri, request.state)) {
            is OAuthCallbackResult.Rejected -> {
                pendingAuth = null
                showNotice("Sign-in cancelled: ${parsed.reason}", isError = true, signIn = true)
            }
            is OAuthCallbackResult.Code -> {
                pendingAuth = null
                viewModelScope.launch {
                    _state.update { it.copy(isAuthorizing = true) }
                    oauth.exchangeCode(
                        endpoints = endpoints,
                        clientId = clientId,
                        code = parsed.authorizationCode,
                        verifier = request.codeVerifier,
                        redirectUri = redirectTarget ?: com.arstarcom.mobile.auth.OAuth2PkceFlow.REDIRECT_URI
                    )
                        .onSuccess { token -> persistToken(endpoints, clientId, token) }
                        .onFailure { error ->
                            showNotice("Sign-in failed: ${error.message}", isError = true, signIn = true)
                            _state.update { s -> s.copy(isAuthorizing = false) }
                        }
                }
            }
        }
    }

    private fun persistToken(endpoints: OAuthEndpoints, clientId: String, token: TokenResponse) {
        val session = OAuthSession.fromToken(endpoints, clientId, token)
        sessionManager.saveInitial(session)
        _state.update {
            it.copy(
                isSignedIn = true,
                isAuthorizing = false,
                grantedScopes = session.scopes,
                canPublish = session.publishUnlocked,
                sessionExpiresAtEpochMs = session.accessTokenExpiresAtEpochMs
            )
        }
        refreshAll()
    }

    /** Re-runs the consent flow to grant scopes the current token lacks. */
    fun reauthorize(onAuthorizationUrl: (String) -> Unit) {
        sessionManager.signOut()
        _state.update { it.copy(isSignedIn = false, canPublish = false, grantedScopes = emptyList(), snapshot = null) }
        beginSignIn(onAuthorizationUrl)
    }

    fun signOut() {
        sessionManager.signOut()
        _state.update { NativeUiState(baseUrl = baseUrl) }
        showNotice("Signed out of ARSTARCOM")
    }

    // ------------------------------------------------------------------ data

    override fun onCleared() {
        super.onCleared()
        loopbackServer?.stop()
        loopbackServer = null
    }

    fun selectTab(tab: NativeTab) {
        _state.update { it.copy(tab = tab) }
        if (_state.value.isSignedIn) {
            when (tab) {
                NativeTab.QUEUE -> loadQueueSettings()
                else -> Unit
            }
        }
    }

    fun refreshAll() {
        if (!_state.value.isSignedIn) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true) }
            val brandId = store.lastSelectedBrandId()
            val profileResult = repository.loadProfile()
            profileResult.onFailure { error ->
                _state.update { it.copy(isRefreshing = false) }
                if (error is ArstarcomRepository.UnsignedInError) {
                    _state.update { it.copy(isSignedIn = false) }
                    showNotice("Your session expired. Sign in again to continue.", isError = true, signIn = true)
                } else {
                    showNotice("Unable to load workspace: ${error.message}", isError = true, retry = true)
                }
                return@launch
            }
            val profile = profileResult.getOrThrow()
            val brands = profile.brands
            val effectiveBrand = brandId?.takeIf { id -> brands.any { it.id == id } }
                ?: brands.firstOrNull()?.id
            effectiveBrand?.let { store.saveSelectedBrandId(it) }

            val snapshot = repository.loadWorkspaceSnapshot(effectiveBrand).getOrNull()
            val content = repository.loadContent(effectiveBrand).getOrDefault(_state.value.content)
            val session = store.session()
            _state.update { current ->
                current.copy(
                    isRefreshing = false,
                    profile = profile,
                    brands = brands,
                    selectedBrandId = effectiveBrand,
                    snapshot = snapshot,
                    content = content,
                    grantedScopes = session?.scopes ?: current.grantedScopes,
                    canPublish = session?.publishUnlocked ?: current.canPublish,
                    sessionExpiresAtEpochMs = session?.accessTokenExpiresAtEpochMs
                )
            }
        }
    }

    fun selectBrand(brandId: String) {
        store.saveSelectedBrandId(brandId)
        _state.update { it.copy(selectedBrandId = brandId) }
        refreshAll()
    }

    fun filterContent(status: String?) {
        if (!_state.value.isSignedIn) return
        _state.update { it.copy(contentFilter = status) }
        viewModelScope.launch {
            val brandId = _state.value.selectedBrandId ?: store.lastSelectedBrandId()
            repository.loadContent(brandId, status).onSuccess { items ->
                _state.update { it.copy(content = items) }
            }.onFailure { showNotice("Unable to load content: ${it.message}", isError = true, retry = true) }
        }
    }

    // ------------------------------------------------------------- publishing

    fun publishNow(contentId: String) {
        if (!_state.value.isSignedIn) return
        if (!_state.value.canPublish) {
            showNotice(
                "Publishing needs the brandmind:publish scope, which this authorization did not grant.",
                isError = true,
                reauthorize = true
            )
            return
        }
        _state.update { it.copy(pendingPublishId = contentId) }
        viewModelScope.launch {
            repository.publishNow(contentId, _state.value.selectedBrandId)
                .onSuccess { outcome ->
                    _state.update { it.copy(pendingPublishId = null, lastPublish = outcome) }
                    showNotice("Publishing accepted: ${outcome.message}")
                    refreshAll()
                }
                .onFailure { error ->
                    _state.update { it.copy(pendingPublishId = null) }
                    when (error) {
                        is ArstarcomRepository.MissingScopeError -> showNotice(
                            error.message ?: "Missing publishing scope", true, reauthorize = true
                        )
                        is ArstarcomRepository.UnsignedInError -> {
                            _state.update { it.copy(isSignedIn = false) }
                            showNotice("Session expired. Sign in again.", true, signIn = true)
                        }
                        else -> showNotice("Publish failed: ${error.message}", isError = true, retry = true)
                    }
                }
        }
    }

    fun retryPublish(contentId: String) {
        _state.update { it.copy(pendingPublishId = contentId) }
        viewModelScope.launch {
            repository.retryPublish(contentId)
                .onSuccess { outcome ->
                    _state.update { it.copy(pendingPublishId = null, lastPublish = outcome) }
                    showNotice("Retry queued: ${outcome.message}")
                    refreshAll()
                }
                .onFailure {
                    _state.update { s -> s.copy(pendingPublishId = null) }
                    showNotice("Retry failed: ${it.message}", isError = true)
                }
        }
    }

    fun runQueueNext() {
        _state.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            repository.queueNext(_state.value.selectedBrandId)
                .onSuccess { outcome ->
                    _state.update { it.copy(isRefreshing = false, lastPublish = outcome) }
                    showNotice("Queue next: ${outcome.message}")
                    refreshAll()
                }
                .onFailure {
                    _state.update { s -> s.copy(isRefreshing = false) }
                    showNotice("Queue next failed: ${it.message}", isError = true)
                }
        }
    }

    fun loadQueueSettings() {
        viewModelScope.launch {
            repository.loadQueueSettings(_state.value.selectedBrandId)
                .onSuccess { settings -> _state.update { it.copy(queueSettings = settings) } }
        }
    }

    fun setQueueEnabled(enabled: Boolean) {
        val current = _state.value.queueSettings ?: QueueSettings()
        saveQueueSettings(enabled, current.intervalMinutes)
    }

    fun setQueueInterval(minutes: Int) {
        val current = _state.value.queueSettings ?: QueueSettings()
        saveQueueSettings(current.enabled, minutes)
    }

    private fun saveQueueSettings(enabled: Boolean, intervalMinutes: Int) {
        viewModelScope.launch {
            repository.saveQueueSettings(enabled, intervalMinutes, _state.value.selectedBrandId)
                .onSuccess { settings ->
                    _state.update { it.copy(queueSettings = settings) }
                    showNotice("Queue settings saved")
                }
                .onFailure { showNotice("Could not save queue settings: ${it.message}", isError = true) }
        }
    }

    // ---------------------------------------------------------------- drafts

    fun updateDraftTitle(value: String) {
        _state.update { it.copy(draftTitle = value) }
    }

    fun updateDraftCaption(value: String) {
        _state.update { it.copy(draftCaption = value) }
    }

    fun saveDraft() {
        val current = _state.value
        val brandId = current.selectedBrandId
        if (brandId == null) {
            showNotice("Select a brand before saving a draft", isError = true)
            return
        }
        if (current.draftTitle.isBlank() || current.draftCaption.isBlank()) {
            showNotice("A draft needs both a title and a caption", isError = true)
            return
        }
        _state.update { it.copy(isSavingDraft = true) }
        viewModelScope.launch {
            repository.createDraft(brandId, current.draftTitle, current.draftCaption)
                .onSuccess {
                    _state.update { s ->
                        s.copy(isSavingDraft = false, draftTitle = "", draftCaption = "", content = listOf(it) + s.content)
                    }
                    showNotice("Draft saved to your ARSTARCOM library")
                }
                .onFailure { error ->
                    _state.update { s -> s.copy(isSavingDraft = false) }
                    showNotice("Draft not saved: ${error.message}", isError = true)
                }
        }
    }

    fun openDraft(title: String, caption: String) {
        _state.update { it.copy(draftTitle = title, draftCaption = caption, tab = NativeTab.PUBLISH) }
    }

    // --------------------------------------------------------------- notices

    fun showNotice(
        message: String,
        isError: Boolean = false,
        reauthorize: Boolean = false,
        retry: Boolean = false,
        signIn: Boolean = false
    ) {
        val actions = buildList {
            if (signIn) add(NoticeAction("Sign in", NoticeActionKind.SIGN_IN))
            if (reauthorize) add(NoticeAction("Re-authorize", NoticeActionKind.REAUTHORIZE))
            if (retry) add(NoticeAction("Retry", NoticeActionKind.RETRY))
            add(NoticeAction("Dismiss", NoticeActionKind.DISMISS))
        }
        _state.update { it.copy(notices = (it.notices + Notice(message, isError, actions)).takeLast(3)) }
    }

    fun dismissNotice(id: Long) {
        _state.update { s -> s.copy(notices = s.notices.filterNot { it.id == id }) }
    }

    companion object {
        /**
         * Scopes requested at consent. The web app's OAuth consent screen decides
         * which of these the *user's plan* may grant; requesting publish here never
         * bypasses server-side entitlement checks.
         */
        val REQUESTED_SCOPES = listOf(
            "brandmind:read",
            "brandmind:drafts",
            "brandmind:schedule",
            "brandmind:publish"
        )

        fun factory(
            oauth: ArstarcomOAuthClient,
            sessionManager: SessionManager,
            store: SessionStore,
            repository: ArstarcomRepository,
            baseUrl: String = BuildConfig.ARSTARCOM_BASE_URL
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ArstarcomNativeViewModel(oauth, sessionManager, store, repository, baseUrl) as T
        }
    }
}
