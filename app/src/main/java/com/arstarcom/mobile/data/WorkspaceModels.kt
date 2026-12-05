package com.arstarcom.mobile.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Tolerant JSON layer for the ARSTARCOM REST surface.
 *
 * Production responses wrap collections differently across routes
 * (`{brands:[...]}`, `{data:[...]}`, bare arrays, or Supabase rows). Rather than
 * guessing one shape, each parser accepts a documented set of envelopes and
 * extracts rows field-by-field with type coercion. Anything unrecognised becomes
 * an explicit [ModelParseException] instead of silently producing empty screens.
 */
class ModelParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

internal fun JsonElement.asRows(vararg envelopeKeys: String): List<JsonObject> {
    val element = this
    return when (element) {
        is JsonArray -> element.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
        is JsonObject -> {
            val direct = envelopeKeys.firstNotNullOfOrNull { key ->
                val inner = element[key] ?: return@firstNotNullOfOrNull null
                if (inner !is JsonArray) return@firstNotNullOfOrNull null
                inner.mapNotNull { item -> runCatching { item.jsonObject }.getOrNull() }
            }
            when {
                direct != null -> direct
                // An empty object legitimately means "no rows yet".
                element.isEmpty() -> emptyList()
                // Unknown object shape (e.g. a single row): treat the object itself as one row.
                else -> listOf(element)
            }
        }
        // A string/primitive body is never a collection: fail instead of showing an empty screen.
        else -> throw ModelParseException(
            "Expected a JSON array or object with one of ${envelopeKeys.joinToString()} but received ${element::class.simpleName}"
        )
    }
}

internal fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }
}

internal fun JsonObject.bool(vararg keys: String): Boolean? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()
}

internal fun JsonObject.int(vararg keys: String): Int? = keys.firstNotNullOfOrNull { key ->
    val raw = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: return@firstNotNullOfOrNull null
    raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
}

internal fun JsonObject.obj(vararg keys: String): JsonObject? = keys.firstNotNullOfOrNull { key ->
    runCatching { this[key]?.jsonObject }.getOrNull()
}

/** Normalises the many timestamp encodings production returns. */
fun parseEpochMillis(raw: String?): Long? {
    if (raw.isNullOrBlank()) return null
    raw.toLongOrNull()?.let { return if (it < 100_000_000_000L) it * 1000 else it }
    return runCatching {
        java.time.Instant.parse(raw).toEpochMilli()
    }.recoverCatching {
        java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()
    }.recoverCatching {
        java.time.LocalDateTime.parse(raw.replace(' ', 'T')).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
    }.getOrNull()
}

@Serializable
data class Brand(
    val id: String,
    val name: String,
    val slug: String = "",
    val description: String = "",
    val industry: String = "",
    val primaryColor: String = "",
    val role: String = "",
    val isArchived: Boolean = false
) {
    companion object {
        fun from(row: JsonObject): Brand? {
            val id = row.str("id", "brandId", "brand_id") ?: return null
            val name = row.str("name", "brandName", "brand_name", "title") ?: "Untitled brand"
            return Brand(
                id = id,
                name = name,
                slug = row.str("slug").orEmpty(),
                description = row.str("description", "summary", "tagline").orEmpty(),
                industry = row.str("industry", "category", "niche").orEmpty(),
                primaryColor = row.str("primaryColor", "primary_color", "color", "brandColor").orEmpty(),
                role = row.str("role", "memberRole", "member_role", "accessLevel").orEmpty(),
                isArchived = row.bool("isArchived", "is_archived", "archived") ?: false
            )
        }
    }
}

@Serializable
data class SocialAccount(
    val id: String,
    val brandId: String = "",
    val platform: String,
    val handle: String = "",
    val displayName: String = "",
    val isActive: Boolean = true,
    val lastVerifiedAtEpochMs: Long? = null
) {
    val platformDisplay: String get() = PLATFORM_LABELS[platform.lowercase()] ?: platform.replaceFirstChar { it.uppercase() }

    companion object {
        val PLATFORM_LABELS = mapOf(
            "facebook" to "Facebook", "instagram" to "Instagram", "linkedin" to "LinkedIn",
            "twitter" to "X", "x" to "X", "tiktok" to "TikTok", "pinterest" to "Pinterest",
            "youtube" to "YouTube", "bluesky" to "Bluesky", "threads" to "Threads",
            "google_business" to "Google Business", "whatsapp" to "WhatsApp", "telegram" to "Telegram",
            "mastodon" to "Mastodon", "reddit" to "Reddit", "tumblr" to "Tumblr"
        )

        fun from(row: JsonObject): SocialAccount? {
            val platform = row.str("platform", "provider", "network", "channel") ?: return null
            val id = row.str("id", "accountId", "account_id")
                ?: row.str("handle", "username", "accountName")
                ?: "$platform:${row.str("name").orEmpty()}"
            return SocialAccount(
                id = id,
                brandId = row.str("brandId", "brand_id").orEmpty(),
                platform = platform,
                handle = row.str("handle", "username", "accountName", "account_name", "name").orEmpty(),
                displayName = row.str("displayName", "display_name", "accountName", "name").orEmpty(),
                isActive = row.bool("isActive", "is_active", "connected", "ok") ?: true,
                lastVerifiedAtEpochMs = parseEpochMillis(
                    row.str("lastVerifiedAt", "last_verified_at", "lastCheckedAt", "updatedAt")
                )
            )
        }
    }
}

@Serializable
data class ContentItem(
    val id: String,
    val brandId: String = "",
    val title: String = "",
    val caption: String = "",
    val status: String = "draft",
    val contentType: String = "",
    val scheduledForEpochMs: Long? = null,
    val publishedAtEpochMs: Long? = null,
    val updatedAtEpochMs: Long? = null,
    val thumbnailUrl: String? = null,
    val failureReason: String? = null
) {
    val statusLabel: String get() = status.replaceFirstChar { it.uppercase() }
    val isFailed: Boolean get() = status.equals("failed", true)
    val isScheduled: Boolean get() = status.equals("scheduled", true) || scheduledForEpochMs != null

    companion object {
        fun from(row: JsonObject): ContentItem? {
            val id = row.str("id", "contentId", "content_id") ?: return null
            val media = row.obj("media", "primaryMedia", "primary_media")
            return ContentItem(
                id = id,
                brandId = row.str("brandId", "brand_id").orEmpty(),
                title = row.str("title", "headline", "name").orEmpty(),
                caption = row.str("caption", "body", "text", "content").orEmpty(),
                status = (row.str("status", "state", "publishStatus") ?: "draft").lowercase(),
                contentType = row.str("contentType", "content_type", "type", "format").orEmpty(),
                scheduledForEpochMs = parseEpochMillis(
                    row.str("scheduledFor", "scheduled_for", "scheduledAt", "scheduled_at", "publishAt")
                ),
                publishedAtEpochMs = parseEpochMillis(
                    row.str("publishedAt", "published_at", "postedAt", "posted_at")
                ),
                updatedAtEpochMs = parseEpochMillis(row.str("updatedAt", "updated_at", "modifiedAt")),
                thumbnailUrl = media?.str("url", "thumbnailUrl", "thumbnail_url")
                    ?: row.str("thumbnailUrl", "thumbnail_url", "mediaUrl", "imageUrl", "image_url"),
                failureReason = row.str("failureReason", "failure_reason", "lastError", "error")
            )
        }
    }
}

@Serializable
data class CalendarEntry(
    val id: String,
    val contentId: String = "",
    val brandId: String = "",
    val title: String = "",
    val platform: String = "",
    val status: String = "scheduled",
    val scheduledForEpochMs: Long? = null
) {
    companion object {
        fun from(row: JsonObject): CalendarEntry? {
            val id = row.str("id", "entryId", "contentTargetId", "content_target_id", "contentId")
                ?: return null
            return CalendarEntry(
                id = id,
                contentId = row.str("contentId", "content_id").orEmpty(),
                brandId = row.str("brandId", "brand_id").orEmpty(),
                title = row.str("title", "contentTitle", "content_title", "caption").orEmpty(),
                platform = row.str("platform", "provider", "network", "channel").orEmpty(),
                status = (row.str("status", "state") ?: "scheduled").lowercase(),
                scheduledForEpochMs = parseEpochMillis(
                    row.str("scheduledFor", "scheduled_for", "scheduledAt", "scheduled_at", "publishAt", "start")
                )
            )
        }
    }
}

/**
 * Result of a real publishing call. `accepted` means the platform acknowledged
 * the request; the publish worker performs delivery asynchronously, so the app
 * reflects server state rather than inventing a local "Published" badge.
 */
@Serializable
data class PublishOutcome(
    val accepted: Boolean,
    val statusCode: Int,
    val message: String,
    val queuedCount: Int = 0,
    val rawBody: String = ""
)

@Serializable
data class QueueSettings(
    val enabled: Boolean = false,
    val intervalMinutes: Int = 60,
    val nextRunAtEpochMs: Long? = null,
    val raw: String = ""
)

@Serializable
data class WorkspaceProfile(
    val userId: String = "",
    val email: String = "",
    val name: String = "",
    val workspaceName: String = "",
    val plan: String = "",
    val brands: List<Brand> = emptyList()
)

@Serializable
data class IntegrationProfile(
    val displayName: String = "",
    val userId: String = "",
    val brands: List<Brand> = emptyList()
)

/** Lightweight summary used by the native dashboard. */
data class WorkspaceSnapshot(
    val profile: WorkspaceProfile,
    val selectedBrand: Brand?,
    val content: List<ContentItem>,
    val accounts: List<SocialAccount>,
    val calendar: List<CalendarEntry>,
    val fetchedAtEpochMs: Long
) {
    val scheduledCount: Int get() = content.count { it.isScheduled }
    val publishedCount: Int get() = content.count { it.status == "published" }
    val draftCount: Int get() = content.count { it.status == "draft" }
    val failedCount: Int get() = content.count { it.isFailed }
    val activeAccounts: Int get() = accounts.count { it.isActive }
}
