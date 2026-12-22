package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.config.ArstarcomDestination
import com.example.config.ShellChromeMode
import com.example.network.ArstarcomBackendClient
import com.example.network.HttpGetFetcher
import com.example.ui.ArstarcomShellApp
import com.example.ui.ArstarcomShellViewModel
import com.example.ui.theme.ArstarcomTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ArstarcomRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun fakeClient(healthJson: String = healthyJson): ArstarcomBackendClient = ArstarcomBackendClient(
        baseUrl = "https://arstarcom.vercel.app",
        fetcher = HttpGetFetcher { url ->
            when {
                url.endsWith("/api/health") -> 200 to healthJson
                url.endsWith("/api/mcp/health") -> 200 to """
                    {"name":"brandmind","endpoint":"/api/mcp","protocol":"2025-06-18","transport":"streamable-http","status":"ready"}
                """.trimIndent()
                else -> 404 to "{}"
            }
        }
    )

    private val healthyJson = """
        {
          "status": "ok",
          "service": "brandmind",
          "environment": "production",
          "commit": "d517fd221e",
          "checks": {"schema":{"ok":true},"brands":{"ok":true},"content":{"ok":true},"socialAccounts":{"ok":true},"learning":{"ok":true},"analytics":{"ok":true},"operationalEvents":{"ok":true}},
          "workers": [{"key":"publishing-processor","ok":true,"status":"ok","lastDurationMs":950}],
          "incidents": {"open": 0, "critical": 0, "error": 0, "warning": 0},
          "responseTimeMs": 420
        }
    """.trimIndent()

    private val hardenedMinimalDegradedJson = """
        {
          "status": "degraded",
          "service": "brandmind",
          "environment": "production",
          "commit": "0e58eee691a5a53240f0e3067173b609d8c0c1c4",
          "checkedAt": "2026-12-22T09:30:00.000Z"
        }
    """.trimIndent()

    @Test
    fun `application resources expose ARSTARCOM branding and official logo drawables`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("ARSTARCOM", context.getString(R.string.app_name))
        assertEquals("https://arstarcom.vercel.app", BuildConfig.ARSTARCOM_BASE_URL)
        assertNotEquals(0, R.drawable.arstarcom_logo)
        assertNotEquals(0, R.drawable.arstarcom_official_icon)
    }

    @Test
    fun `shell navigation switches primary tabs, filters 65-route directory, and syncs dynamic brand URLs`() {
        val viewModel = ArstarcomShellViewModel(
            backendClient = fakeClient(),
            baseUrl = "https://arstarcom.vercel.app",
            autoRefreshHealth = false
        )

        composeTestRule.setContent {
            ArstarcomTheme {
                ArstarcomShellApp(
                    viewModel = viewModel,
                    webContent = { state, mod ->
                        Box(modifier = mod.testTag("test_web_surface")) {
                            Text(text = state.currentUrl)
                        }
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("https://arstarcom.vercel.app/dashboard").assertIsDisplayed()
        composeTestRule.onNodeWithTag("workspace_bottom_nav").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_create").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("https://arstarcom.vercel.app/dashboard/create").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_engage").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("https://arstarcom.vercel.app/dashboard/crm/inbox").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_tab_more").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("modules_launcher_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("modules_search_input").performTextInput("whatsapp")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("module_tile_crm_whatsapp_inbox")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()

        assertEquals(ArstarcomDestination.CRM_WHATSAPP_INBOX, viewModel.uiState.value.activeDestination)
        assertEquals("https://arstarcom.vercel.app/dashboard/crm/whatsapp/inbox", viewModel.uiState.value.currentUrl)
        assertEquals("", viewModel.uiState.value.moduleSearchQuery)

        viewModel.onWebUrlChanged("https://arstarcom.vercel.app/dashboard/brands/brand-9/brain-setup", true)
        composeTestRule.waitForIdle()
        assertEquals(ArstarcomDestination.BRANDS, viewModel.uiState.value.activeDestination)
        assertEquals("Brand Brain Setup", viewModel.uiState.value.pageTitle)
    }

    @Test
    fun `auth and onboarding routes hide workspace navigation while immersive studio keeps directory shortcut`() {
        val viewModel = ArstarcomShellViewModel(
            backendClient = fakeClient(),
            baseUrl = "https://arstarcom.vercel.app",
            autoRefreshHealth = false
        )

        composeTestRule.setContent {
            ArstarcomTheme {
                ArstarcomShellApp(
                    viewModel = viewModel,
                    webContent = { _, mod -> Box(modifier = mod) }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("workspace_bottom_nav").assertIsDisplayed()
        composeTestRule.onNodeWithTag("top_bar_directory_button").assertDoesNotExist()

        // Server redirects user to onboarding: native nav bars must hide so onboarding cannot be bypassed
        viewModel.onWebUrlChanged("https://arstarcom.vercel.app/dashboard/onboarding", false)
        composeTestRule.waitForIdle()
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, viewModel.uiState.value.chromeMode)
        composeTestRule.onNodeWithTag("workspace_bottom_nav").assertDoesNotExist()
        composeTestRule.onNodeWithTag("top_bar_directory_button").assertDoesNotExist()

        // Login route also hides workspace navigation
        viewModel.onWebUrlChanged("https://arstarcom.vercel.app/login", false)
        composeTestRule.waitForIdle()
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, viewModel.uiState.value.chromeMode)
        composeTestRule.onNodeWithTag("workspace_bottom_nav").assertDoesNotExist()

        // Immersive Design Studio hides bottom bar for full canvas space but keeps top-bar directory button
        viewModel.onWebUrlChanged("https://arstarcom.vercel.app/dashboard/design-studio", true)
        composeTestRule.waitForIdle()
        assertEquals(ShellChromeMode.IMMERSIVE_STUDIO, viewModel.uiState.value.chromeMode)
        composeTestRule.onNodeWithTag("workspace_bottom_nav").assertDoesNotExist()
        composeTestRule.onNodeWithTag("top_bar_directory_button").assertIsDisplayed()
    }

    @Test
    fun `shared media requires explicit user consent before attachment and supports discard`() {
        val viewModel = ArstarcomShellViewModel(
            backendClient = fakeClient(),
            baseUrl = "https://arstarcom.vercel.app",
            autoRefreshHealth = false
        )

        composeTestRule.setContent {
            ArstarcomTheme {
                ArstarcomShellApp(
                    viewModel = viewModel,
                    webContent = { _, mod -> Box(modifier = mod) }
                )
            }
        }
        composeTestRule.waitForIdle()

        val photoUri = Uri.parse("content://media/external/images/media/42")
        viewModel.stageSharedMedia(listOf(photoUri))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("shared_media_consent_banner").assertIsDisplayed()
        // Must NEVER consume before user explicitly approves
        assertNull(viewModel.consumeApprovedSharedMedia())
        assertFalse(viewModel.uiState.value.sharedMediaConsentGranted)

        // Tap Approve -> now consumable exactly once
        composeTestRule.onNodeWithTag("approve_shared_media_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(viewModel.uiState.value.sharedMediaConsentGranted)

        val approved = viewModel.consumeApprovedSharedMedia()
        assertEquals(listOf(photoUri), approved)
        assertNull(viewModel.consumeApprovedSharedMedia())
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shared_media_consent_banner").assertDoesNotExist()

        // Stage again and verify Discard removes everything cleanly
        viewModel.stageSharedMedia(listOf(photoUri))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("discard_shared_media_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(viewModel.uiState.value.stagedSharedMediaUris.isEmpty())
        composeTestRule.onNodeWithTag("shared_media_consent_banner").assertDoesNotExist()
    }

    @Test
    fun `openVerifiedAppLink accepts exact trusted origin and blocks untrusted origins`() {
        val viewModel = ArstarcomShellViewModel(
            backendClient = fakeClient(),
            baseUrl = "https://arstarcom.vercel.app",
            autoRefreshHealth = false
        )

        assertFalse(viewModel.openVerifiedAppLink("https://evil.example.com/auth/confirm?token=1"))
        assertEquals("https://arstarcom.vercel.app/dashboard", viewModel.uiState.value.currentUrl)

        assertTrue(viewModel.openVerifiedAppLink("https://arstarcom.vercel.app/auth/confirm?token=abc"))
        assertEquals("https://arstarcom.vercel.app/auth/confirm?token=abc", viewModel.uiState.value.currentUrl)
        assertEquals(ShellChromeMode.AUTH_OR_ONBOARDING, viewModel.uiState.value.chromeMode)
    }

    @Test
    fun `hardened degraded health payload shows degraded warning and unavailable diagnostics notice`() {
        val viewModel = ArstarcomShellViewModel(
            backendClient = fakeClient(hardenedMinimalDegradedJson),
            baseUrl = "https://arstarcom.vercel.app",
            autoRefreshHealth = true
        )

        composeTestRule.setContent {
            ArstarcomTheme {
                ArstarcomShellApp(
                    viewModel = viewModel,
                    webContent = { _, mod -> Box(modifier = mod) }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("top_bar_status_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("production_status_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("health_degraded_warning_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("health_diagnostics_unavailable_card").assertIsDisplayed()
    }

    @Test
    fun `offline error state displays recovery overlay and retry clears error`() {
        val viewModel = ArstarcomShellViewModel(
            backendClient = fakeClient(),
            baseUrl = "https://arstarcom.vercel.app",
            autoRefreshHealth = false
        )

        composeTestRule.setContent {
            ArstarcomTheme {
                ArstarcomShellApp(
                    viewModel = viewModel,
                    webContent = { _, mod -> Box(modifier = mod) }
                )
            }
        }
        composeTestRule.waitForIdle()

        viewModel.onWebError("ERR_INTERNET_DISCONNECTED")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("offline_recovery_overlay").assertIsDisplayed()

        composeTestRule.onNodeWithTag("offline_retry_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("offline_recovery_overlay").assertDoesNotExist()
    }
}
