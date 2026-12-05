package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.example.config.ArstarcomDestination
import com.example.network.ArstarcomBackendClient
import com.example.network.HttpGetFetcher
import com.example.ui.ArstarcomShellApp
import com.example.ui.ArstarcomShellViewModel
import com.example.ui.theme.ArstarcomTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    private fun fakeClient(): ArstarcomBackendClient = ArstarcomBackendClient(
        baseUrl = "https://arstarcom.vercel.app",
        fetcher = HttpGetFetcher { url ->
            when {
                url.endsWith("/api/health") -> 200 to """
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
                url.endsWith("/api/mcp/health") -> 200 to """
                    {"name":"brandmind","endpoint":"/api/mcp","protocol":"2025-06-18","transport":"streamable-http","status":"ready"}
                """.trimIndent()
                else -> 404 to "{}"
            }
        }
    )

    @Test
    fun `application resources expose ARSTARCOM branding and official logo drawables`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("ARSTARCOM", context.getString(R.string.app_name))
        assertEquals("https://arstarcom.vercel.app", BuildConfig.ARSTARCOM_BASE_URL)
        assertNotEquals(0, R.drawable.arstarcom_logo)
        assertNotEquals(0, R.drawable.arstarcom_official_icon)
    }

    @Test
    fun `shell navigation switches tabs, opens verified modules sheet, and displays live status`() {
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

        // Default landing route is live /dashboard
        composeTestRule.onNodeWithText("https://arstarcom.vercel.app/dashboard").assertIsDisplayed()

        // Tap Create primary tab
        composeTestRule.onNodeWithTag("nav_tab_create").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("https://arstarcom.vercel.app/dashboard/create").assertIsDisplayed()

        // Open More modules launcher and select CRM & Leads
        composeTestRule.onNodeWithTag("nav_tab_more").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("modules_launcher_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("modules_grid").performScrollToNode(hasTestTag("module_tile_crm"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("module_tile_crm").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        assertEquals(ArstarcomDestination.CRM, viewModel.uiState.value.activeDestination)
        assertEquals("https://arstarcom.vercel.app/dashboard/crm", viewModel.uiState.value.currentUrl)
        composeTestRule.onNodeWithText("https://arstarcom.vercel.app/dashboard/crm").assertIsDisplayed()

        // Open Live Production Status sheet
        composeTestRule.onNodeWithTag("top_bar_status_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("production_status_sheet").assertIsDisplayed()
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
