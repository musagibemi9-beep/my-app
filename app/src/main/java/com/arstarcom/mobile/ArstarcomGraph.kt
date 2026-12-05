package com.arstarcom.mobile

import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import android.net.Uri
import com.arstarcom.mobile.auth.ArstarcomOAuthClient
import com.arstarcom.mobile.auth.OAuthBrowser
import com.arstarcom.mobile.data.ArstarcomRepository
import com.arstarcom.mobile.data.EncryptedSessionStore
import com.arstarcom.mobile.data.SessionManager
import com.arstarcom.mobile.data.SessionStore
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.UrlConnectionHttpGateway
import com.example.config.ArstarcomConfig

/**
 * Minimal hand-rolled dependency graph — no DI framework, so a fresh clone stays
 * buildable with zero codegen and the whole graph is trivially replaceable in
 * tests.
 */
class ArstarcomGraph(
    val baseUrl: String,
    val store: SessionStore,
    val gateway: HttpGateway = UrlConnectionHttpGateway
) {
    val oauth = ArstarcomOAuthClient(gateway)
    val sessionManager = SessionManager(
        store = store,
        refresher = { endpoints, clientId, refreshToken ->
            oauth.refresh(endpoints, clientId, refreshToken)
        }
    )
    /** Browser-session bridge for cookie-authenticated routes (queue, retry). */
    val sessionCookies: com.arstarcom.mobile.net.SessionCookieProvider =
        com.arstarcom.mobile.net.SessionCookieProvider.fromWebViewCookies(baseUrl)

    val repository = ArstarcomRepository(
        baseUrl = baseUrl,
        sessionManager = sessionManager,
        gateway = gateway,
        cookieProvider = { sessionCookies.cookieHeader() }
    )

    companion object {
        fun create(context: Context): ArstarcomGraph = ArstarcomGraph(
            baseUrl = ArstarcomConfig.baseUrl,
            store = EncryptedSessionStore.create(context)
        )
    }
}

/** Chrome Custom Tabs implementation of the consent-screen launcher. */
class CustomTabsOAuthBrowser(private val context: Context) : OAuthBrowser {
    override fun launchAuthorization(authorizationUrl: String) {
        runCatching {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setUrlBarHidingEnabled(true)
                .build()
                .launchUrl(context, Uri.parse(authorizationUrl))
        }.onFailure {
            openPlainBrowser(authorizationUrl)
        }
    }

    private fun openPlainBrowser(url: String) {
        runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
