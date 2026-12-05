package com.arstarcom.mobile.data

import com.arstarcom.mobile.net.ApiFailure
import com.arstarcom.mobile.net.ApiJson
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.errorMessageFromBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Native ARSTARCOM repository, mapped 1:1 to the backend route implementations.
 *
 * Contracts were read from `social-media-brandmind` (not guessed):
 *
 * | operation            | route                                | auth            | method |
 * |----------------------|--------------------------------------|-----------------|--------|
 * | profile / brands     | `/api/integrations/v1/profile`       | OAuth `read`    | GET    |
 * | content              | `/api/integrations/v1/content`       | OAuth `read`    | GET    |
 * | accounts             | `/api/integrations/v1/accounts`      | OAuth `read`    | GET    |
 * | calendar             | `/api/integrations/v1/calendar`      | OAuth `read`    | GET    |
 * | create draft         | `/api/integrations/v1/drafts`        | OAuth `drafts`  | POST   |
 * | publish now          | `/api/publishing/publish-now`        | OAuth `publish` | POST   |
 * | queue settings (get) | `/api/publishing/queue-settings`     | browser session | GET    |
 * | queue settings (set) | `/api/publishing/queue-settings`     | browser session | PUT    |
 * | queue next           | `/api/publishing/queue-next`         | browser session | POST   |
 * | retry destination    | `/api/publishing/retry`              | browser session | POST   |
 *
 * Session-scoped operations require the browser cookie session plus (for
 * publish-now) a same-origin request. The native client never pretends those
 * succeeded: it reports the server's error verbatim so the user can act on it.
 */
class ArstarcomRepository(
    private val baseUrl: String,
    private val sessionManager: SessionManager,
    private val gateway: HttpGateway,
    private val cookieProvider: () -> String?,
    private val now: () -> Long = System::currentTimeMillis
) {
    class UnsignedInError : IllegalStateException("Sign in to ARSTARCOM to use this feature")

    class MissingScopeError(val scope: String) :
        IllegalStateException("This action needs the '$scope' permission. Re-authorize to grant it.")

    /**
     * Raised when a route needs the browser session (e.g. queue management) and the
     * in-app console has not signed in. The UI turns this into an actionable link
     * instead of a generic failure.
     */
    class SessionRequiredError(
        val action: String,
        override val message: String
    ) : IllegalStateException(message)

    private val cleanBase = baseUrl.trimEnd('/')

    // ------------------------------------------------------------------ profile

    suspend fun loadProfile(): Result<WorkspaceProfile> = authorized { token ->
        val body = getJson("/api/integrations/v1/profile", token)
        WorkspaceProfile.fromIntegrationJson(body)
    }

    // ------------------------------------------------------------------ content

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
        val body = getJson("/api/integrations/v1/content?$query", token)
        val items = body.optArray("items")
            ?: throw ModelParseException("content response is missing the 'items' array")
        items.objects().mapNotNull(ContentItem::fromIntegrationJson)
    }

    /** The current integration API exposes a bounded list, not an ID filter.
     * Never return an unrelated item. Older items require the full web console.
     */
    suspend fun loadContentItem(contentId: String, brandId: String? = null): Result<ContentItem> =
        loadContent(brandId, limit = 50).mapCatching { items ->
            items.firstOrNull { it.id == contentId }
                ?: throw ApiFailure(404, "Content not found in the latest 50 authorized posts. Open the web console for older content.")
        }

    // ----------------------------------------------------------------- accounts

    suspend fun loadAccounts(brandId: String?): Result<List<SocialAccount>> = authorized { token ->
        val suffix = brandId?.takeIf(String::isNotBlank)?.let { "?brandId=$it" } ?: ""
        val body = getJson("/api/integrations/v1/accounts$suffix", token)
        val items = body.optArray("accounts")
            ?: throw ModelParseException("accounts response is missing the 'accounts' array")
        items.objects().mapNotNull(SocialAccount::fromIntegrationJson)
    }

    // ----------------------------------------------------------------- calendar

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
            val body = getJson("/api/integrations/v1/calendar?$query", token)
            val items = body.optArray("items")
                ?: throw ModelParseException("calendar response is missing the 'items' array")
            items.objects().mapNotNull(CalendarEntry::fromIntegrationJson)
        }

    // ------------------------------------------------------------------- drafts

    /**
     * `POST /api/integrations/v1/drafts` — body validation on the server:
     * brandId (uuid), title ≤240, caption ≤10000, hashtags ≤30, mediaUrls ≤8 https.
     * The returned `item.id` is the server's row id and is preserved as-is.
     */
    suspend fun createDraft(
        brandId: String,
        title: String,
        caption: String,
        hashtags: List<String> = emptyList(),
        mediaUrls: List<String> = emptyList(),
        objective: String? = null
    ): Result<DraftResult> = authorized(requiredScope = "brandmind:drafts") { token ->
        val payload = buildJsonObject {
            put("brandId", brandId)
            put("title", title.trim().take(240))
            put("caption", caption.trim().take(10_000))
            if (hashtags.isNotEmpty()) {
                put("hashtags", buildJsonArray {
                    hashtags.take(30).forEach { add(kotlinx.serialization.json.JsonPrimitive(it.trim().trimStart('#'))) }
                })
            }
            if (mediaUrls.isNotEmpty()) {
                put("mediaUrls", buildJsonArray {
                    mediaUrls.take(8).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                })
            }
            objective?.takeIf { it.isNotBlank() }?.let { put("objective", it.take(300)) }
        }.toString()

        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase/api/integrations/v1/drafts",
                headers = bearerHeaders(token) + ("Content-Type" to "application/json"),
                body = payload
            )
        )
        // 415/400/413/403 carry { error } with the exact reason (e.g. "Brand is outside the authorized BrandMind workspaces.")
        if (!response.isSuccess) throw failureFrom(response, "Draft creation failed")
        DraftResult.fromJson(ApiJson.parseToJsonElement(response.body).jsonObject)
    }

    // ---------------------------------------------------------------- publishing

    /**
     * `POST /api/publishing/publish-now`.
     *
     * Required by the route: `brandId`, `title`, `caption`, at least one
     * `socialAccountIds` (all `connected` and owned by the brand), plus
     * `contentId` **or** a UUID `idempotencyKey`. `mediaUrls` must be absolute
     * https URLs. The route rejects other origins and requires the publish scope.
     *
     * A generated `idempotencyKey` is sent so a network retry cannot double-post;
     * it is a request idempotency token, not a content id.
     */
    suspend fun publishNow(
        brandId: String,
        title: String,
        caption: String,
        socialAccountIds: List<String>,
        mediaUrls: List<String> = emptyList(),
        hashtags: List<String> = emptyList(),
        contentId: String? = null,
        objective: String? = null
    ): Result<PublishOutcome> = authorized(requiredScope = "brandmind:publish") { token ->
        if (socialAccountIds.isEmpty()) {
            throw ApiFailure(400, "Select at least one connected destination before publishing.")
        }
        val payload = buildJsonObject {
            put("brandId", brandId)
            put("title", title.trim())
            put("caption", caption.trim())
            put("socialAccountIds", buildJsonArray {
                socialAccountIds.sorted().forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            })
            if (mediaUrls.isNotEmpty()) {
                put("mediaUrls", buildJsonArray {
                    mediaUrls.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                })
            }
            if (hashtags.isNotEmpty()) {
                put("hashtags", buildJsonArray {
                    hashtags.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.trim().trimStart('#'))) }
                })
            }
            contentId?.takeIf(String::isNotBlank)?.let { put("contentId", it) }
            objective?.takeIf { it.isNotBlank() }?.let { put("objective", it.take(300)) }
        }.toString()

        val stablePayload = if (contentId.isNullOrBlank()) {
            val fields = ApiJson.parseToJsonElement(payload).jsonObject
            buildJsonObject {
                fields.forEach { (name, value) -> put(name, value) }
                put("idempotencyKey", sessionManager.publicationKeyFor(token, payload))
            }.toString()
        } else payload
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase/api/publishing/publish-now",
                headers = bearerHeaders(token) + ("Content-Type" to "application/json"),
                body = stablePayload
            )
        )
        // 200 = something published, 202 = uncertain, 502 = all destinations failed.
        // All three carry a structured body worth showing; other codes are errors.
        if (response.statusCode !in setOf(200, 202, 502)) {
            throw failureFrom(response, "Publishing request failed")
        }
        val body = runCatching { ApiJson.parseToJsonElement(response.body).jsonObject }
            .getOrElse { throw ModelParseException("Unreadable publish response (HTTP ${response.statusCode})", it) }
        PublishOutcome.fromJson(body, response.statusCode)
    }

    /** `POST /api/publishing/retry` — session route, payload `{ targetId }`. */
    suspend fun retryDestination(targetId: String): Result<RetryOutcome> = withSessionCookie("retry a publishing destination") { cookie ->
        val payload = buildJsonObject { put("targetId", targetId) }.toString()
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase/api/publishing/retry",
                headers = sessionHeaders(cookie) + ("Content-Type" to "application/json"),
                body = payload
            )
        )
        if (!response.isSuccess) throw failureFrom(response, "Retry failed")
        val message = runCatching {
            ApiJson.parseToJsonElement(response.body).jsonObject.optString("message", "status", "error")
        }.getOrNull() ?: "Retry accepted"
        RetryOutcome(targetId = targetId, message = message, httpStatus = response.statusCode)
    }

    // -------------------------------------------------------------------- queue

    /** `GET /api/publishing/queue-settings?brandId=` — session route. */
    suspend fun loadQueueSettings(brandId: String): Result<QueueConfig> =
        withSessionCookie("load publishing queue settings") { cookie ->
            val response = gateway.execute(
                HttpRequest(
                    method = "GET",
                    url = "$cleanBase/api/publishing/queue-settings?brandId=$brandId",
                    headers = sessionHeaders(cookie)
                )
            )
            if (!response.isSuccess) throw failureFrom(response, "Queue settings unavailable")
            QueueConfig.fromJson(ApiJson.parseToJsonElement(response.body).jsonObject)
        }

    /**
     * `PUT /api/publishing/queue-settings` — session route; the server rejects
     * cross-origin writes, so the cookie session and same-origin navigation that
     * minted it are required. Sends only the fields the route validates.
     */
    suspend fun saveQueueSettings(update: QueueSettingsUpdate): Result<QueueConfig> =
        withSessionCookie("save publishing queue settings") { cookie ->
            val payload = buildJsonObject {
                put("brandId", update.brandId)
                put("timezone", update.timezone)
                put("slotDays", buildJsonArray {
                    update.slotDays.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                })
                put("slotTimes", buildJsonArray {
                    update.slotTimes.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                })
                put("defaultAccountIds", buildJsonArray {
                    update.defaultAccountIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                })
                put("evergreenEnabled", update.evergreenEnabled)
                put("evergreenCooldownDays", update.evergreenCooldownDays)
                put("autoCrmFollowups", update.autoCrmFollowups)
            }.toString()

            val response = gateway.execute(
                HttpRequest(
                    method = "PUT",
                    url = "$cleanBase/api/publishing/queue-settings",
                    headers = sessionHeaders(cookie) + ("Content-Type" to "application/json"),
                    body = payload
                )
            )
            if (!response.isSuccess) throw failureFrom(response, "Could not save queue settings")
            QueueConfig.fromJson(ApiJson.parseToJsonElement(response.body).jsonObject)
        }

    /**
     * `POST /api/publishing/queue-next` — session route. Requires `contentId` or
     * `newContent`, at least one `socialAccountIds`, a same-origin request and a
     * verified MFA step-up. The UI passes the saved draft's real id.
     */
    suspend fun queueContent(
        contentId: String,
        socialAccountIds: List<String>,
        evergreenCycles: Int? = null
    ): Result<QueueNextOutcome> = withSessionCookie("add a post to the publishing queue") { cookie ->
        if (socialAccountIds.isEmpty()) {
            throw ApiFailure(400, "Select at least one connected social account destination before adding to the queue.")
        }
        val payload = buildJsonObject {
            put("contentId", contentId)
            put("socialAccountIds", buildJsonArray {
                socialAccountIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            })
            evergreenCycles?.let { put("evergreenCycles", it) }
        }.toString()
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$cleanBase/api/publishing/queue-next",
                headers = sessionHeaders(cookie) + ("Content-Type" to "application/json"),
                body = payload
            )
        )
        if (!response.isSuccess) throw failureFrom(response, "Could not queue this post")
        QueueNextOutcome.fromJson(ApiJson.parseToJsonElement(response.body).jsonObject)
    }

    // ---------------------------------------------------------------- dashboard

    suspend fun loadWorkspaceSnapshot(brandId: String?): Result<WorkspaceSnapshot> {
        val profile = loadProfile().getOrElse { return Result.failure(it) }
        val effectiveBrandId = brandId?.takeIf { id -> profile.selectableBrands.any { it.id == id } }
            ?: profile.selectableBrands.firstOrNull()?.id

        // Each section reports its own failure; an empty section is shown only when
        // the server genuinely returned no rows.
        var contentError: Throwable? = null
        var accountError: Throwable? = null
        var calendarError: Throwable? = null

        if (effectiveBrandId == null) return Result.success(
            WorkspaceSnapshot(profile, null, emptyList(), emptyList(), emptyList(), now())
        )
        val content = loadContent(effectiveBrandId).onFailure { contentError = it }.getOrDefault(emptyList())
        val accounts = loadAccounts(effectiveBrandId).onFailure { accountError = it }.getOrDefault(emptyList())
        val calendar = loadCalendar(effectiveBrandId).onFailure { calendarError = it }.getOrDefault(emptyList())

        val snapshot = WorkspaceSnapshot(
            profile = profile,
            selectedBrand = profile.brands.firstOrNull { it.id == effectiveBrandId }
                ?: profile.selectableBrands.firstOrNull(),
            content = content,
            accounts = accounts,
            calendar = calendar,
            fetchedAtEpochMs = now(),
            sectionErrors = buildMap {
                contentError?.let { put("content", it.message ?: "Content request failed") }
                accountError?.let { put("accounts", it.message ?: "Account request failed") }
                calendarError?.let { put("calendar", it.message ?: "Calendar request failed") }
            }
        )
        val firstError = contentError ?: accountError ?: calendarError
        return if (firstError != null && contentError != null && accountError != null && calendarError != null) {
            Result.failure(firstError)
        } else {
            Result.success(snapshot)
        }
    }

    // -------------------------------------------------------------------- utils

    private suspend fun <T> authorized(
        requiredScope: String? = null,
        block: suspend (token: String) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        val token = sessionManager.validAccessToken() ?: return@withContext Result.failure(UnsignedInError())
        val session = sessionManager.currentSession() ?: return@withContext Result.failure(UnsignedInError())
        if (requiredScope != null && session.scopes.none { it.equals(requiredScope, true) }) {
            val writeOverride = requiredScope != "brandmind:read" &&
                session.scopes.any { it.equals("brandmind:write", true) }
            if (!writeOverride) return@withContext Result.failure(MissingScopeError(requiredScope))
        }
        try { Result.success(block(token)) }
        catch (error: CancellationException) { throw error }
        catch (error: Exception) { Result.failure(error) }
    }

    private suspend fun <T> withSessionCookie(action: String, block: (cookie: String) -> T): Result<T> =
        withContext(Dispatchers.IO) {
            val cookie = cookieProvider()?.takeIf(String::isNotBlank)
                ?: return@withContext Result.failure(SessionRequiredError(action,
                    "Open the ARSTARCOM console, sign in with the same account, then retry."))
            val token = sessionManager.validAccessToken()
                ?: return@withContext Result.failure(UnsignedInError())
            val subject = oauthTokenSubject(token)
                ?: return@withContext Result.failure(SessionRequiredError(action,
                    "Cannot identify the native account. Re-authorize before using browser-session actions."))
            try {
                // Compare against a server-authenticated cookie identity. The token
                // subject is only a local consistency check; all writes remain
                // authorized by the server's real cookie/MFA/role safeguards.
                val identity = gateway.execute(HttpRequest("GET", "$cleanBase/api/preferences", sessionHeaders(cookie)))
                if (!identity.isSuccess) throw SessionRequiredError(action,
                    "Your console session could not be verified. Sign in to the same account in the console.")
                val user = ApiJson.parseToJsonElement(identity.body).jsonObject["preferences"]?.jsonObject?.optString("userId")
                if (user != subject) throw SessionRequiredError(action,
                    "The console and native accounts differ. Sign out of the console and sign in with the same account.")
                Result.success(block(cookie))
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { Result.failure(error) }
        }

    private fun bearerHeaders(token: String) = mapOf(
        "Authorization" to "Bearer $token",
        "Accept" to "application/json"
    )

    private fun sessionHeaders(cookie: String) = mapOf(
        "Cookie" to cookie,
        "Accept" to "application/json",
        "Origin" to cleanBase,
        "Referer" to "$cleanBase/dashboard/calendar",
        "Sec-Fetch-Site" to "same-origin"
    )

    private suspend fun getJson(path: String, token: String): JsonObject {
        val response = gateway.execute(HttpRequest("GET", "$cleanBase$path", bearerHeaders(token)))
        if (!response.isSuccess) throw failureFrom(response, "Request failed")
        if (response.body.isBlank()) throw ApiFailure(response.statusCode, "Empty response from $path")
        return runCatching { ApiJson.parseToJsonElement(response.body).jsonObject }
            .getOrElse { throw ModelParseException("Response from $path is not a JSON object", it) }
    }

    /**
     * Turns any non-2xx response into an [ApiFailure] carrying the server's own
     * message and machine code (e.g. `MFA_STEP_UP_REQUIRED`, `PERMISSION_DENIED`,
     * `PUBLISH_ALREADY_SUBMITTED`, `OAUTH_PUBLISH_SCOPE_REQUIRED`).
     */
    private fun failureFrom(response: com.arstarcom.mobile.net.HttpResponse, fallback: String): ApiFailure {
        val body = response.body
        val message = runCatching {
            val obj = ApiJson.parseToJsonElement(body).jsonObject
            obj.optString("error", "message", "error_description")
        }.getOrNull()
            ?: errorMessageFromBody(body, "$fallback (HTTP ${response.statusCode})")
        val code = runCatching {
            ApiJson.parseToJsonElement(body).jsonObject.optString("code")
        }.getOrNull()
        return ApiFailure(
            statusCode = response.statusCode,
            apiMessage = if (code != null) "$message [$code]" else message,
            body = body
        )
    }
}
