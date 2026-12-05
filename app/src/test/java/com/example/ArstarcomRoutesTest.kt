package com.example

import com.example.config.ArstarcomConfig
import com.example.config.ArstarcomDestination
import com.example.config.UrlHandlingDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArstarcomRoutesTest {

    private val prodBase = "https://arstarcom.vercel.app"

    @Test
    fun `verified destinations resolve to production paths without trailing double slashes`() {
        assertEquals("$prodBase/dashboard", ArstarcomDestination.HOME.fullUrl("$prodBase/"))
        assertEquals("$prodBase/dashboard/create", ArstarcomDestination.CREATE.fullUrl(prodBase))
        assertEquals("$prodBase/dashboard/design-studio", ArstarcomDestination.DESIGN_STUDIO.fullUrl(prodBase))
        assertEquals("$prodBase/dashboard/social-accounts", ArstarcomDestination.SOCIAL_ACCOUNTS.fullUrl(prodBase))
        assertEquals("$prodBase/dashboard/crm", ArstarcomDestination.CRM.fullUrl(prodBase))
        assertEquals("$prodBase/dashboard/integrations", ArstarcomDestination.INTEGRATIONS.fullUrl(prodBase))
        assertEquals("$prodBase/admin", ArstarcomDestination.ADMIN.fullUrl(prodBase))
    }

    @Test
    fun `matchDestination performs longest prefix matching`() {
        assertEquals(
            ArstarcomDestination.CREATE,
            ArstarcomConfig.matchDestination("$prodBase/dashboard/create?draft=123")
        )
        assertEquals(
            ArstarcomDestination.DESIGN_STUDIO,
            ArstarcomConfig.matchDestination("$prodBase/dashboard/design-studio/canvas")
        )
        assertEquals(
            ArstarcomDestination.HOME,
            ArstarcomConfig.matchDestination("$prodBase/dashboard")
        )
        assertEquals(
            ArstarcomDestination.LOGIN,
            ArstarcomConfig.matchDestination("$prodBase/login?next=%2Fdashboard")
        )
    }

    @Test
    fun `classifyUrl routes same origin and social connectors in WebView and Google OAuth to Custom Tab`() {
        assertEquals(
            UrlHandlingDecision.LoadInWebView,
            ArstarcomConfig.classifyUrl("$prodBase/dashboard/calendar", prodBase)
        )
        assertEquals(
            UrlHandlingDecision.LoadInWebView,
            ArstarcomConfig.classifyUrl("https://www.facebook.com/v20.0/dialog/oauth", prodBase)
        )
        assertEquals(
            UrlHandlingDecision.LoadInWebView,
            ArstarcomConfig.classifyUrl("https://xyz.supabase.co/auth/v1/authorize", prodBase)
        )
        assertTrue(
            ArstarcomConfig.classifyUrl("https://accounts.google.com/o/oauth2/v2/auth", prodBase)
                is UrlHandlingDecision.OpenGoogleAuthCustomTab
        )
        assertTrue(
            ArstarcomConfig.classifyUrl("https://docs.example.com/guide", prodBase)
                is UrlHandlingDecision.OpenCustomTab
        )
    }

    @Test
    fun `classifyUrl blocks unsafe schemes and delegates mailto and tel`() {
        assertTrue(
            ArstarcomConfig.classifyUrl("javascript:alert(1)", prodBase)
                is UrlHandlingDecision.Block
        )
        assertTrue(
            ArstarcomConfig.classifyUrl("file:///etc/passwd", prodBase)
                is UrlHandlingDecision.Block
        )
        assertTrue(
            ArstarcomConfig.classifyUrl("mailto:support@arstarcom.com", prodBase)
                is UrlHandlingDecision.OpenSystemIntent
        )
        assertTrue(
            ArstarcomConfig.classifyUrl("tel:+254700000000", prodBase)
                is UrlHandlingDecision.OpenSystemIntent
        )
    }

    @Test
    fun `buildSharedCreateUrl URL encodes incoming shared text`() {
        val url = ArstarcomConfig.buildSharedCreateUrl("Launch post & promo!", prodBase)
        assertEquals("$prodBase/dashboard/create?shared=Launch+post+%26+promo%21", url)
    }
}
