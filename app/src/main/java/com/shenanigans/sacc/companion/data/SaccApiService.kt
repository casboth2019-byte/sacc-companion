package com.shenanigans.sacc.companion.data

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

data class TrafficLightResponse(
    @SerializedName("color") val color: String,
    @SerializedName("summary") val summary: String,
    @SerializedName("issues") val issues: List<String> = emptyList(),
    @SerializedName("pendingApprovals") val pendingApprovals: Int = 0
)

data class AutoPilotStateDto(
    @SerializedName("enabled") val enabled: Boolean = false,
    @SerializedName("idleMinutesRequired") val idleMinutesRequired: Int = 10,
    @SerializedName("gamingDndAutoEconomy") val gamingDndAutoEconomy: Boolean = true,
    @SerializedName("snoozeUntilUtc") val snoozeUntilUtc: String? = null,
    @SerializedName("favorites") val favorites: List<String> = emptyList()
)

data class AutoPilotStatusResponse(
    @SerializedName("state") val state: AutoPilotStateDto = AutoPilotStateDto(),
    @SerializedName("idleSeconds") val idleSeconds: Int = 0,
    @SerializedName("isIdle") val isIdle: Boolean = false,
    @SerializedName("snoozed") val snoozed: Boolean = false
)

data class AutoPilotToggleRequest(
    @SerializedName("enabled") val enabled: Boolean,
    @SerializedName("idleMinutesRequired") val idleMinutesRequired: Int = 10,
    @SerializedName("gamingDndAutoEconomy") val gamingDndAutoEconomy: Boolean = true
)

data class SnoozeRequest(
    @SerializedName("preset") val preset: String
)

data class UndoEntryDto(
    @SerializedName("entryId") val entryId: String,
    @SerializedName("category") val category: String,
    @SerializedName("summary") val summary: String,
    @SerializedName("createdUtc") val createdUtc: String,
    @SerializedName("expiresUtc") val expiresUtc: String,
    @SerializedName("restored") val restored: Boolean
)

data class UndoListResponse(
    @SerializedName("retentionDays") val retentionDays: Int = 14,
    @SerializedName("entries") val entries: List<UndoEntryDto> = emptyList()
)

data class UndoRestoreResponse(
    @SerializedName("ok") val ok: Boolean,
    @SerializedName("message") val message: String
)

data class WorkerDto(
    @SerializedName("id") val id: String,
    @SerializedName("label") val label: String,
    @SerializedName("description") val description: String
)

data class UnifiedSearchResponse(
    @SerializedName("query") val query: String = "",
    @SerializedName("totalWorkers") val totalWorkers: Int = 0,
    @SerializedName("workers") val workers: List<WorkerDto> = emptyList()
)

data class PlainFeedItemDto(
    @SerializedName("sentence") val sentence: String,
    @SerializedName("level") val level: String
)

data class PlainFeedResponse(
    @SerializedName("items") val items: List<PlainFeedItemDto> = emptyList()
)

data class ApprovalDto(
    @SerializedName("approvalId") val approvalId: String,
    @SerializedName("operation") val operation: String,
    @SerializedName("workerId") val workerId: String,
    @SerializedName("riskDescription") val riskDescription: String,
    @SerializedName("status") val status: String,
    @SerializedName("operationFingerprint") val operationFingerprint: String
)

data class ApprovalDecisionRequest(
    @SerializedName("decision") val decision: String,
    @SerializedName("operationFingerprint") val operationFingerprint: String,
    @SerializedName("biometricVerified") val biometricVerified: Boolean
)

data class PairingExchangeRequest(
    @SerializedName("pairingCode") val pairingCode: String,
    @SerializedName("deviceName") val deviceName: String
)

data class PairingExchangeResponse(
    @SerializedName("ok") val ok: Boolean,
    @SerializedName("deviceId") val deviceId: String = "",
    @SerializedName("deviceToken") val deviceToken: String = "",
    @SerializedName("csrfToken") val csrfToken: String = "",
    @SerializedName("error") val error: String? = null
)

data class CommandExecuteRequest(
    @SerializedName("command") val command: String
)

data class GenericOkResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("message") val message: String? = null
)

interface SaccApiService {
    @GET("/api/v1/health/traffic-light")
    suspend fun getTrafficLight(): Response<TrafficLightResponse>

    @GET("/api/v1/autopilot/status")
    suspend fun getAutoPilotStatus(): Response<AutoPilotStatusResponse>

    @POST("/api/v1/autopilot/toggle")
    suspend fun toggleAutoPilot(@Body body: AutoPilotToggleRequest): Response<GenericOkResponse>

    @POST("/api/v1/snooze")
    suspend fun setSnooze(@Body body: SnoozeRequest): Response<GenericOkResponse>

    @GET("/api/v1/undo/list")
    suspend fun listUndo(): Response<UndoListResponse>

    @POST("/api/v1/undo/{id}/restore")
    suspend fun restoreUndo(@Path("id") id: String): Response<UndoRestoreResponse>

    @GET("/api/v1/search/unified")
    suspend fun searchUnified(@Query("q") q: String = ""): Response<UnifiedSearchResponse>

    @GET("/api/v1/activity/plain-feed")
    suspend fun getPlainFeed(): Response<PlainFeedResponse>

    @POST("/api/v1/command/execute")
    suspend fun executeCommand(@Body body: CommandExecuteRequest): Response<GenericOkResponse>

    @POST("/api/v1/mobile/pair/exchange")
    suspend fun exchangePairing(@Body body: PairingExchangeRequest): Response<PairingExchangeResponse>
}
