package com.example.config

import com.example.BuildConfig
import java.net.URI
import java.net.URLEncoder

enum class ArstarcomDestination(
    val id: String,
    val label: String,
    val shortLabel: String,
    val path: String,
    val isPrimaryTab: Boolean,
    val category: ModuleCategory
) {
    HOME("home", "Workspace Home", "Home", "/dashboard", true, ModuleCategory.CORE),
    CREATE("create", "Create Studio", "Create", "/dashboard/create", true, ModuleCategory.CORE),
    CALENDAR("calendar", "Calendar & Queue", "Calendar", "/dashboard/calendar", true, ModuleCategory.CORE),
    BRANDS("brands", "Brands & Brain", "Brands", "/dashboard/brands", true, ModuleCategory.CORE),
    CONTENT("content", "Content Library", "Library", "/dashboard/content", false, ModuleCategory.CREATION),
    DESIGN_STUDIO("design_studio", "Design Studio", "Design", "/dashboard/design-studio", false, ModuleCategory.CREATION),
    IDEAS("ideas", "Idea Bank", "Ideas", "/dashboard/ideas", false, ModuleCategory.CREATION),
    SOCIAL_ACCOUNTS("social_accounts", "Social Channels", "Channels", "/dashboard/social-accounts", false, ModuleCategory.CHANNELS),
    CRM("crm", "CRM & Leads", "CRM", "/dashboard/crm", false, ModuleCategory.GROWTH),
    ANALYTICS("analytics", "Analytics", "Analytics", "/dashboard/analytics", false, ModuleCategory.GROWTH),
    INTEGRATIONS("integrations", "Integrations & MCP", "MCP", "/dashboard/integrations", false, ModuleCategory.PLATFORM),
    SETTINGS("settings", "Settings & Plans", "Settings", "/dashboard/settings", false, ModuleCategory.PLATFORM),
    ADMIN("admin", "Admin Console", "Admin", "/admin", false, ModuleCategory.PLATFORM),
    LOGIN("login", "Sign In", "Sign In", "/login", false, ModuleCategory.AUTH),
    PHONE_AUTH("phone_auth", "Phone Sign-In", "Phone", "/auth/phone", false, ModuleCategory.AUTH);

    fun fullUrl(baseUrl: String = ArstarcomConfig.baseUrl): String {
        val normalizedBase = baseUrl.trimEnd('/')
        return "$normalizedBase$path"
    }
}

enum class ModuleCategory(val title: String) {
    CORE("Workspace"),
    CREATION("Studio & Assets"),
    CHANNELS("Publishing & Channels"),
    GROWTH("CRM & Analytics"),
    PLATFORM("Integrations & Workspace"),
    AUTH("Account")
}

sealed interface UrlHandlingDecision {
    data object LoadInWebView : UrlHandlingDecision
    data class OpenGoogleAuthCustomTab(val url: String) : UrlHandlingDecision
    data class OpenCustomTab(val url: String) : UrlHandlingDecision
    data class OpenSystemIntent(val url: String) : UrlHandlingDecision
    data class Block(val reason: String) : UrlHandlingDecision
}

object ArstarcomConfig {
    const val DEFAULT_PRODUCTION_URL = "https://arstarcom.vercel.app"

    val baseUrl: String
        get() = BuildConfig.ARSTARCOM_BASE_URL
            .trim()
            .trimEnd('/')
            .ifBlank { DEFAULT_PRODUCTION_URL }

    val primaryTabs: List<ArstarcomDestination> =
        ArstarcomDestination.entries.filter { it.isPrimaryTab }

    val drawerModules: List<ArstarcomDestination> =
        ArstarcomDestination.entries.filter { !it.isPrimaryTab }

    private val googleOAuthHosts = setOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "oauth2.googleapis.com"
    )

    private val inAppAuthAndConnectorSuffixes = listOf(
        "supabase.co",
        "facebook.com",
        "instagram.com",
        "linkedin.com",
        "twitter.com",
        "x.com",
        "tiktok.com",
        "tiktokapis.com",
        "pinterest.com",
        "bsky.social",
        "bsky.app",
        "threads.net",
        "canva.com",
        "login.microsoftonline.com"
    )

    fun classifyUrl(rawUrl: String, configuredBaseUrl: String = baseUrl): UrlHandlingDecision {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return UrlHandlingDecision.Block("Empty URL")

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return UrlHandlingDecision.Block("Malformed URL")

        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "mailto" || scheme == "tel") {
            return UrlHandlingDecision.OpenSystemIntent(trimmed)
        }
        if (scheme != "https" && scheme != "http") {
            return UrlHandlingDecision.Block("Blocked unsupported scheme: $scheme")
        }

        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) return UrlHandlingDecision.Block("Missing host")

        val baseHost = runCatching { URI(configuredBaseUrl).host?.lowercase().orEmpty() }
            .getOrDefault("arstarcom.vercel.app")

        if (host == baseHost) {
            return UrlHandlingDecision.LoadInWebView
        }

        if (host in googleOAuthHosts) {
            return UrlHandlingDecision.OpenGoogleAuthCustomTab(trimmed)
        }

        if (inAppAuthAndConnectorSuffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }) {
            return UrlHandlingDecision.LoadInWebView
        }

        return UrlHandlingDecision.OpenCustomTab(trimmed)
    }

    fun matchDestination(rawUrl: String): ArstarcomDestination? {
        val path = runCatching { URI(rawUrl).path.orEmpty() }.getOrDefault("")
            .trimEnd('/')
            .ifEmpty { "/" }

        // Longest-prefix match so /dashboard/create beats /dashboard
        return ArstarcomDestination.entries
            .sortedByDescending { it.path.length }
            .firstOrNull { dest ->
                path == dest.path || path.startsWith("${dest.path}/")
            }
    }

    fun buildSharedCreateUrl(sharedText: String, configuredBaseUrl: String = baseUrl): String {
        val encoded = URLEncoder.encode(sharedText.trim().take(2000), Charsets.UTF_8.name())
        return "${configuredBaseUrl.trimEnd('/')}/dashboard/create?shared=$encoded"
    }
}
