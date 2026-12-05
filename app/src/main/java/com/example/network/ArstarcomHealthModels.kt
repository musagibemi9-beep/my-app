package com.example.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HealthCheckStatus(
    val ok: Boolean = false
)

@Serializable
data class ProductionChecks(
    val schema: HealthCheckStatus = HealthCheckStatus(),
    val brands: HealthCheckStatus = HealthCheckStatus(),
    val content: HealthCheckStatus = HealthCheckStatus(),
    val socialAccounts: HealthCheckStatus = HealthCheckStatus(),
    val learning: HealthCheckStatus = HealthCheckStatus(),
    val analytics: HealthCheckStatus = HealthCheckStatus(),
    val operationalEvents: HealthCheckStatus = HealthCheckStatus()
) {
    fun asNamedList(): List<Pair<String, Boolean>> = listOf(
        "Database Schema" to schema.ok,
        "Brands" to brands.ok,
        "Content" to content.ok,
        "Social Accounts" to socialAccounts.ok,
        "BrandMind Learning" to learning.ok,
        "Analytics" to analytics.ok,
        "Operational Events" to operationalEvents.ok
    )
}

@Serializable
data class WorkerHealth(
    val key: String = "",
    val ok: Boolean = false,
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
    val checks: ProductionChecks = ProductionChecks(),
    val workers: List<WorkerHealth> = emptyList(),
    val incidents: IncidentsSummary = IncidentsSummary(),
    val responseTimeMs: Long? = null,
    val checkedAt: String? = null
)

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
