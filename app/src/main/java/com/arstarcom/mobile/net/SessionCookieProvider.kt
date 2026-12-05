package com.arstarcom.mobile.net

import android.webkit.CookieManager
import java.net.URI

/**
 * Supplies the ARSTARCOM browser cookie header to native requests for routes that
 * authenticate with the Supabase SSR session (queue settings, queue-next, retry).
 *
 * The cookies are the *same* ones the in-app console uses; nothing is copied,
 * forged or stored in a second place. If the console is not signed in the header
 * is empty, and the repository reports [com.arstarcom.mobile.data.ArstarcomRepository.SessionRequiredError]
 * instead of pretending the call succeeded.
 */
fun interface SessionCookieProvider {
    /** Cookie header value for the production origin, or null when absent. */
    fun cookieHeader(): String?

    companion object {
        /** Reads the live WebView cookie store synchronously. */
        fun fromWebViewCookies(baseUrl: String): SessionCookieProvider = SessionCookieProvider {
            val host = runCatching { URI(baseUrl).host }.getOrNull() ?: return@SessionCookieProvider null
            val cookies = runCatching {
                CookieManager.getInstance().getCookie("https://$host")
            }.getOrNull()
            cookies?.takeIf { it.isNotBlank() }
        }

        /** Explicit cookie source, used by tests and by the console bridge. */
        fun of(value: () -> String?): SessionCookieProvider = SessionCookieProvider { value() }
    }
}
