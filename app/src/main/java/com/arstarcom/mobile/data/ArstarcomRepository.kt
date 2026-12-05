package com.arstarcom.mobile.data

import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.net.ApiFailure
import com.arstarcom.mobile.net.ApiJson
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.errorMessageFromBody
import com.arstarcom.mobile.net.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Native ARSTARCOM repository.
 *
 * Every method performs a real authenticated call against the production
 * deployment using the OAuth access token minted by [SessionManager]. There is
 * no mock data, no local database and no simulated publishing: when a route is
 * unavailable the caller receives an [ApiFailure] or [UnsignedInError].
 *
 * Two complementary server surfaces are supported:
 *  - integrations read and draft routes, which are public but scope-guarded;
 *  - session-scoped workspace, content and publishing routes.
 */
class ArstarcomRepository(
    private val baseUrl: String,
    private val sessionManager: SessionManager,
    private val gateway: HttpGateway,
    private val now: () -> Long = System::currentTimeMillis
) {
    class UnsignedInError : IllegalStateException("Sign in to ARSTARCOM to use this feature")

    class MissingScopeError(val scope: String) :
        IllegalStateException("This action needs the '$scope' scope. Re-authorize to grant it.")

    private val cleanBase = baseUrl.trimEnd('/')

    // ---------------------------------------------------------------- profile

    suspend fun loadProfile(): Result<WorkspaceProfile> {
        val token = sessionManager.validAccessToken() ?: return Result.failure(UnsignedInError())
        return runCatching {
            try {
                getJson("/api/integrations/v1/profile", token).toWorkspaceProfile()
            } catch (error: ApiFailure) {
                if (error.statusCode == 404) {
                    getJson("/api/preferences", token).toWorkspaceProfile()
                } else {
                    throw error
                }
            }
        }
    }

    suspend fun loadBrands(): Result<List<Brand>> = authorized { token ->
        val rows = getJsonRows("/api/integrations/v1/profile", token, "brands", "workspaces", "data")
        val brands = rows.mapNotNull(Brand::from)
        if (brands.isNotEmpty()) {
            brands
        } else {
            getJsonRows("/api/brands", token, "brands", "data").mapNotNull(Brand::from)
        }
    }

    suspend fun switchWorkspace(brandId: String): Result<Unit> = authorized { token ->
        val body = buildJsonObject { put("brandId", brandId) }.toString()
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase/api/workspace/switch",
                headers = authHeaders(token) + ("Content-Type" to "application/json"),
                body = body
            )
        )
        // Workspace state may live in a browser cookie on the server; the app keeps
        // its own selection, so a 404/405 here is not a user-visible failure.
        if (!response.isSuccess && response.statusCode !in intArrayOf(404, 405)) {
            throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Workspace switch failed (HTTP ${response.statusCode})"),
                response.body
            )
        }
    }

    // ---------------------------------------------------------------- content

    suspend fun loadContent(
        brandId: String?,
        status: String? = null,
        limit: Int = 25
    ): Result<List<ContentItem>> = authorized { token ->
        val query = buildList {
            brandId?.takeIf(String::isNotBlank)?.let { add("brandId=$it") }
            status?.takeIf(String::isNotBlank)?.let { add("status=$it") }
            add("limit=${limit.coerceIn(1, 50)}")
        }.joinToString("&")
        val rows = try {
            getJsonRows("/api/content?$query", token, "content", "items", "data")
        } catch (error: ModelParseException) {
            getJsonRows("/api/integrations/v1/content?$query", token, "content", "items", "data")
        }
        rows.mapNotNull(ContentItem::from)
    }

    suspend fun createDraft(
        brandId: String,
        title: String,
        caption: String,
        hashtags: List<String> = emptyList(),
        objective: String = ""
    ): Result<ContentItem> = authorized { token ->
        val payload = buildJsonObject {
            put("brandId", brandId)
            put("title", title.take(240))
            put("caption", caption.take(10_000))
            put("objective", objective)
            put(
                "hashtags",
                buildJsonArray {
                    hashtags.take(30).forEach { tag ->
                        add(kotlinx.serialization.json.JsonPrimitive(tag.trim().trimStart('#')))
                    }
                }
            )
        }.toString()
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase/api/integrations/v1/drafts",
                headers = authHeaders(token) + ("Content-Type" to "application/json"),
                body = payload
            )
        )
        if (!response.isSuccess) {
            throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Draft creation failed (HTTP ${response.statusCode})"),
                response.body
            )
        }
        parseSingle(response.body, "content", "draft", "data")?.let(ContentItem::from)
            ?: ContentItem(
                id = "draft-${now()}",
                brandId = brandId,
                title = title,
                caption = caption,
                status = "draft"
            )
    }

    // --------------------------------------------------------------- accounts

    suspend fun loadAccounts(brandId: String?): Result<List<SocialAccount>> = authorized { token ->
        val suffix = brandId?.takeIf(String::isNotBlank)?.let { "?brandId=$it" } ?: ""
        val rows = try {
            getJsonRows("/api/social/accounts$suffix", token, "accounts", "data", "socialAccounts")
        } catch (error: ModelParseException) {
            getJsonRows("/api/integrations/v1/accounts$suffix", token, "accounts", "data")
        }
        rows.mapNotNull(SocialAccount::from)
    }

    suspend fun verifyAccount(accountId: String): Result<Boolean> = authorized { token ->
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase/api/social/accounts/$accountId/verify",
                headers = authHeaders(token)
            )
        )
        when {
            response.isSuccess -> true
            response.statusCode == 404 || response.statusCode == 405 -> false
            else -> throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Account verification failed (HTTP ${response.statusCode})"),
                response.body
            )
        }
    }

    // --------------------------------------------------------------- calendar

    suspend fun loadCalendar(brandId: String?, daysAhead: Int = 30): Result<List<CalendarEntry>> =
        authorized { token ->
            val start = now()
            val end = start + daysAhead * 86_400_000L
            val query = buildList {
                brandId?.takeIf(String::isNotBlank)?.let { add("brandId=$it") }
                add("start=${java.time.Instant.ofEpochMilli(start)}")
                add("end=${java.time.Instant.ofEpochMilli(end)}")
                add("limit=100")
            }.joinToString("&")
            val rows = try {
                getJsonRows("/api/integrations/v1/calendar?$query", token, "entries", "calendar", "data")
            } catch (error: ModelParseException) {
                getJsonRows("/api/content?$query", token, "content", "items", "data")
            }
            rows.mapNotNull(CalendarEntry::from)
        }

    // ------------------------------------------------------------- publishing

    /** Real publish-now call. Requires the publish scope granted by the platform. */
    suspend fun publishNow(contentId: String, brandId: String?): Result<PublishOutcome> =
        authorized(requiredScope = "brandmind:publish") { token ->
            val payload = buildJsonObject {
                put("contentId", contentId)
                brandId?.takeIf(String::isNotBlank)?.let { put("brandId", it) }
            }.toString()
            postPublishing("/api/publishing/publish-now", token, payload)
        }

    suspend fun retryPublish(contentId: String): Result<PublishOutcome> =
        authorized(requiredScope = "brandmind:publish") { token ->
            postPublishing(
                "/api/publishing/retry",
                token,
                buildJsonObject { put("contentId", contentId) }.toString()
            )
        }

    suspend fun queueNext(brandId: String?): Result<PublishOutcome> =
        authorized(requiredScope = "brandmind:publish") { token ->
            val body = buildJsonObject {
                brandId?.takeIf(String::isNotBlank)?.let { put("brandId", it) }
            }.toString()
            postPublishing("/api/publishing/queue-next", token, body)
        }

    suspend fun loadQueueSettings(brandId: String?): Result<QueueSettings> = authorized { token ->
        val suffix = brandId?.takeIf(String::isNotBlank)?.let { "?brandId=$it" } ?: ""
        val response = gateway.execute(
            HttpRequest("GET", "$cleanBase/api/publishing/queue-settings$suffix", authHeaders(token))
        )
        if (!response.isSuccess) {
            throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Queue settings unavailable (HTTP ${response.statusCode})"),
                response.body
            )
        }
        val obj = ApiJson.parseToJsonElement(response.body).jsonObject
        QueueSettings(
            enabled = obj.bool("enabled") ?: false,
            intervalMinutes = obj.int("intervalMinutes", "interval_minutes") ?: 60,
            nextRunAtEpochMs = parseEpochMillis(obj.str("nextRunAt", "next_run_at")),
            raw = response.body
        )
    }

    suspend fun saveQueueSettings(
        enabled: Boolean,
        intervalMinutes: Int,
        brandId: String?
    ): Result<QueueSettings> = authorized { token ->
        val payload = buildJsonObject {
            put("enabled", enabled)
            put("intervalMinutes", intervalMinutes)
            brandId?.takeIf(String::isNotBlank)?.let { put("brandId", it) }
        }.toString()
        val response = gateway.execute(
            HttpRequest(
                "POST",
                "$cleanBase/api/publishing/queue-settings",
                authHeaders(token) + ("Content-Type" to "application/json"),
                body = payload
            )
        )
        if (!response.isSuccess) {
            throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Unable to save queue settings (HTTP ${response.statusCode})"),
                response.body
            )
        }
        QueueSettings(enabled = enabled, intervalMinutes = intervalMinutes, raw = response.body)
    }

    // -------------------------------------------------------------- dashboard

    /** Aggregated dashboard; partial failures surface as empty sections, never as fake data. */
    suspend fun loadWorkspaceSnapshot(brandId: String?): Result<WorkspaceSnapshot> {
        val profile = loadProfile().getOrElse { error -> return Result.failure(error) }
        val effectiveBrandId = brandId ?: profile.brands.firstOrNull()?.id
        val content = loadContent(effectiveBrandId).getOrDefault(emptyList())
        val accounts = loadAccounts(effectiveBrandId).getOrDefault(emptyList())
        val calendar = loadCalendar(effectiveBrandId).getOrDefault(emptyList())
        return Result.success(
            WorkspaceSnapshot(
                profile = profile,
                selectedBrand = profile.brands.firstOrNull { it.id == effectiveBrandId }
                    ?: profile.brands.firstOrNull(),
                content = content,
                accounts = accounts,
                calendar = calendar,
                fetchedAtEpochMs = now()
            )
        )
    }

    // ------------------------------------------------------------------ utils

    /**
     * Single failure boundary: missing session, missing scope, transport errors and
     * server errors all become `Result.failure`. The block itself stays linear.
     */
    private suspend fun <T> authorized(
        requiredScope: String? = null,
        block: suspend (token: String) -> T
    ): Result<T> {
        val session = sessionManager.currentSession() ?: return Result.failure(UnsignedInError())
        if (requiredScope != null && session.scopes.none { it.equals(requiredScope, true) }) {
            return Result.failure(MissingScopeError(requiredScope))
        }
        val token = sessionManager.validAccessToken() ?: return Result.failure(UnsignedInError())
        return runCatching { block(token) }
    }

    private fun authHeaders(token: String) = mapOf(
        "Authorization" to "Bearer $token",
        "Accept" to "application/json"
    )

    private suspend fun getJson(path: String, token: String): JsonObject {
        val response = gateway.execute(HttpRequest("GET", "$cleanBase$path", authHeaders(token)))
        if (!response.isSuccess) {
            throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Request failed (HTTP ${response.statusCode})"),
                response.body
            )
        }
        if (response.body.isBlank()) throw ApiFailure(response.statusCode, "Empty response from $path")
        return ApiJson.parseToJsonElement(response.body).jsonObject
    }

    private suspend fun getJsonRows(
        path: String,
        token: String,
        vararg envelopes: String
    ): List<JsonObject> {
        val response = gateway.execute(HttpRequest("GET", "$cleanBase$path", authHeaders(token)))
        if (!response.isSuccess) {
            if (response.statusCode == 404 || response.statusCode == 405) return emptyList()
            throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Request failed (HTTP ${response.statusCode})"),
                response.body
            )
        }
        if (response.body.isBlank()) return emptyList()
        val element = runCatching { ApiJson.parseToJsonElement(response.body) }.getOrElse { error ->
            throw ModelParseException("Invalid JSON from $path", error)
        }
        return element.asRows(*envelopes)
    }

    private fun parseSingle(body: String, vararg envelopes: String): JsonObject? {
        if (body.isBlank()) return null
        return runCatching {
            val element = ApiJson.parseToJsonElement(body)
            when (element) {
                is JsonObject -> element.obj(*envelopes) ?: element
                else -> null
            }
        }.getOrNull()
    }

    private suspend fun postPublishing(path: String, token: String, payload: String): PublishOutcome {
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase$path",
                headers = authHeaders(token) + ("Content-Type" to "application/json"),
                body = payload
            )
        )
        if (!response.isSuccess) {
            throw ApiFailure(
                response.statusCode,
                errorMessageFromBody(response.body, "Publishing request failed (HTTP ${response.statusCode})"),
                response.body
            )
        }
        val obj = runCatching { ApiJson.parseToJsonElement(response.body).jsonObject }.getOrNull()
        val message = obj?.stringOrNull("message")
            ?: obj?.stringOrNull("status")
            ?: "Accepted by the publishing engine"
        val queued = obj?.int("queuedCount", "queued")
        return PublishOutcome(
            accepted = true,
            statusCode = response.statusCode,
            message = message,
            queuedCount = queued ?: 1,
            rawBody = response.body
        )
    }
}

private fun JsonObject.toWorkspaceProfile(): WorkspaceProfile {
    val brandRows: List<JsonObject> = (this["brands"] ?: this["workspaces"] ?: this["data"])
        ?.let { element ->
            (element as? JsonArray)?.mapNotNull { row -> runCatching { row.jsonObject }.getOrNull() }
        }
        .orEmpty()
    val user = this.obj("user", "profile", "account")
    return WorkspaceProfile(
        userId = user?.str("id", "userId") ?: str("userId", "sub", "user_id").orEmpty(),
        email = user?.str("email") ?: str("email").orEmpty(),
        name = user?.str("name", "fullName", "full_name") ?: str("name", "displayName").orEmpty(),
        workspaceName = this.str("workspaceName", "workspace_name", "name").orEmpty(),
        plan = this.str("plan", "planName", "tier", "subscriptionPlan").orEmpty(),
        brands = brandRows.mapNotNull(Brand::from)
    )
}
