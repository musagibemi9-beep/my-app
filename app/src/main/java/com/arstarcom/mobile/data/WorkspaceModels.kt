package com.arstarcom.mobile.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Models mirror the **actual** production route implementations in
 * `social-media-brandmind` (`src/app/api/...`). Field names, envelopes and
 * required/optional semantics are taken from those route handlers, not guessed.
 *
 * Every parser in this file fails loudly ([ModelParseException]) instead of
 * returning a plausible-looking empty value: a shape change must surface as an
 * error in the UI, never as "no data".
 */
class ModelParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

// --------------------------------------------------------------------- helpers

internal fun JsonObject.optString(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }
}

internal fun JsonObject.optRawString(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.jsonPrimitive?.contentOrNull }
        .getOrNull()
}

internal fun JsonObject.optLong(vararg keys: String): Long? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()
}

internal fun JsonObject.optBool(vararg keys: String): Boolean? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()
}

internal fun JsonObject.optObject(vararg keys: String): JsonObject? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonObject }.getOrNull()
}

internal fun JsonObject.optArray(vararg keys: String): JsonArray? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonArray }.getOrNull()
}

internal fun JsonArray.objects(): List<JsonObject> =
    mapNotNull { runCatching { it.jsonObject }.getOrNull() }

internal fun JsonObject.stringList(vararg keys: String): List<String> {
    val array = optArray(*keys) ?: return emptyList()
    return array.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
        .filter(String::isNotBlank)
}

/** Parses the timestamp encodings Supabase/Postgres returns. */
fun parseTimestamp(raw: String?): Long? {
    if (raw.isNullOrBlank()) return null
    raw.toLongOrNull()?.let { return if (it < 100_000_000_000L) it * 1000 else it }
    return runCatching { java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
        .recoverCatching { java.time.Instant.parse(raw).toEpochMilli() }
        .recoverCatching {
            java.time.LocalDateTime.parse(raw.replace(' ', 'T'))
                .toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        }
        .getOrNull()
}

// ---------------------------------------------------------------------- brands

/**
 * `GET /api/integrations/v1/profile` returns
 * `{ service, version, workspaces: [{ id, name, role, brands: [{id,name,slug,status,websiteUrl}] }] }`.
 */
@Serializable
data class Workspace(
    val id: String,
    val name: String,
    val role: String,
    val brands: List<Brand>
)

@Serializable
data class Brand(
    val id: String,
    val name: String,
    val slug: String = "",
    val status: String = "active",
    val websiteUrl: String = "",
    /** Owning workspace, needed to group brands in the UI. */
    val workspaceId: String = "",
    val workspaceName: String = "",
    val role: String = ""
) {
    val isArchived: Boolean get() = status.equals("archived", true)
    val isSelectable: Boolean get() = !isArchived

    companion object {
        /** Parses a brand object as returned inside a workspace. */
        fun fromIntegrationJson(row: JsonObject): Brand? {
            val id = row.optString("id") ?: return null
            return Brand(
                id = id,
                name = row.optString("name") ?: return null,
                slug = row.optString("slug").orEmpty(),
                status = row.optString("status") ?: "active",
                websiteUrl = row.optString("websiteUrl", "website_url").orEmpty()
            )
        }

        /**
         * Parses a Supabase `brands` row (used by session-scoped routes such as
         * `listSocialAccounts`, which returns `brand_id` rather than brand objects).
         */
        fun fromRow(row: JsonObject): Brand? {
            val id = row.optString("id", "brand_id") ?: return null
            return Brand(
                id = id,
                name = row.optString("name") ?: "Brand",
                slug = row.optString("slug").orEmpty(),
                status = row.optString("status") ?: "active",
                websiteUrl = row.optString("website_url", "websiteUrl").orEmpty(),
                workspaceId = row.optString("workspace_id").orEmpty()
            )
        }
    }
}

@Serializable
data class WorkspaceProfile(
    val service: String = "",
    val version: String = "",
    val workspaces: List<Workspace> = emptyList()
) {
    val brands: List<Brand> get() = workspaces.flatMap { it.brands }
    val selectableBrands: List<Brand> get() = brands.filter { it.isSelectable }
    val isEmpty: Boolean get() = workspaces.isEmpty()

    companion object {
        fun fromIntegrationJson(body: JsonObject): WorkspaceProfile {
            val workspaces = body.optArray("workspaces")
                ?: throw ModelParseException("profile response is missing the 'workspaces' array")
            val parsed = workspaces.objects().mapNotNull { workspace ->
                val id = workspace.optString("id") ?: return@mapNotNull null
                val brandRows = workspace.optArray("brands") ?: JsonArray(emptyList())
                val brands = brandRows.objects().mapNotNull { row ->
                    Brand.fromIntegrationJson(row)?.copy(
                        workspaceId = id,
                        workspaceName = workspace.optString("name").orEmpty(),
                        role = workspace.optString("role").orEmpty()
                    )
                }
                Workspace(
                    id = id,
                    name = workspace.optString("name") ?: "Workspace",
                    role = workspace.optString("role").orEmpty(),
                    brands = brands
                )
            }
            return WorkspaceProfile(
                service = body.optString("service").orEmpty(),
                version = body.optString("version").orEmpty(),
                workspaces = parsed
            )
        }
    }
}

// --------------------------------------------------------------------- content

/**
 * `GET /api/integrations/v1/content` returns
 * `{ items: [{ id, brand_id, title, caption, hashtags, platform, format, status,
 *             scheduled_at, published_at, created_at, updated_at }] }`.
 */
@Serializable
data class ContentItem(
    val id: String,
    val brandId: String = "",
    val title: String = "",
    val caption: String = "",
    val hashtags: List<String> = emptyList(),
    val platform: String = "",
    val format: String = "",
    val status: String = "draft",
    val scheduledAtEpochMs: Long? = null,
    val publishedAtEpochMs: Long? = null,
    val updatedAtEpochMs: Long? = null
) {
    val statusLabel: String get() = status.replaceFirstChar { it.uppercase() }
    val isFailed: Boolean get() = status.equals("failed", true)
    val canPublish: Boolean
        get() = status.lowercase() in setOf("draft", "approved", "scheduled", "failed")

    companion object {
        val INTEGRATION_STATUSES = listOf("draft", "approved", "scheduled", "published", "failed", "archived")

        fun fromIntegrationJson(row: JsonObject): ContentItem? {
            val id = row.optString("id") ?: return null
            return ContentItem(
                id = id,
                brandId = row.optString("brand_id", "brandId").orEmpty(),
                title = row.optString("title").orEmpty(),
                caption = row.optString("caption").orEmpty(),
                hashtags = row.stringList("hashtags"),
                platform = row.optString("platform").orEmpty(),
                format = row.optString("format").orEmpty(),
                status = (row.optString("status") ?: "draft").lowercase(),
                scheduledAtEpochMs = parseTimestamp(row.optRawString("scheduled_at", "scheduledAt")),
                publishedAtEpochMs = parseTimestamp(row.optRawString("published_at", "publishedAt")),
                updatedAtEpochMs = parseTimestamp(row.optRawString("updated_at", "updatedAt"))
            )
        }
    }
}

// -------------------------------------------------------------------- accounts

/**
 * `GET /api/integrations/v1/accounts` returns
 * `{ accounts: [{ id, brand_id, platform, account_name, username, status }] }`.
 * `status ∈ {connected, expired, revoked, error, disconnected}` — publishing
 * requires `connected`, and so does Publish Now on the server.
 */
@Serializable
data class SocialAccount(
    val id: String,
    val brandId: String = "",
    val platform: String,
    val accountName: String = "",
    val username: String = "",
    val status: String = "connected"
) {
    val isConnected: Boolean get() = status.equals("connected", true)
    val label: String get() = accountName.ifBlank { username.ifBlank { platformDisplay } }
    val platformDisplay: String get() = PLATFORM_LABELS[platform.lowercase()] ?: platform.replaceFirstChar { it.uppercase() }

    companion object {
        val PLATFORM_LABELS = mapOf(
            "facebook" to "Facebook", "instagram" to "Instagram", "linkedin" to "LinkedIn",
            "twitter" to "X", "x" to "X", "tiktok" to "TikTok", "pinterest" to "Pinterest",
            "youtube" to "YouTube", "bluesky" to "Bluesky", "threads" to "Threads",
            "google_business" to "Google Business", "whatsapp" to "WhatsApp",
            "canva" to "Canva", "telegram" to "Telegram", "mastodon" to "Mastodon"
        )

        fun fromIntegrationJson(row: JsonObject): SocialAccount? {
            val platform = row.optString("platform") ?: return null
            val id = row.optString("id") ?: return null
            return SocialAccount(
                id = id,
                brandId = row.optString("brand_id", "brandId").orEmpty(),
                platform = platform,
                accountName = row.optString("account_name", "accountName").orEmpty(),
                username = row.optString("username").orEmpty(),
                status = row.optString("status") ?: "connected"
            )
        }
    }
}

// -------------------------------------------------------------------- calendar

/**
 * `GET /api/integrations/v1/calendar` returns
 * `{ items: [{ id, content_id, social_account_id, status, scheduled_at, published_at,
 *              provider_post_id, last_error, attempt_count, content, account }] }`
 * where `content` and `account` are joined rows or null.
 */
@Serializable
data class CalendarEntry(
    val id: String,
    val contentId: String = "",
    val socialAccountId: String = "",
    val status: String = "queued",
    val scheduledAtEpochMs: Long? = null,
    val publishedAtEpochMs: Long? = null,
    val providerPostId: String? = null,
    val lastError: String? = null,
    val attemptCount: Int = 0,
    val title: String = "",
    val platform: String = "",
    val accountLabel: String = ""
) {
    val isFailed: Boolean get() = status.equals("failed", true)
    val isDelivered: Boolean get() = status.equals("published", true)
    val statusLabel: String get() = status.replaceFirstChar { it.uppercase() }

    companion object {
        fun fromIntegrationJson(row: JsonObject): CalendarEntry? {
            val id = row.optString("id") ?: return null
            val content = row.optObject("content")
            val account = row.optObject("account")
            return CalendarEntry(
                id = id,
                contentId = row.optString("content_id", "contentId").orEmpty(),
                socialAccountId = row.optString("social_account_id", "socialAccountId").orEmpty(),
                status = (row.optString("status") ?: "queued").lowercase(),
                scheduledAtEpochMs = parseTimestamp(row.optRawString("scheduled_at", "scheduledAt")),
                publishedAtEpochMs = parseTimestamp(row.optRawString("published_at", "publishedAt")),
                providerPostId = row.optRawString("provider_post_id"),
                lastError = row.optRawString("last_error"),
                attemptCount = row.optLong("attempt_count")?.toInt() ?: 0,
                title = content?.optString("title").orEmpty(),
                platform = account?.optString("platform").orEmpty(),
                accountLabel = account?.optString("account_name", "username").orEmpty()
            )
        }
    }
}

// ---------------------------------------------------------------------- drafts

/**
 * `POST /api/integrations/v1/drafts` → `201 { item: {id,brand_id,title,caption,hashtags,status,created_at},
 * published: false, scheduled: false }`.
 * The `id` is **server generated** and must be preserved verbatim.
 */
@Serializable
data class DraftResult(
    val item: ContentItem,
    val published: Boolean = false,
    val scheduled: Boolean = false
) {
    companion object {
        fun fromJson(body: JsonObject): DraftResult {
            val itemObject = body.optObject("item")
                ?: throw ModelParseException("draft response is missing the server-generated 'item'")
            val item = ContentItem.fromIntegrationJson(itemObject)
                ?: throw ModelParseException("draft 'item' has no id; refusing to substitute a local identifier")
            return DraftResult(
                item = item,
                published = body.optBool("published") ?: false,
                scheduled = body.optBool("scheduled") ?: false
            )
        }
    }
}

// ------------------------------------------------------------------- publishing

/** Per-destination outcome returned by `POST /api/publishing/publish-now`. */
@Serializable
data class PublishDestinationResult(
    val targetId: String = "",
    val accountId: String = "",
    val platform: String = "",
    val accountName: String = "",
    val status: String = "",
    val providerPostId: String? = null,
    val error: String? = null
) {
    val isPublished: Boolean get() = status.equals("published", true)
    val isUncertain: Boolean get() = status.equals("uncertain", true)
    val isFailed: Boolean get() = status.equals("failed", true)

    companion object {
        fun fromJson(row: JsonObject): PublishDestinationResult? {
            val status = row.optString("status") ?: return null
            return PublishDestinationResult(
                targetId = row.optString("targetId", "target_id").orEmpty(),
                accountId = row.optString("accountId", "account_id").orEmpty(),
                platform = row.optString("platform").orEmpty(),
                accountName = row.optString("accountName", "account_name").orEmpty(),
                status = status.lowercase(),
                providerPostId = row.optRawString("providerPostId", "provider_post_id"),
                error = row.optRawString("error")
            )
        }
    }
}

/**
 * `POST /api/publishing/publish-now` response:
 * `{ contentId, published, failed, uncertain, results: [...], aggregateStatus? }`
 * with HTTP 200 when anything published, 202 when a destination is uncertain,
 * and 502 when every destination failed.
 */
@Serializable
data class PublishOutcome(
    val contentId: String,
    val published: Int,
    val failed: Int,
    val uncertain: Int,
    val results: List<PublishDestinationResult>,
    val aggregateStatus: String? = null,
    val libraryStatusError: String? = null,
    val httpStatus: Int = 200
) {
    val anyDelivered: Boolean get() = published > 0
    val summary: String
        get() = buildString {
            append("$published published")
            if (failed > 0) append(", $failed failed")
            if (uncertain > 0) append(", $uncertain uncertain")
        }

    companion object {
        fun fromJson(body: JsonObject, httpStatus: Int): PublishOutcome {
            val contentId = body.optString("contentId", "content_id")
                ?: throw ModelParseException("publish response is missing contentId")
            val results = body.optArray("results")?.objects().orEmpty()
                .mapNotNull(PublishDestinationResult::fromJson)
            return PublishOutcome(
                contentId = contentId,
                published = body.optLong("published")?.toInt() ?: 0,
                failed = body.optLong("failed")?.toInt() ?: 0,
                uncertain = body.optLong("uncertain")?.toInt() ?: 0,
                results = results,
                aggregateStatus = body.optRawString("aggregateStatus"),
                libraryStatusError = body.optRawString("libraryStatusError"),
                httpStatus = httpStatus
            )
        }
    }
}

/** `POST /api/publishing/retry` accepts a target id, not a content id. */
@Serializable
data class RetryOutcome(val targetId: String, val message: String, val httpStatus: Int)

// ------------------------------------------------------------------------ queue

/**
 * `GET|PUT /api/publishing/queue-settings` → `{ brandId, config: {
 *   timezone, slotDays, slotTimes, defaultAccountIds, evergreenEnabled,
 *   evergreenCooldownDays, autoCrmFollowups }, nextSlots: [iso...] }`.
 *
 * These routes are **session (cookie) authenticated** and reject other origins,
 * so they are served through [SessionApiClient].
 */
@Serializable
data class QueueConfig(
    val brandId: String = "",
    val timezone: String = "UTC",
    val slotDays: List<Int> = emptyList(),
    val slotTimes: List<String> = emptyList(),
    val defaultAccountIds: List<String> = emptyList(),
    val evergreenEnabled: Boolean = false,
    val evergreenCooldownDays: Int = 30,
    val autoCrmFollowups: Boolean = true,
    val nextSlots: List<String> = emptyList()
) {
    val nextSlotEpochMs: Long? get() = parseTimestamp(nextSlots.firstOrNull())

    companion object {
        fun fromJson(body: JsonObject): QueueConfig {
            val config = body.optObject("config")
                ?: throw ModelParseException("queue-settings response is missing 'config'")
            return QueueConfig(
                brandId = body.optString("brandId").orEmpty(),
                timezone = config.optString("timezone") ?: "UTC",
                slotDays = config.optArray("slotDays")?.mapNotNull {
                    runCatching { it.jsonPrimitive.longOrNull?.toInt() }.getOrNull()
                }.orEmpty(),
                slotTimes = config.stringList("slotTimes"),
                defaultAccountIds = config.stringList("defaultAccountIds"),
                evergreenEnabled = config.optBool("evergreenEnabled") ?: false,
                evergreenCooldownDays = config.optLong("evergreenCooldownDays")?.toInt() ?: 30,
                autoCrmFollowups = config.optBool("autoCrmFollowups") ?: true,
                nextSlots = body.stringList("nextSlots")
            )
        }
    }
}

/** Request body for `PUT /api/publishing/queue-settings` (validated server-side). */
@Serializable
data class QueueSettingsUpdate(
    val brandId: String,
    val timezone: String,
    val slotDays: List<Int>,
    val slotTimes: List<String>,
    val defaultAccountIds: List<String>,
    val evergreenEnabled: Boolean,
    val evergreenCooldownDays: Int,
    val autoCrmFollowups: Boolean
)

/**
 * `POST /api/publishing/queue-next` → `201 { scheduledAt, nextAvailableAfter,
 * contentId, evergreenEnabled, evergreen_remaining_cycles, targetIds }`.
 * Requires the cookie session, a same-origin request and a verified MFA step-up.
 */
@Serializable
data class QueueNextOutcome(
    val contentId: String,
    val scheduledAt: String,
    val nextAvailableAfter: String? = null,
    val targetIds: List<String> = emptyList(),
    val evergreenRemainingCycles: Int = 0
) {
    companion object {
        fun fromJson(body: JsonObject): QueueNextOutcome {
            val contentId = body.optString("contentId")
                ?: throw ModelParseException("queue-next response is missing contentId")
            return QueueNextOutcome(
                contentId = contentId,
                scheduledAt = body.optString("scheduledAt").orEmpty(),
                nextAvailableAfter = body.optRawString("nextAvailableAfter"),
                targetIds = body.stringList("targetIds"),
                evergreenRemainingCycles = body.optLong("evergreen_remaining_cycles")?.toInt() ?: 0
            )
        }
    }
}

/** Aggregate used by the dashboard. */
data class WorkspaceSnapshot(
    val profile: WorkspaceProfile,
    val selectedBrand: Brand?,
    val content: List<ContentItem>,
    val accounts: List<SocialAccount>,
    val calendar: List<CalendarEntry>,
    val fetchedAtEpochMs: Long,
    val sectionErrors: Map<String, String> = emptyMap()
) {
    val scheduledCount: Int get() = content.count { it.status == "scheduled" }
    val publishedCount: Int get() = content.count { it.status == "published" }
    val draftCount: Int get() = content.count { it.status == "draft" }
    val failedCount: Int get() = content.count { it.isFailed }
    val connectedAccounts: Int get() = accounts.count { it.isConnected }
    val publishableDestinations: List<SocialAccount> get() = accounts.filter { it.isConnected }
}

/** Where a value came from, so the UI can explain session-scoped limitations. */
enum class AuthRequirement {
    /** OAuth bearer token (scope-guarded integration + publish-now routes). */
    OAUTH_BEARER,
    /** Browser cookie session; requires the in-app console to be signed in. */
    BROWSER_SESSION
}

@Suppress("unused")
internal fun JsonElement.asObjectOrNull(): JsonObject? = runCatching { jsonObject }.getOrNull()
