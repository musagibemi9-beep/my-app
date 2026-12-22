package com.example

import com.example.config.ArstarcomConfig
import com.example.config.ArstarcomDestination
import com.example.config.ShellChromeMode
import com.example.config.UrlHandlingDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArstarcomRoutesTest {

    private val prodBase = "https://arstarcom.vercel.app"

    @Test
    fun `primary tabs match ARSTARCOM core daily workflows`() {
        assertEquals(
            listOf(
                ArstarcomDestination.HOME,
                ArstarcomDestination.CREATE,
                ArstarcomDestination.PUBLISH,
                ArstarcomDestination.ENGAGE
            ),
            ArstarcomConfig.primaryTabs
        )
        assertEquals("$prodBase/dashboard", ArstarcomDestination.HOME.fullUrl("$prodBase/"))
        assertEquals("$prodBase/dashboard/create", ArstarcomDestination.CREATE.fullUrl(prodBase))
        assertEquals("$prodBase/dashboard/calendar", ArstarcomDestination.PUBLISH.fullUrl(prodBase))
        assertEquals("$prodBase/dashboard/crm/inbox", ArstarcomDestination.ENGAGE.fullUrl(prodBase))
    }

    @Test
    fun `all 65 GitHub App Router pages resolve cleanly via resolveUrlContext`() {
        val all65SamplePaths = listOf(
            "/",
            "/admin",
            "/auth/continue",
            "/auth/error",
            "/auth/phone",
            "/auth/verify",
            "/dashboard",
            "/dashboard/agents",
            "/dashboard/analytics",
            "/dashboard/analytics/youtube",
            "/dashboard/brands",
            "/dashboard/brands/brand-1",
            "/dashboard/brands/brand-1/brain-setup",
            "/dashboard/brands/brand-1/brand-status",
            "/dashboard/brands/brand-1/content-studio",
            "/dashboard/brands/brand-1/identity",
            "/dashboard/brands/brand-1/intelligence",
            "/dashboard/brands/brand-1/intelligence/generate",
            "/dashboard/brands/brand-1/knowledge",
            "/dashboard/brands/brand-1/profile",
            "/dashboard/brands/brand-1/social-accounts",
            "/dashboard/calendar",
            "/dashboard/community",
            "/dashboard/content",
            "/dashboard/content-studio",
            "/dashboard/create",
            "/dashboard/crm",
            "/dashboard/crm/contacts/lead-42",
            "/dashboard/crm/inbox",
            "/dashboard/crm/instagram",
            "/dashboard/crm/messenger",
            "/dashboard/crm/whatsapp",
            "/dashboard/crm/whatsapp/inbox",
            "/dashboard/design-studio",
            "/dashboard/growth",
            "/dashboard/ideas",
            "/dashboard/integrations",
            "/dashboard/intelligence",
            "/dashboard/linkedin-pages",
            "/dashboard/onboarding",
            "/dashboard/pilot-demos",
            "/dashboard/plans",
            "/dashboard/publishing/certification",
            "/dashboard/publishing/recovery",
            "/dashboard/publishing/visibility",
            "/dashboard/settings",
            "/dashboard/settings/replies",
            "/dashboard/social-accounts",
            "/dashboard/social-history",
            "/dashboard/tools",
            "/features",
            "/ideas",
            "/ideation-studio",
            "/integrations",
            "/kit/demo-kit",
            "/l/short-link",
            "/login",
            "/plan-studio",
            "/privacy",
            "/privacy-policy",
            "/signup",
            "/support",
            "/terms",
            "/terms-of-service",
            "/workflows"
        )

        assertEquals(ArstarcomConfig.SYNCED_GITHUB_PAGE_COUNT, all65SamplePaths.size)
        all65SamplePaths.forEach { path ->
            val resolved = ArstarcomConfig.resolveUrlContext("$prodBase$path")
            assertNotNull("Expected route context for $path", resolved)
        }

        // Verify query-aware, dynamic, and callback titles specifically
        assertEquals(
            "Brand Brain Setup",
            ArstarcomConfig.resolveUrlContext("$prodBase/dashboard/brands/b99/brain-setup")?.title
        )
        assertEquals(
            ArstarcomDestination.CHANNELS,
            ArstarcomConfig.resolveUrlContext("$prodBase/dashboard/brands/b99/social-accounts")?.destination
        )
        assertEquals(
            ArstarcomDestination.DEVELOPER_SETTINGS,
            ArstarcomConfig.resolveUrlContext("$prodBase/dashboard/settings?view=developer")?.destination
        )
        assertEquals(
            ArstarcomDestination.CRM_WHATSAPP_INBOX,
            ArstarcomConfig.resolveUrlContext("$prodBase/dashboard/crm/whatsapp/inbox")?.destination
        )
        assertEquals(
            "Confirm Account",
            ArstarcomConfig.resolveUrlContext("$prodBase/auth/confirm?token_hash=abc")?.title
        )
    }

    @Test
    fun `chromeModeForPath isolates auth, onboarding, and immersive studios`() {
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, ArstarcomConfig.chromeModeForPath("/login"))
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, ArstarcomConfig.chromeModeForPath("/signup"))
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, ArstarcomConfig.chromeModeForPath("/auth/verify"))
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, ArstarcomConfig.chromeModeForPath("/auth/confirm"))
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, ArstarcomConfig.chromeModeForPath("/dashboard/onboarding"))

        assertEquals(ShellChromeMode.IMMERSIVE_STUDIO, ArstarcomConfig.chromeModeForPath("/dashboard/design-studio"))
        assertEquals(ShellChromeMode.IMMERSIVE_STUDIO, ArstarcomConfig.chromeModeForPath("/ideation-studio"))
        assertEquals(ShellChromeMode.IMMERSIVE_STUDIO, ArstarcomConfig.chromeModeForPath("/plan-studio"))

        assertEquals(ShellChromeMode.WORKSPACE, ArstarcomConfig.chromeModeForPath("/dashboard"))
        assertEquals(ShellChromeMode.WORKSPACE, ArstarcomConfig.chromeModeForPath("/dashboard/create"))
        assertEquals(ShellChromeMode.WORKSPACE, ArstarcomConfig.chromeModeForPath("/dashboard/crm/inbox"))
    }

    @Test
    fun `groupedDirectoryModules filters across labels, categories, and keywords`() {
        val allSections = ArstarcomConfig.groupedDirectoryModules("")
        assertEquals(6, allSections.size)

        val whatsappResults = ArstarcomConfig.groupedDirectoryModules("whatsapp")
            .flatMap { it.items }
        assertTrue(whatsappResults.contains(ArstarcomDestination.CRM_WHATSAPP))
        assertTrue(whatsappResults.contains(ArstarcomDestination.CRM_WHATSAPP_INBOX))

        val recoveryResults = ArstarcomConfig.groupedDirectoryModules("recovery")
            .flatMap { it.items }
        assertTrue(recoveryResults.contains(ArstarcomDestination.PUBLISHING_RECOVERY))

        val emptyResults = ArstarcomConfig.groupedDirectoryModules("nonexistent-xyz-module")
        assertTrue(emptyResults.isEmpty())
    }

    @Test
    fun `isExactTrustedAppOrigin and isAllowedAppLink enforce strict HTTPS exact origin`() {
        assertTrue(ArstarcomConfig.isExactTrustedAppOrigin("$prodBase/auth/confirm?token=123", prodBase))
        assertTrue(ArstarcomConfig.isAllowedAppLink("$prodBase/kit/demo", prodBase))
        assertFalse(ArstarcomConfig.isAllowedAppLink("http://arstarcom.vercel.app/auth/confirm", prodBase))
        assertFalse(ArstarcomConfig.isAllowedAppLink("https://evil.arstarcom.vercel.app/dashboard", prodBase))
        assertFalse(ArstarcomConfig.isAllowedAppLink("https://arstarcom.vercel.app:8443/dashboard", prodBase))
        assertFalse(ArstarcomConfig.isAllowedAppLink("https://example.com/dashboard", prodBase))
    }

    @Test
    fun `isTrustedPopupOrigin allows trusted HTTPS connectors and rejects untrusted or WebView-banned hosts`() {
        assertTrue(ArstarcomConfig.isTrustedPopupOrigin("$prodBase/cloud/onedrive-callback.html", prodBase))
        assertTrue(ArstarcomConfig.isTrustedPopupOrigin("https://www.facebook.com/v20.0/dialog/oauth", prodBase))
        assertTrue(ArstarcomConfig.isTrustedPopupOrigin("https://www.canva.com/api/oauth/authorize", prodBase))
        assertTrue(ArstarcomConfig.isTrustedPopupOrigin("https://login.microsoftonline.com/common/oauth2/v2.0/authorize", prodBase))

        // Must reject WebView-prohibited providers so they go to system browser instead
        assertFalse(ArstarcomConfig.isTrustedPopupOrigin("https://accounts.google.com/o/oauth2/v2/auth", prodBase))
        assertFalse(ArstarcomConfig.isTrustedPopupOrigin("https://appleid.apple.com/auth/authorize", prodBase))

        // Must reject HTTP and arbitrary third-party domains
        assertFalse(ArstarcomConfig.isTrustedPopupOrigin("http://www.facebook.com/dialog/oauth", prodBase))
        assertFalse(ArstarcomConfig.isTrustedPopupOrigin("https://evil.example.com/phish", prodBase))
    }

    @Test
    fun `classifyUrl routes same origin and social connectors in WebView and Google or Apple OAuth to System Browser`() {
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
        val googleDecision = ArstarcomConfig.classifyUrl("https://accounts.google.com/o/oauth2/v2/auth", prodBase)
        assertTrue(googleDecision is UrlHandlingDecision.OpenSystemBrowserAuth)
        assertEquals("Google", (googleDecision as UrlHandlingDecision.OpenSystemBrowserAuth).providerLabel)

        val appleDecision = ArstarcomConfig.classifyUrl("https://appleid.apple.com/auth/authorize", prodBase)
        assertTrue(appleDecision is UrlHandlingDecision.OpenSystemBrowserAuth)
        assertEquals("Apple", (appleDecision as UrlHandlingDecision.OpenSystemBrowserAuth).providerLabel)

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
