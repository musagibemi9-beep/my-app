package com.example.config

import com.example.BuildConfig
import java.net.URI
import java.net.URLEncoder

enum class ShellChromeMode {
    WORKSPACE,
    AUTH_OR_ONBOARDING,
    IMMERSIVE_STUDIO
}

enum class ModuleCategory(val title: String) {
    CORE_AND_CHANNELS("Core & Channels"),
    CREATIVE_STUDIOS("Creative Studios"),
    BRAND_AND_CUSTOMERS("Brand & Customers"),
    PUBLISHING_AND_INSIGHTS("Publishing & Insights"),
    INTELLIGENCE_AND_ACCESS("Intelligence & Access"),
    ACCOUNT_AND_PUBLIC("Account & Public")
}

enum class ArstarcomDestination(
    val id: String,
    val label: String,
    val shortLabel: String,
    val path: String,
    val isPrimaryTab: Boolean,
    val category: ModuleCategory,
    val keywords: String = "",
    val showInDirectory: Boolean = true
) {
    // Primary 4 bottom-bar / rail destinations (mirroring ARSTARCOM mainNavigation)
    HOME("home", "Workspace Home", "Home", "/dashboard", true, ModuleCategory.CORE_AND_CHANNELS, "dashboard overview start", false),
    CREATE("create", "Create Studio", "Create", "/dashboard/create", true, ModuleCategory.CREATIVE_STUDIOS, "compose post draft editor", false),
    PUBLISH("publish", "Publish & Calendar", "Publish", "/dashboard/calendar", true, ModuleCategory.PUBLISHING_AND_INSIGHTS, "schedule queue calendar", false),
    ENGAGE("engage", "Engage Inbox", "Engage", "/dashboard/crm/inbox", true, ModuleCategory.BRAND_AND_CUSTOMERS, "messages dm inbox replies", false),

    // Core & Channels
    CHANNELS("channels", "Social Channels", "Channels", "/dashboard/social-accounts", false, ModuleCategory.CORE_AND_CHANNELS, "social accounts connect oauth instagram facebook tiktok x youtube"),
    ANALYZE("analyze", "Analytics", "Analyze", "/dashboard/analytics", false, ModuleCategory.CORE_AND_CHANNELS, "insights metrics reach performance"),
    ALL_TOOLS("all_tools", "All Tools", "All Tools", "/dashboard/tools", false, ModuleCategory.CORE_AND_CHANNELS, "directory utilities hub"),
    LINKEDIN_PAGES("linkedin_pages", "LinkedIn Pages", "LinkedIn", "/dashboard/linkedin-pages", false, ModuleCategory.CORE_AND_CHANNELS, "linkedin company organization pages"),

    // Creative Studios
    CONTENT_STUDIO("content_studio", "Content Studio", "Studio", "/dashboard/content-studio", false, ModuleCategory.CREATIVE_STUDIOS, "campaigns studio composer"),
    PLAN_STUDIO("plan_studio", "Plan Studio", "Plan Studio", "/ideation-studio", false, ModuleCategory.CREATIVE_STUDIOS, "ideation canvas planning strategy"),
    DESIGN_STUDIO("design_studio", "Design Studio", "Design", "/dashboard/design-studio", false, ModuleCategory.CREATIVE_STUDIOS, "graphics cutout pdf canvas editor"),
    CONTENT_LIBRARY("content_library", "Content Library", "Library", "/dashboard/content", false, ModuleCategory.CREATIVE_STUDIOS, "posts drafts media assets"),
    IDEA_BANK("idea_bank", "Idea Bank", "Ideas", "/dashboard/ideas", false, ModuleCategory.CREATIVE_STUDIOS, "concepts hooks brainstorm"),

    // Brand & Customers
    BRANDS("brands", "Brands & Brain", "Brands", "/dashboard/brands", false, ModuleCategory.BRAND_AND_CUSTOMERS, "brand brain profile identity knowledge"),
    BRAND_INTELLIGENCE("brand_intelligence", "Brand Intelligence", "Intelligence", "/dashboard/intelligence", false, ModuleCategory.BRAND_AND_CUSTOMERS, "website social intelligence analysis"),
    CRM("crm", "CRM Pipeline", "CRM", "/dashboard/crm", false, ModuleCategory.BRAND_AND_CUSTOMERS, "leads contacts deals outcomes followups"),
    CRM_INSTAGRAM("crm_instagram", "Instagram CRM", "IG Inbox", "/dashboard/crm/instagram", false, ModuleCategory.BRAND_AND_CUSTOMERS, "instagram dm comments"),
    CRM_MESSENGER("crm_messenger", "Messenger CRM", "Messenger", "/dashboard/crm/messenger", false, ModuleCategory.BRAND_AND_CUSTOMERS, "facebook messenger chat"),
    CRM_WHATSAPP("crm_whatsapp", "WhatsApp CRM", "WhatsApp", "/dashboard/crm/whatsapp", false, ModuleCategory.BRAND_AND_CUSTOMERS, "whatsapp business setup connector"),
    CRM_WHATSAPP_INBOX("crm_whatsapp_inbox", "WhatsApp Inbox", "WA Inbox", "/dashboard/crm/whatsapp/inbox", false, ModuleCategory.BRAND_AND_CUSTOMERS, "whatsapp messages conversations"),
    COMMUNITY("community", "Community", "Community", "/dashboard/community", false, ModuleCategory.BRAND_AND_CUSTOMERS, "audience engagement comments"),

    // Publishing & Insights
    SOCIAL_HISTORY("social_history", "Social History", "History", "/dashboard/social-history", false, ModuleCategory.PUBLISHING_AND_INSIGHTS, "post archive published history"),
    PUBLISHING_RECOVERY("publishing_recovery", "Publishing Recovery", "Recovery", "/dashboard/publishing/recovery", false, ModuleCategory.PUBLISHING_AND_INSIGHTS, "uncertain failed retry resolve"),
    PUBLISHING_VISIBILITY("publishing_visibility", "Visibility Checks", "Visibility", "/dashboard/publishing/visibility", false, ModuleCategory.PUBLISHING_AND_INSIGHTS, "verify live visibility"),
    PUBLISHING_CERTIFICATION("publishing_certification", "Provider Certification", "Certify", "/dashboard/publishing/certification", false, ModuleCategory.PUBLISHING_AND_INSIGHTS, "media readiness provider contract"),
    YOUTUBE_ANALYTICS("youtube_analytics", "YouTube Analytics", "YouTube", "/dashboard/analytics/youtube", false, ModuleCategory.PUBLISHING_AND_INSIGHTS, "video channel stats"),
    GROWTH("growth", "Growth Hub", "Growth", "/dashboard/growth", false, ModuleCategory.PUBLISHING_AND_INSIGHTS, "attribution campaigns funnel"),

    // Intelligence & Access
    AI_AGENTS("ai_agents", "AI Agents", "AI Agents", "/dashboard/agents", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "assistant automation copilot brandmind"),
    PLANS("plans", "Usage & Plans", "Plans", "/dashboard/plans", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "billing subscription storage quotas upgrades"),
    INTEGRATIONS("integrations", "Integrations & MCP", "MCP", "/dashboard/integrations", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "canva drive onedrive mcp oauth api"),
    SETTINGS("settings", "Settings", "Settings", "/dashboard/settings", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "workspace preferences profile"),
    AUTO_REPLIES("auto_replies", "Auto-Replies", "Replies", "/dashboard/settings/replies", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "automated replies rules inbox"),
    DEVELOPER_SETTINGS("developer_settings", "Developer Settings", "Developer", "/dashboard/settings?view=developer", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "api keys webhooks mcp developer"),
    ADMIN("admin", "Admin Console", "Admin", "/admin", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "admin audit backups support research"),
    ONBOARDING("onboarding", "Onboarding", "Onboard", "/dashboard/onboarding", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "setup wizard checklist"),
    PILOT_DEMOS("pilot_demos", "Pilot Demos", "Pilots", "/dashboard/pilot-demos", false, ModuleCategory.INTELLIGENCE_AND_ACCESS, "customer pilot demos"),

    // Account & Public
    LOGIN("login", "Sign In", "Sign In", "/login", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "auth login email password"),
    SIGNUP("signup", "Create Account", "Sign Up", "/signup", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "register new account"),
    PHONE_AUTH("phone_auth", "Phone Sign-In", "Phone", "/auth/phone", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "sms otp phone login"),
    MFA_VERIFY("mfa_verify", "MFA Verification", "MFA", "/auth/verify", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "authenticator 2fa totp"),
    PUBLIC_INTEGRATIONS("public_integrations", "API & Connectors", "API Docs", "/integrations", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "public connectors openapi"),
    FEATURES("features", "Platform Features", "Features", "/features", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "product overview"),
    WORKFLOWS("workflows", "Workflows", "Workflows", "/workflows", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "automation playbooks"),
    PUBLIC_IDEAS("public_ideas", "Public Ideas", "Web Ideas", "/ideas", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "content ideas gallery"),
    SUPPORT("support", "Support Center", "Support", "/support", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "help tickets contact"),
    PRIVACY_POLICY("privacy_policy", "Privacy Policy", "Privacy", "/privacy-policy", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "legal data privacy"),
    TERMS("terms", "Terms of Service", "Terms", "/terms", false, ModuleCategory.ACCOUNT_AND_PUBLIC, "legal terms conditions");

    fun fullUrl(baseUrl: String = ArstarcomConfig.baseUrl): String {
        val normalizedBase = baseUrl.trimEnd('/')
        return "$normalizedBase$path"
    }
}

data class ResolvedRouteContext(
    val destination: ArstarcomDestination,
    val title: String,
    val chromeMode: ShellChromeMode
)

data class ModuleDirectorySection(
    val category: ModuleCategory,
    val items: List<ArstarcomDestination>
)

sealed interface UrlHandlingDecision {
    data object LoadInWebView : UrlHandlingDecision
    data class OpenSystemBrowserAuth(val url: String, val providerLabel: String) : UrlHandlingDecision
    data class OpenCustomTab(val url: String) : UrlHandlingDecision
    data class OpenSystemIntent(val url: String) : UrlHandlingDecision
    data class Block(val reason: String) : UrlHandlingDecision
}

object ArstarcomConfig {
    const val DEFAULT_PRODUCTION_URL = "https://arstarcom.vercel.app"
    const val GITHUB_REPO_SLUG = "musagibemi9-beep/social-media-brandmind"
    const val GITHUB_SYNC_COMMIT = "d517fd221ee69682899562af6f31325ee7fad686"
    const val SYNCED_GITHUB_PAGE_COUNT = 65

    val baseUrl: String
        get() = BuildConfig.ARSTARCOM_BASE_URL
            .trim()
            .trimEnd('/')
            .ifBlank { DEFAULT_PRODUCTION_URL }

    val primaryTabs: List<ArstarcomDestination> =
        ArstarcomDestination.entries.filter { it.isPrimaryTab }

    val drawerModules: List<ArstarcomDestination> =
        ArstarcomDestination.entries.filter { it.showInDirectory }

    fun groupedDirectoryModules(query: String = ""): List<ModuleDirectorySection> {
        val needle = query.trim().lowercase()
        val filtered = if (needle.isEmpty()) {
            drawerModules
        } else {
            ArstarcomDestination.entries.filter { dest ->
                dest.label.lowercase().contains(needle) ||
                    dest.shortLabel.lowercase().contains(needle) ||
                    dest.path.lowercase().contains(needle) ||
                    dest.category.title.lowercase().contains(needle) ||
                    dest.keywords.lowercase().contains(needle)
            }
        }
        return ModuleCategory.entries.mapNotNull { cat ->
            val items = filtered.filter { it.category == cat }
            if (items.isEmpty()) null else ModuleDirectorySection(cat, items)
        }
    }

    // Identity providers that prohibit embedded WebViews and must use system browser auth (Custom Tabs)
    private val systemBrowserOAuthHosts: Map<String, String> = mapOf(
        "accounts.google.com" to "Google",
        "accounts.youtube.com" to "Google",
        "oauth2.googleapis.com" to "Google",
        "appleid.apple.com" to "Apple"
    )

    // Explicit allowlist of trusted HTTPS connector domains allowed inside in-app OAuth/picker WebViews & popups
    private val trustedConnectorSuffixes = listOf(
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
        "login.microsoftonline.com",
        "onedrive.live.com",
        "live.com"
    )

    private fun effectivePort(uri: URI): Int {
        if (uri.port != -1) return uri.port
        return when (uri.scheme?.lowercase()) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
    }

    /**
     * Strict exact-origin verification used for the native export bridge and verified Android App Links.
     * Requires HTTPS (unless configuredBaseUrl itself explicitly uses another scheme), exact host, and exact port.
     */
    fun isExactTrustedAppOrigin(rawUrl: String?, configuredBaseUrl: String = baseUrl): Boolean {
        val candidate = rawUrl?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        val targetUri = runCatching { URI(candidate) }.getOrNull() ?: return false
        val baseUri = runCatching { URI(configuredBaseUrl.trim()) }.getOrNull() ?: return false

        val targetScheme = targetUri.scheme?.lowercase().orEmpty()
        val baseScheme = baseUri.scheme?.lowercase().orEmpty()
        if (targetScheme != "https" || baseScheme != "https") return false

        val targetHost = targetUri.host?.lowercase().orEmpty()
        val baseHost = baseUri.host?.lowercase().orEmpty()
        if (targetHost.isEmpty() || targetHost != baseHost) return false

        return effectivePort(targetUri) == effectivePort(baseUri)
    }

    /**
     * Returns true ONLY if the popup URL uses HTTPS and belongs to the exact ARSTARCOM origin
     * or an explicitly allowlisted connector domain (and is NOT a WebView-prohibiting provider).
     */
    fun isTrustedPopupOrigin(rawUrl: String?, configuredBaseUrl: String = baseUrl): Boolean {
        val candidate = rawUrl?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() != "https") return false

        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) return false
        if (host in systemBrowserOAuthHosts) return false
        if (isExactTrustedAppOrigin(candidate, configuredBaseUrl)) return true

        return trustedConnectorSuffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }
    }

    /**
     * Validates incoming Android App Link intents (ACTION_VIEW) before loading them into the live WebView.
     */
    fun isAllowedAppLink(rawUrl: String?, configuredBaseUrl: String = baseUrl): Boolean {
        return isExactTrustedAppOrigin(rawUrl, configuredBaseUrl)
    }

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

        if (isExactTrustedAppOrigin(trimmed, configuredBaseUrl)) {
            return UrlHandlingDecision.LoadInWebView
        }

        systemBrowserOAuthHosts[host]?.let { provider ->
            return UrlHandlingDecision.OpenSystemBrowserAuth(trimmed, provider)
        }

        if (scheme == "https" && trustedConnectorSuffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }) {
            return UrlHandlingDecision.LoadInWebView
        }

        return UrlHandlingDecision.OpenCustomTab(trimmed)
    }

    fun chromeModeForPath(path: String): ShellChromeMode {
        val clean = path.trimEnd('/').ifEmpty { "/" }
        return when {
            clean == "/login" ||
                clean == "/signup" ||
                clean.startsWith("/auth/") ||
                clean == "/dashboard/onboarding" ||
                clean.startsWith("/dashboard/onboarding/") -> ShellChromeMode.AUTH_OR_ONBOARDING

            clean == "/dashboard/design-studio" ||
                clean.startsWith("/dashboard/design-studio/") ||
                clean == "/ideation-studio" ||
                clean.startsWith("/ideation-studio/") ||
                clean == "/plan-studio" ||
                clean.startsWith("/plan-studio/") -> ShellChromeMode.IMMERSIVE_STUDIO

            else -> ShellChromeMode.WORKSPACE
        }
    }

    private val brandSubRouteRegex = Regex("^/dashboard/brands/[^/]+(?:/(.+))?$")
    private val crmContactRegex = Regex("^/dashboard/crm/contacts/[^/]+$")
    private val brandKitRegex = Regex("^/kit/[^/]+$")
    private val shortLinkRegex = Regex("^/l/[^/]+$")

    /**
     * Resolves any of the 65 synced GitHub App Router URLs—including dynamic brand-scoped routes,
     * CRM contact details, auth/onboarding flows, and public alias routes—into its parent destination,
     * title, and appropriate Android shell chrome mode.
     */
    fun resolveUrlContext(rawUrl: String): ResolvedRouteContext? {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        val path = uri.path.orEmpty().trimEnd('/').ifEmpty { "/" }
        val query = uri.query.orEmpty()
        val chromeMode = chromeModeForPath(path)

        if (path == "/dashboard/settings" && query.contains("view=developer")) {
            return ResolvedRouteContext(
                destination = ArstarcomDestination.DEVELOPER_SETTINGS,
                title = ArstarcomDestination.DEVELOPER_SETTINGS.label,
                chromeMode = chromeMode
            )
        }

        brandSubRouteRegex.matchEntire(path)?.let { match ->
            val sub = match.groupValues[1]
            val (dest, label) = when {
                sub.isEmpty() -> ArstarcomDestination.BRANDS to "Brand Overview"
                sub == "brain-setup" -> ArstarcomDestination.BRANDS to "Brand Brain Setup"
                sub == "brand-status" -> ArstarcomDestination.BRANDS to "Brand Status"
                sub == "content-studio" -> ArstarcomDestination.CREATE to "Brand Content Studio"
                sub == "identity" -> ArstarcomDestination.BRANDS to "Brand Identity"
                sub == "intelligence/generate" -> ArstarcomDestination.BRAND_INTELLIGENCE to "Generate Intelligence"
                sub == "intelligence" -> ArstarcomDestination.BRAND_INTELLIGENCE to "Brand Intelligence"
                sub == "knowledge" -> ArstarcomDestination.BRANDS to "Brand Knowledge"
                sub == "profile" -> ArstarcomDestination.BRANDS to "Brand Profile"
                sub == "social-accounts" -> ArstarcomDestination.CHANNELS to "Brand Channels"
                else -> ArstarcomDestination.BRANDS to "Brand Workspace"
            }
            return ResolvedRouteContext(dest, label, chromeMode)
        }

        if (crmContactRegex.matches(path)) {
            return ResolvedRouteContext(ArstarcomDestination.CRM, "CRM Contact", chromeMode)
        }
        if (brandKitRegex.matches(path)) {
            return ResolvedRouteContext(ArstarcomDestination.BRANDS, "Brand Media Kit", chromeMode)
        }
        if (shortLinkRegex.matches(path)) {
            return ResolvedRouteContext(ArstarcomDestination.HOME, "Smart Link", chromeMode)
        }
        when (path) {
            "/" -> return ResolvedRouteContext(ArstarcomDestination.HOME, "ARSTARCOM", chromeMode)
            "/plan-studio" -> return ResolvedRouteContext(ArstarcomDestination.PLAN_STUDIO, "Plan Studio", chromeMode)
            "/privacy" -> return ResolvedRouteContext(ArstarcomDestination.PRIVACY_POLICY, "Privacy Policy", chromeMode)
            "/terms-of-service" -> return ResolvedRouteContext(ArstarcomDestination.TERMS, "Terms of Service", chromeMode)
            "/auth/continue" -> return ResolvedRouteContext(ArstarcomDestination.LOGIN, "Continue Sign-In", chromeMode)
            "/auth/confirm" -> return ResolvedRouteContext(ArstarcomDestination.LOGIN, "Confirm Account", chromeMode)
            "/auth/callback" -> return ResolvedRouteContext(ArstarcomDestination.LOGIN, "Signing In", chromeMode)
            "/auth/error" -> return ResolvedRouteContext(ArstarcomDestination.LOGIN, "Authentication Error", chromeMode)
        }

        val exactOrPrefix = ArstarcomDestination.entries
            .filter { !it.path.contains("?") }
            .sortedByDescending { it.path.length }
            .firstOrNull { dest ->
                path == dest.path || path.startsWith("${dest.path}/")
            } ?: return null

        return ResolvedRouteContext(exactOrPrefix, exactOrPrefix.label, chromeMode)
    }

    fun matchDestination(rawUrl: String): ArstarcomDestination? =
        resolveUrlContext(rawUrl)?.destination

    fun buildSharedCreateUrl(sharedText: String, configuredBaseUrl: String = baseUrl): String {
        val encoded = URLEncoder.encode(sharedText.trim().take(2000), Charsets.UTF_8.name())
        return "${configuredBaseUrl.trimEnd('/')}/dashboard/create?shared=$encoded"
    }
}
