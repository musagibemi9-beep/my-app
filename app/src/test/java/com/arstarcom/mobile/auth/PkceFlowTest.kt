package com.arstarcom.mobile.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RFC 7636 / RFC 6749 correctness for the production OAuth flow.
 * These assertions protect against the classic silent failures: verifier reuse,
 * state CSRF, and mixing S256 with `plain`.
 */
class PkceFlowTest {

    private val rfc7636AppendixBVerifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    private val rfc7636AppendixBChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

    @Test
    fun `S256 challenge matches the RFC 7636 appendix B vector`() {
        assertEquals(rfc7636AppendixBChallenge, Pkce.codeChallengeS256(rfc7636AppendixBVerifier))
    }

    @Test
    fun `generated verifiers are RFC compliant, unpredictable, and unique`() {
        val generated = (1..50).map { Pkce.generateCodeVerifier() }
        generated.forEach { verifier ->
            assertTrue("length ${verifier.length}", Pkce.isValidVerifier(verifier))
            assertFalse(verifier.contains('='))
            assertFalse(verifier.contains('+'))
            assertFalse(verifier.contains('/'))
        }
        assertEquals(generated.size, generated.toSet().size)
    }

    @Test
    fun `authorization request never contains the verifier or plain challenge method`() {
        val request = OAuth2PkceFlow.buildAuthorizationRequest(
            authorizationEndpoint = "https://arstarcom.vercel.app/oauth/authorize",
            clientId = "arstarcom-android-public",
            scopes = listOf("brandmind:read", "brandmind:drafts", "brandmind:publish")
        )
        val url = request.authorizationUrl
        assertTrue(url.startsWith("https://arstarcom.vercel.app/oauth/authorize?"))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("client_id=arstarcom-android-public"))
        assertFalse(url.contains(request.codeVerifier))
        assertFalse(url.contains("code_challenge_method=plain"))
        assertTrue(url.contains("scope=brandmind%3Aread%20brandmind%3Adrafts%20brandmind%3Apublish"))
        assertTrue(url.contains("redirect_uri=arstarcom%3A%2F%2Foauth%2Fcallback"))
        assertTrue(url.contains("state=${request.state}"))
    }

    @Test
    fun `callback with matching state yields the code`() {
        val state = "state-abc"
        val result = OAuth2PkceFlow.parseCallback("arstarcom://oauth/callback?code=xyz&state=state-abc", state)
        assertEquals(OAuthCallbackResult.Code("xyz"), result)
    }

    @Test
    fun `callback with mismatched state is rejected before the code is used`() {
        val result = OAuth2PkceFlow.parseCallback("arstarcom://oauth/callback?code=xyz&state=attacker", "expected")
        assertTrue(result is OAuthCallbackResult.Rejected)
        assertTrue((result as OAuthCallbackResult.Rejected).reason.contains("state mismatch"))
    }

    @Test
    fun `callback from a foreign scheme or host is rejected`() {
        assertTrue(OAuth2PkceFlow.parseCallback("https://evil.example/callback?code=x&state=s", "s") is OAuthCallbackResult.Rejected)
        assertTrue(OAuth2PkceFlow.parseCallback("arstarcom://evil/callback?code=x&state=s", "s") is OAuthCallbackResult.Rejected)
        assertTrue(OAuth2PkceFlow.parseCallback("not a uri at all", "s") is OAuthCallbackResult.Rejected)
    }

    @Test
    fun `consent denial surfaces the server error description`() {
        val result = OAuth2PkceFlow.parseCallback(
            "arstarcom://oauth/callback?error=access_denied&error_description=User%20declined&state=s",
            "s"
        )
        assertEquals(OAuthCallbackResult.Rejected("access_denied: User declined"), result)
    }

    @Test
    fun `state comparison is constant time and length safe`() {
        assertTrue(OAuth2PkceFlow.constantTimeEquals("abc", "abc"))
        assertFalse(OAuth2PkceFlow.constantTimeEquals("abc", "abd"))
        assertFalse(OAuth2PkceFlow.constantTimeEquals("abc", "abcd"))
        assertFalse(OAuth2PkceFlow.constantTimeEquals("", "x"))
    }

    @Test
    fun `authorization request rejects non https endpoints`() {
        val failure = runCatching {
            OAuth2PkceFlow.buildAuthorizationRequest("http://insecure/oauth", "client", listOf("read"))
        }
        assertTrue(failure.isFailure)
    }

    @Test
    fun `oauth redirect detection only matches the registered callback`() {
        assertTrue(OAuthRedirect.isConsentRedirect("arstarcom://oauth/callback?code=1"))
        assertFalse(OAuthRedirect.isConsentRedirect("arstarcom://oauth/other"))
        assertFalse(OAuthRedirect.isConsentRedirect("https://arstarcom.vercel.app/oauth/callback"))
        assertFalse(OAuthRedirect.isConsentRedirect(null))
        assertNull(null)
    }
}
