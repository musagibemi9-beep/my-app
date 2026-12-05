package com.arstarcom.mobile.auth

/**
 * Platform-agnostic description of "how do I show the consent screen".
 * Android implementation launches Chrome Custom Tabs and receives the
 * `arstarcom://oauth/callback` deep link in MainActivity.
 */
interface OAuthBrowser {
    fun launchAuthorization(authorizationUrl: String)
}

object OAuthRedirect {
    /** True when the app was opened by the OAuth redirect (scheme + host only). */
    fun isConsentRedirect(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { java.net.URI(rawUrl) }.getOrNull() ?: return false
        val path = uri.path.orEmpty()
        return uri.scheme.equals(OAuth2PkceFlow.REDIRECT_SCHEME, true) &&
            uri.host.equals(OAuth2PkceFlow.REDIRECT_HOST, true) &&
            (path == "/callback" || path.startsWith("/callback/"))
    }
}
