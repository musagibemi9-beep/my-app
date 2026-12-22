package com.example.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class CheckIndicatorState {
    PASSING,
    FAILING,
    UNAVAILABLE
}

@Serializable
data class HealthCheckStatus(
    val ok: Boolean? = null
) {
    fun toIndicatorState(): CheckIndicatorState = when (ok) {
        true -> CheckIndicatorState.PASSING
        false -> CheckIndicatorState.FAILING
        null -> CheckIndicatorState.UNAVAILABLE
    }
}

@Serializable
data class ProductionChecks(
    val schema: HealthCheckStatus? = null,
    val brands: HealthCheckStatus? = null,
    val content: HealthCheckStatus? = null,
    val socialAccounts: HealthCheckStatus? = null,
    val learning: HealthCheckStatus? = null,
    val analytics: HealthCheckStatus? = null,
    val operationalEvents: HealthCheckStatus? = null
) {
    fun asThreeStateList(): List<Pair<String, CheckIndicatorState>> = listOf(
        "Database Schema" to (schema?.toIndicatorState() ?: CheckIndicatorState.UNAVAILABLE),
        "Brands" to (brands?.toIndicatorState() ?: CheckIndicatorState.UNAVAILABLE),
        "Content" to (content?.toIndicatorState() ?: CheckIndicatorState.UNAVAILABLE),
        "Social Accounts" to (socialAccounts?.toIndicatorState() ?: CheckIndicatorState.UNAVAILABLE),
        "BrandMind Learning" to (learning?.toIndicatorState() ?: CheckIndicatorState.UNAVAILABLE),
        "Analytics" to (analytics?.toIndicatorState() ?: CheckIndicatorState.UNAVAILABLE),
        "Operational Events" to (operationalEvents?.toIndicatorState() ?: CheckIndicatorState.UNAVAILABLE)
    )
}

@Serializable
data class WorkerHealth(
    val key: String = "",
    val ok: Boolean? = null,
    val status: String = "unknown",
    val lastSucceededAt: String? = null,
    val ageMs: Long? = null,
    val maxAgeMs: Long? = null,
    val lastDurationMs: Long? = null
)

@Serializable
data class IncidentsSummary(
    val open: Int = 0,
    val critical: Int = 0,
    val error: Int = 0,
    val warning: Int = 0,
    val latestAt: String? = null
)

@Serializable
data class ProductionHealthResponse(
    val status: String = "unknown",
    val service: String = "brandmind",
    val environment: String = "production",
    val commit: String = "",
    val checks: ProductionChecks? = null,
    val workers: List<WorkerHealth>? = null,
    val incidents: IncidentsSummary? = null,
    val responseTimeMs: Long? = null,
    val checkedAt: String? = null
) {
    val isDegraded: Boolean
        get() = status.equals("degraded", ignoreCase = true)

    val isHealthy: Boolean
        get() = status.equals("ok", ignoreCase = true) || status.equals("healthy", ignoreCase = true)
}

@Serializable
data class McpHealthResponse(
    val name: String = "",
    val endpoint: String = "",
    val protocol: String = "",
    val transport: String = "",
    val status: String = "unknown"
)

@Serializable
data class OAuthServerMetadata(
    val issuer: String = "",
    @SerialName("authorization_endpoint") val authorizationEndpoint: String = "",
    @SerialName("token_endpoint") val tokenEndpoint: String = "",
    @SerialName("registration_endpoint") val registrationEndpoint: String = "",
    @SerialName("scopes_supported") val scopesSupported: List<String> = emptyList(),
    @SerialName("code_challenge_methods_supported") val codeChallengeMethods: List<String> = emptyList()
)

data class LiveProductionSnapshot(
    val baseUrl: String,
    val health: ProductionHealthResponse,
    val mcp: McpHealthResponse?,
    val oauth: OAuthServerMetadata?,
    val fetchedAtEpochMs: Long
)

sealed interface BackendSnapshotState {
    data object Idle : BackendSnapshotState
    data object Loading : BackendSnapshotState
    data class Ready(val snapshot: LiveProductionSnapshot) : BackendSnapshotState
    data class Error(val message: String) : BackendSnapshotState
}
