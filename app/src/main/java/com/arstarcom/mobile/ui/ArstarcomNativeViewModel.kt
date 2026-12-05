package com.arstarcom.mobile.ui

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
import com.arstarcom.mobile.data.Brand
import com.arstarcom.mobile.data.ContentItem
import com.arstarcom.mobile.data.PublishOutcome
import com.arstarcom.mobile.data.QueueConfig
import com.arstarcom.mobile.data.QueueSettingsUpdate
import com.arstarcom.mobile.data.SocialAccount
import com.arstarcom.mobile.data.SessionManager
import com.arstarcom.mobile.data.SessionStore
import com.arstarcom.mobile.data.WorkspaceProfile
import com.arstarcom.mobile.data.WorkspaceSnapshot
import com.example.BuildConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class NativeTab { DASHBOARD, LIBRARY, PUBLISH, QUEUE, ACCOUNT }

data class NoticeAction(val label: String, val kind: NoticeActionKind)

enum class NoticeActionKind { REAUTHORIZE, RETRY, DISMISS, SIGN_IN, OPEN_CONSOLE }

data class Notice(
    val message: String,
    val isError: Boolean = false,
    val actions: List<NoticeAction> = emptyList(),
    val id: Long = System.nanoTime()
)

data class NativeUiState(
    val baseUrl: String = BuildConfig.ARSTARCOM_BASE_URL,
    val tab: NativeTab = NativeTab.DASHBOARD,
    val isSignedIn: Boolean = false,
    val signInExpired: Boolean = false,
    val isAuthorizing: Boolean = false,
    val isRefreshing: Boolean = false,
    val profile: WorkspaceProfile? = null,
    val selectedBrandId: String? = null,
    val snapshot: WorkspaceSnapshot? = null,
    val content: List<ContentItem> = emptyList(),
    val contentFilter: String? = null,
    val selectedDestinationIds: Set<String> = emptySet(),
    val queueConfig: QueueConfig? = null,
    val queueError: String? = null,
    val grantedScopes: List<String> = emptyList(),
    val canPublish: Boolean = false,
    val canDraft: Boolean = false,
    val isPublishing: Boolean = false,
    val isSavingDraft: Boolean = false,
    val isQueuing: Boolean = false,
    val lastPublish: PublishOutcome? = null,
    val draftTitle: String = "",
    val draftCaption: String = "",
    val draftHashtags: String = "",
    val draftMediaUrls: String = "",
    val savedDraftId: String? = null,
    val sessionExpiresAtEpochMs: Long? = null,
    val notices: List<Notice> = emptyList()
) {
    val brands: List<Brand> get() = profile?.selectableBrands.orEmpty()
    val selectedBrand: Brand? get() = brands.firstOrNull { it.id == selectedBrandId }
    val accounts: List<SocialAccount> get() = snapshot?.accounts.orEmpty()
    val connectedAccounts: List<SocialAccount> get() = accounts.filter { it.isConnected }
    val destinationsSelected: Boolean get() = selectedDestinationIds.isNotEmpty()
    val canSubmitPublish: Boolean
        get() = canPublish && draftTitle.isNotBlank() && draftCaption.isNotBlank() && destinationsSelected && !isPublishing
    val hasWorkspace: Boolean get() = !brands.isEmpty()
    val isEmptyWorkspace: Boolean
        get() = isSignedIn && !isRefreshing && hasWorkspace && snapshot?.sectionErrors.orEmpty().isEmpty() && content.isEmpty() && accounts.isEmpty()

    internal fun resetForBrand(brandId: String?): NativeUiState =
        copy(selectedBrandId = brandId, selectedDestinationIds = emptySet(),
            draftTitle = "", draftCaption = "", draftHashtags = "", draftMediaUrls = "", savedDraftId = null,
            content = emptyList(), contentFilter = null, snapshot = null, queueConfig = null,
            queueError = null, lastPublish = null)
}

class ArstarcomNativeViewModel(
    private val oauth: ArstarcomOAuthClient,
    private val sessionManager: SessionManager,
    private val store: SessionStore,
    private val repository: ArstarcomRepository,
    private val baseUrl: String = BuildConfig.ARSTARCOM_BASE_URL,
    private val clearWebSession: () -> Unit = {}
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

    // ------------------------------------------------------------------- auth

    private fun restoreSession() {
        val session = store.session() ?: return
        val expired = sessionManager.reason() == SessionManager.SignedOutReason.EXPIRED_OR_REVOKED
        _state.update {
            it.copy(
                isSignedIn = true,
                signInExpired = expired,
                grantedScopes = session.scopes,
                canPublish = session.publishUnlocked,
                canDraft = session.canDraft,
                sessionExpiresAtEpochMs = session.accessTokenExpiresAtEpochMs
            )
        }
        refreshAll()
    }

    fun beginSignIn(onAuthorizationUrl: (String) -> Unit) {
        if (_state.value.isAuthorizing) return
        _state.update { it.copy(isAuthorizing = true) }
        viewModelScope.launch {
            val endpoints = oauth.discover(baseUrl).getOrElse {
                showNotice("Cannot reach ARSTARCOM sign-in: ${it.message}", isError = true, retry = true)
                _state.update { s -> s.copy(isAuthorizing = false) }
                return@launch
            }
            store.saveEndpoints(endpoints)
            pendingEndpoints = endpoints

            val server = loopbackServer ?: com.arstarcom.mobile.auth.LoopbackRedirectServer().also {
                loopbackServer = it
                runCatching { it.start() }.onFailure { error ->
                    loopbackServer = null
                    showNotice("Cannot open the secure sign-in listener: ${error.message}", isError = true, retry = true)
                    _state.update { s -> s.copy(isAuthorizing = false) }
                    return@launch
                }
            }
            val redirectUri = OAuth2PkceFlow.loopbackRedirectUri(server.port)
            pendingRedirectUri = redirectUri

            val client: RegisteredClient = store.registeredClient()
                ?.takeIf { it.redirectUris.isEmpty() || it.redirectUris.contains(redirectUri) }
                ?: oauth.registerClient(endpoints, redirectUri).getOrElse {
                    server.stop()
                    loopbackServer = null
                    pendingAuth = null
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
            server.awaitCallback { captured ->
                viewModelScope.launch {
                    if (loopbackServer !== server) return@launch
                    loopbackServer = null
                    onLoopbackCallback(captured)
                }
            }
            onAuthorizationUrl(request.authorizationUrl)
        }
    }

    private fun onLoopbackCallback(captured: com.arstarcom.mobile.auth.LoopbackRedirectServer.Captured?) {
        if (captured == null) {
            pendingAuth = null
            _state.update { it.copy(isAuthorizing = false) }
            showNotice("Sign-in was cancelled or timed out", isError = true, signIn = true)
            return
        }
        onAuthorizationRedirect(captured.rawCallbackUrl)
    }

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
                _state.update { it.copy(isAuthorizing = false) }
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
                        redirectUri = redirectTarget ?: OAuth2PkceFlow.REDIRECT_URI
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
                signInExpired = false,
                isAuthorizing = false,
                grantedScopes = session.scopes,
                canPublish = session.publishUnlocked,
                canDraft = session.canDraft,
                sessionExpiresAtEpochMs = session.accessTokenExpiresAtEpochMs
            )
        }
        refreshAll()
    }

    fun reauthorize(onAuthorizationUrl: (String) -> Unit) {
        signOut()
        beginSignIn(onAuthorizationUrl)
    }

    fun signOut() {
        viewModelScope.coroutineContext.cancelChildren()
        pendingAuth = null
        pendingEndpoints = null
        pendingClientId = null
        pendingRedirectUri = null
        loopbackServer?.stop()
        loopbackServer = null
        refreshJob = null
        sessionManager.signOut()
        clearWebSession()
        _state.update { NativeUiState(baseUrl = baseUrl) }
        showNotice("Signed out of the app and its web console. Your external browser may still be signed in.")
    }

    override fun onCleared() {
        super.onCleared()
        loopbackServer?.stop()
        loopbackServer = null
    }

    // ------------------------------------------------------------------- data

    fun selectTab(tab: NativeTab) {
        _state.update { it.copy(tab = tab) }
        if (tab == NativeTab.QUEUE && _state.value.isSignedIn) loadQueueSettings()
    }

    fun refreshAll() {
        if (!_state.value.isSignedIn) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true) }
            val preferredBrand = store.lastSelectedBrandId()
            val snapshotResult = repository.loadWorkspaceSnapshot(preferredBrand)

            snapshotResult.fold(
                onSuccess = { snapshot ->
                    val brandId = snapshot.selectedBrand?.id
                    store.saveSelectedBrandId(brandId)
                    val session = store.session()
                    _state.update { original ->
                        val current = if (original.selectedBrandId != null && original.selectedBrandId != brandId)
                            original.resetForBrand(brandId) else original
                        val stillValid = current.selectedDestinationIds.filterTo(mutableSetOf()) { id ->
                            snapshot.accounts.any { it.id == id && it.isConnected }
                        }
                        current.copy(
                            isRefreshing = false,
                            profile = snapshot.profile,
                            selectedBrandId = brandId,
                            snapshot = snapshot,
                            content = snapshot.content,
                            selectedDestinationIds = stillValid,
                            grantedScopes = session?.scopes ?: current.grantedScopes,
                            canPublish = session?.publishUnlocked ?: current.canPublish,
                            canDraft = session?.canDraft ?: current.canDraft,
                            sessionExpiresAtEpochMs = session?.accessTokenExpiresAtEpochMs,
                            signInExpired = false
                        )
                    }
                },
                onFailure = { error -> handleLoadFailure(error) }
            )
        }
    }

    private fun handleLoadFailure(error: Throwable) {
        _state.update { it.copy(isRefreshing = false) }
        when (error) {
            is ArstarcomRepository.UnsignedInError -> {
                _state.update { it.copy(isSignedIn = false, signInExpired = true) }
                showNotice("Your ARSTARCOM session expired. Sign in again to continue.", isError = true, signIn = true)
            }
            is ArstarcomRepository.MissingScopeError ->
                showNotice(error.message ?: "Missing permission", isError = true, reauthorize = true)
            else -> showNotice(
                error.message ?: "Unable to load the workspace",
                isError = true,
                retry = true
            )
        }
    }

    fun selectBrand(brandId: String) {
        val current = _state.value
        if (brandId == current.selectedBrandId || current.brands.none { it.id == brandId }) return
        if (current.isPublishing || current.isSavingDraft || current.isQueuing) {
            showNotice("Finish the current request before switching brands.", isError = true)
            return
        }
        store.saveSelectedBrandId(brandId)
        _state.update {
            it.resetForBrand(brandId).copy(tab = NativeTab.DASHBOARD, isRefreshing = true)
        }
        refreshAll()
    }

    fun filterContent(status: String?) {
        _state.update { it.copy(contentFilter = status) }
        if (!_state.value.isSignedIn) return
        viewModelScope.launch {
            val brand = _state.value.selectedBrandId ?: return@launch
            repository.loadContent(brand, status).fold(
                onSuccess = { items -> _state.update {
                    if (it.isSignedIn && it.selectedBrandId == brand && it.contentFilter == status) it.copy(content = items) else it
                } },
                onFailure = { if (_state.value.selectedBrandId == brand) showNotice("Unable to load content: ${it.message}", isError = true, retry = true) }
            )
        }
    }

    // -------------------------------------------------------------- publishing

    fun toggleDestination(accountId: String) {
        _state.update { current ->
            if (current.connectedAccounts.none { it.id == accountId }) return@update current
            val next = current.selectedDestinationIds.toMutableSet()
            if (!next.add(accountId)) next.remove(accountId)
            current.copy(selectedDestinationIds = next)
        }
    }

    fun updateDraftTitle(value: String) {
        _state.update { it.copy(draftTitle = value.take(240)) }
    }

    fun updateDraftCaption(value: String) {
        _state.update { it.copy(draftCaption = value.take(10_000)) }
    }

    fun updateDraftHashtags(value: String) {
        _state.update { it.copy(draftHashtags = value) }
    }

    fun updateDraftMediaUrls(value: String) {
        _state.update { it.copy(draftMediaUrls = value) }
    }

    fun loadDraftIntoComposer(item: ContentItem) {
        val current = _state.value
        if (current.selectedBrandId != item.brandId || current.isPublishing || current.isSavingDraft || current.isQueuing) return
        // The integration list excludes media metadata. Reuse copy only; never
        // overwrite a stored post with incomplete media or stale destination data.
        _state.update {
            it.copy(tab = NativeTab.PUBLISH, draftTitle = item.title,
                draftCaption = item.caption, draftHashtags = item.hashtags.joinToString(" "),
                draftMediaUrls = "", savedDraftId = null, selectedDestinationIds = emptySet(), lastPublish = null)
        }
        showNotice("Text copied to a new draft. Attach media again; edit the original in the web console.", openConsole = true)
    }

    fun acceptSharedText(text: String) {
        val current = _state.value
        if (!current.isSignedIn) {
            showNotice("Sign in first, then share text again.", signIn = true)
            return
        }
        if (current.isPublishing || current.isSavingDraft || current.isQueuing) return
        _state.update {
            it.copy(tab = NativeTab.PUBLISH, draftTitle = "", draftCaption = text.take(10_000),
                draftHashtags = "", draftMediaUrls = "", savedDraftId = null,
                selectedDestinationIds = emptySet(), lastPublish = null)
        }
    }

    private fun hashtags(): List<String> =
        _state.value.draftHashtags.split(' ', ',', '\n')
            .map { it.trim().trimStart('#') }
            .filter { it.isNotBlank() }
            .take(30)

    private fun mediaUrls(): List<String> =
        _state.value.draftMediaUrls.split('\n', ',')
            .map(String::trim)
            .filter { it.isNotBlank() }
            .also { urls ->
                // The publish route only accepts absolute http(s) media.
                if (urls.any { !it.startsWith("https://") && !it.startsWith("http://") }) {
                    throw IllegalArgumentException("Media URLs must be absolute https:// links")
                }
            }
            .take(8)

    fun saveDraft() {
        val current = _state.value
        if (!current.isSignedIn || current.isSavingDraft || current.isPublishing || current.isQueuing) return
        val brandId = current.selectedBrandId
        if (brandId == null) {
            showNotice("Select a brand before saving a draft", isError = true)
            return
        }
        if (current.draftTitle.isBlank() || current.draftCaption.isBlank()) {
            showNotice("A draft needs both a title and a caption", isError = true)
            return
        }
        val media = runCatching { mediaUrls() }.getOrElse { error ->
            showNotice(error.message ?: "Invalid media URLs", isError = true)
            return
        }
        _state.update { it.copy(isSavingDraft = true) }
        viewModelScope.launch {
            repository.createDraft(
                brandId = brandId,
                title = current.draftTitle,
                caption = current.draftCaption,
                hashtags = hashtags(),
                mediaUrls = media
            ).fold(
                onSuccess = { draft ->
                    _state.update { s ->
                        s.copy(
                            isSavingDraft = false,
                            // Server generated id, kept verbatim for publish/queue.
                            savedDraftId = draft.item.id,
                            content = listOf(draft.item) + s.content.filterNot { it.id == draft.item.id }
                        )
                    }
                    showNotice("Draft saved to your ARSTARCOM library (id ${draft.item.id.take(8)}…)")
                },
                onFailure = { error ->
                    _state.update { s -> s.copy(isSavingDraft = false) }
                    presentActionableError("Draft not saved", error)
                }
            )
        }
    }

    fun publishNow() {
        val current = _state.value
        if (!current.isSignedIn || current.isPublishing || current.isSavingDraft || current.isQueuing) return
        if (!current.canPublish) {
            showNotice(
                "Publishing needs the brandmind:publish permission, which this authorization did not grant.",
                isError = true,
                reauthorize = true
            )
            return
        }
        val brandId = current.selectedBrandId
        if (brandId == null) {
            showNotice("Select a brand before publishing", isError = true)
            return
        }
        if (current.draftTitle.isBlank() || current.draftCaption.isBlank()) {
            showNotice("A post needs both a title and a caption", isError = true)
            return
        }
        if (current.selectedDestinationIds.isEmpty()) {
            showNotice("Select at least one connected destination", isError = true)
            return
        }
        val media = runCatching { mediaUrls() }.getOrElse { error ->
            showNotice(error.message ?: "Invalid media URLs", isError = true)
            return
        }

        _state.update { it.copy(isPublishing = true) }
        viewModelScope.launch {
            repository.publishNow(
                brandId = brandId,
                title = current.draftTitle,
                caption = current.draftCaption,
                socialAccountIds = current.selectedDestinationIds.toList(),
                mediaUrls = media,
                hashtags = hashtags(),
                contentId = current.savedDraftId
            ).fold(
                onSuccess = { outcome ->
                    _state.update { it.copy(isPublishing = false, lastPublish = outcome) }
                    val detail = outcome.results.joinToString("; ") { result ->
                        "${result.platform.ifBlank { "destination" }}: ${result.status}" +
                            (result.error?.let { " ($it)" } ?: "")
                    }
                    when {
                        outcome.anyDelivered -> showNotice("Publishing finished — ${outcome.summary}. ${detail.take(180)}")
                        outcome.uncertain > 0 -> showNotice(
                            "Publishing outcome unconfirmed — ${outcome.summary}. Verify in the console before retrying.",
                            isError = true,
                            openConsole = true
                        )
                        else -> showNotice("Publishing failed — ${outcome.summary}. ${detail.take(200)}", isError = true)
                    }
                    refreshAll()
                },
                onFailure = { error ->
                    _state.update { s -> s.copy(isPublishing = false) }
                    presentActionableError("Publish failed", error)
                }
            )
        }
    }

    // ------------------------------------------------------------------ queue

    fun loadQueueSettings() {
        val brandId = _state.value.selectedBrandId ?: return
        _state.update { it.copy(queueError = null) }
        viewModelScope.launch {
            repository.loadQueueSettings(brandId).fold(
                onSuccess = { config -> _state.update { if (it.selectedBrandId == brandId) it.copy(queueConfig = config, queueError = null) else it } },
                onFailure = { error ->
                    _state.update { if (it.selectedBrandId == brandId) it.copy(queueConfig = null, queueError = error.message) else it }
                }
            )
        }
    }

    fun setEvergreenEnabled(enabled: Boolean) {
        val current = _state.value
        val config = current.queueConfig ?: return
        val brandId = current.selectedBrandId ?: return
        saveQueue(
            QueueSettingsUpdate(
                brandId = brandId,
                timezone = config.timezone,
                slotDays = config.slotDays,
                slotTimes = config.slotTimes,
                defaultAccountIds = config.defaultAccountIds,
                evergreenEnabled = enabled,
                evergreenCooldownDays = config.evergreenCooldownDays,
                autoCrmFollowups = config.autoCrmFollowups
            )
        )
    }

    fun setSlotTimes(slotTimes: List<String>) {
        val current = _state.value
        val config = current.queueConfig ?: return
        val brandId = current.selectedBrandId ?: return
        saveQueue(
            QueueSettingsUpdate(
                brandId = brandId,
                timezone = config.timezone,
                slotDays = config.slotDays,
                slotTimes = slotTimes,
                defaultAccountIds = config.defaultAccountIds,
                evergreenEnabled = config.evergreenEnabled,
                evergreenCooldownDays = config.evergreenCooldownDays,
                autoCrmFollowups = config.autoCrmFollowups
            )
        )
    }

    private fun saveQueue(update: QueueSettingsUpdate) {
        viewModelScope.launch {
            repository.saveQueueSettings(update).fold(
                onSuccess = { config ->
                    _state.update { if (it.selectedBrandId == update.brandId) it.copy(queueConfig = config, queueError = null) else it }
                    showNotice("Queue settings saved")
                },
                onFailure = { error ->
                    _state.update { if (it.selectedBrandId == update.brandId) it.copy(queueError = error.message) else it }
                    presentActionableError("Could not save queue settings", error)
                }
            )
        }
    }

    /** Queues the saved draft (real id) to the selected destinations. */
    fun queueSavedDraft() {
        val current = _state.value
        if (!current.isSignedIn || current.isQueuing || current.isPublishing || current.isSavingDraft) return
        val contentId = current.savedDraftId
        if (contentId == null) {
            showNotice("Save the draft first — queueing needs the server's draft id", isError = true)
            return
        }
        if (current.selectedDestinationIds.isEmpty()) {
            showNotice("Select at least one connected destination first", isError = true)
            return
        }
        _state.update { it.copy(isQueuing = true) }
        viewModelScope.launch {
            repository.queueContent(
                contentId = contentId,
                socialAccountIds = current.selectedDestinationIds.toList()
            ).fold(
                onSuccess = { outcome ->
                    _state.update { it.copy(isQueuing = false) }
                    showNotice("Queued for ${outcome.scheduledAt}")
                    loadQueueSettings()
                },
                onFailure = { error ->
                    _state.update { s -> s.copy(isQueuing = false) }
                    presentActionableError("Could not queue this post", error)
                }
            )
        }
    }

    // ---------------------------------------------------------------- notices

    private fun presentActionableError(prefix: String, error: Throwable) {
        when (error) {
            is ArstarcomRepository.SessionRequiredError ->
                showNotice("$prefix: ${error.message}", isError = true, openConsole = true)
            is ArstarcomRepository.MissingScopeError ->
                showNotice("$prefix: ${error.message}", isError = true, reauthorize = true)
            is ArstarcomRepository.UnsignedInError -> {
                _state.update { it.copy(isSignedIn = false, signInExpired = true) }
                showNotice("$prefix: your session expired. Sign in again.", isError = true, signIn = true)
            }
            else -> {
                val message = error.message ?: "Unexpected error"
                // Surface MFA / entitlement / permission requirements verbatim.
                val needsConsole = message.contains("MFA_STEP_UP_REQUIRED") ||
                    message.contains("two-factor", true)
                showNotice("$prefix: $message", isError = true, openConsole = needsConsole, retry = !needsConsole)
            }
        }
    }

    fun showNotice(
        message: String,
        isError: Boolean = false,
        reauthorize: Boolean = false,
        retry: Boolean = false,
        signIn: Boolean = false,
        openConsole: Boolean = false
    ) {
        val actions = buildList {
            if (signIn) add(NoticeAction("Sign in", NoticeActionKind.SIGN_IN))
            if (reauthorize) add(NoticeAction("Re-authorize", NoticeActionKind.REAUTHORIZE))
            if (openConsole) add(NoticeAction("Open console", NoticeActionKind.OPEN_CONSOLE))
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
         * Scopes requested at consent. The platform grants what the account's plan
         * and consent screen allow; `brandmind:write` is accepted by the backend as
         * an equivalent of the drafts/publish scopes.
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
            baseUrl: String = BuildConfig.ARSTARCOM_BASE_URL,
            clearWebSession: () -> Unit = {}
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ArstarcomNativeViewModel(oauth, sessionManager, store, repository, baseUrl, clearWebSession) as T
        }
    }
}
