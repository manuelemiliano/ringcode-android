package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// --- A. Autenticación y Dispositivo ---

@JsonClass(generateAdapter = true)
data class RegisterRequest(
    val email: String,
    val password: String,
    val name: String
)

@JsonClass(generateAdapter = true)
data class VerifyEmailRequest(
    val email: String,
    val code: String,
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "fcm_token") val fcmToken: String
)

@JsonClass(generateAdapter = true)
data class ResendVerificationRequest(
    val email: String
)

@JsonClass(generateAdapter = true)
data class LoginRequest(
    val email: String,
    val password: String,
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "fcm_token") val fcmToken: String
)

@JsonClass(generateAdapter = true)
data class ForgotPasswordRequest(
    val email: String
)

@JsonClass(generateAdapter = true)
data class ResetPasswordRequest(
    val email: String,
    val code: String,
    val password: String
)

@JsonClass(generateAdapter = true)
data class FcmTokenRequest(
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "fcm_token") val fcmToken: String
)

@JsonClass(generateAdapter = true)
data class UserDto(
    val id: Long = 0,
    val name: String = "",
    val email: String = "",
    @Json(name = "email_verified_at") val emailVerifiedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class AuthResponse(
    @Json(name = "access_token") val accessToken: String,
    val user: UserDto
)

@JsonClass(generateAdapter = true)
data class MessageResponse(
    val message: String? = null
)

// --- B. Gestión de Timbres, QR, Geovalla y Pausa ---

@JsonClass(generateAdapter = true)
data class QrStyleConfig(
    @Json(name = "fg_color") val fgColor: String = "#0F172A",
    @Json(name = "bg_color") val bgColor: String = "#FFFFFF",
    @Json(name = "accent_color") val accentColor: String = "#0D9488",
    @Json(name = "frame_style") val frameStyle: String = "architectural", // architectural | brass | minimal | condominium
    @Json(name = "dot_style") val dotStyle: String = "rounded", // square | rounded | dots
    @Json(name = "header_text") val headerText: String = "TIMBRE DIGITAL",
    @Json(name = "footer_text") val footerText: String = "Escanea para tocar el timbre"
)

@JsonClass(generateAdapter = true)
data class DoorbellDto(
    val uuid: String,
    val name: String,
    val type: String = "individual", // individual | condominium
    @Json(name = "asset_category") val assetCategory: String = "house", // house | apartment | office | vehicle | object | flyer
    val role: String = "owner", // owner | member
    @Json(name = "qr_hash") val qrHash: String = "",
    @Json(name = "qr_url") val qrUrl: String = "",
    @Json(name = "geofence_enabled") val geofenceEnabled: Boolean = false,
    val lat: Double? = null,
    val lng: Double? = null,
    @Json(name = "radius_meters") val radiusMeters: Int = 80,
    @Json(name = "is_paused") val isPaused: Boolean = false,
    @Json(name = "paused_until") val pausedUntil: String? = null,
    @Json(name = "pause_message") val pauseMessage: String? = null,
    @Json(name = "members_count") val membersCount: Int = 1,
    @Json(name = "units_count") val unitsCount: Int = 0,
    @Json(name = "qr_style_config") val qrStyleConfig: QrStyleConfig? = null
)

@JsonClass(generateAdapter = true)
data class CreateDoorbellRequest(
    val name: String,
    val type: String,
    @Json(name = "asset_category") val assetCategory: String,
    @Json(name = "geofence_enabled") val geofenceEnabled: Boolean,
    val lat: Double? = null,
    val lng: Double? = null,
    @Json(name = "radius_meters") val radiusMeters: Int = 80,
    @Json(name = "qr_style_config") val qrStyleConfig: QrStyleConfig = QrStyleConfig()
)

@JsonClass(generateAdapter = true)
data class PauseDoorbellRequest(
    @Json(name = "duration_preset") val durationPreset: String, // 2h | 8h | 1w | indefinite | custom
    @Json(name = "paused_until") val pausedUntil: String? = null,
    @Json(name = "pause_message") val pauseMessage: String
)

// --- C. Condominios (Unidades Interiores) ---

@JsonClass(generateAdapter = true)
data class CondoUnitDto(
    @Json(name = "unit_uuid") val unitUuid: String,
    @Json(name = "unit_label") val unitLabel: String,
    @Json(name = "owner_email") val ownerEmail: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateUnitRequest(
    @Json(name = "unit_label") val unitLabel: String,
    @Json(name = "owner_email") val ownerEmail: String
)

// --- D. Miembros e Invitaciones ---

@JsonClass(generateAdapter = true)
data class MemberDto(
    @Json(name = "user_id") val userId: Long,
    val name: String,
    val email: String,
    val role: String = "member", // owner | member
    @Json(name = "joined_at") val joinedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class InviteEmailRequest(
    val email: String
)

@JsonClass(generateAdapter = true)
data class InviteCodeResponse(
    val code: String,
    @Json(name = "expires_at") val expiresAt: String
)

@JsonClass(generateAdapter = true)
data class RedeemCodeRequest(
    val code: String
)

@JsonClass(generateAdapter = true)
data class InvitationDto(
    val id: Long,
    @Json(name = "doorbell_uuid") val doorbellUuid: String = "",
    @Json(name = "doorbell_name") val doorbellName: String,
    @Json(name = "doorbell_type") val doorbellType: String = "individual",
    @Json(name = "asset_category") val assetCategory: String = "house",
    @Json(name = "inviter_name") val inviterName: String = "",
    @Json(name = "inviter_email") val inviterEmail: String = "",
    @Json(name = "created_at") val createdAt: String = ""
)

// --- E. Llamadas y Señalización WebRTC ---

@JsonClass(generateAdapter = true)
data class IceServerDto(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null
)

@JsonClass(generateAdapter = true)
data class IceServersResponse(
    @Json(name = "iceServers") val iceServers: List<IceServerDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SignalPayloadDto(
    val type: String? = null,
    val sdp: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null
)

@JsonClass(generateAdapter = true)
data class CallSignalRequest(
    val type: String, // offer | answer | ice-candidate
    val payload: SignalPayloadDto
)

@JsonClass(generateAdapter = true)
data class CallLogDto(
    @Json(name = "call_uuid") val callUuid: String,
    @Json(name = "doorbell_uuid") val doorbellUuid: String = "",
    @Json(name = "doorbell_name") val doorbellName: String = "",
    @Json(name = "unit_label") val unitLabel: String? = null,
    val status: String = "missed", // answered | missed | rejected | cancelled
    @Json(name = "started_at") val startedAt: String = "",
    @Json(name = "ended_at") val endedAt: String? = null,
    @Json(name = "duration_seconds") val durationSeconds: Int = 0,
    @Json(name = "answered_by_name") val answeredByName: String? = null,
    @Json(name = "snapshot_url") val snapshotUrl: String? = null,
    @Json(name = "caller_id") val callerId: String? = null,
    @Json(name = "caller_label") val callerLabel: String? = null
)

@JsonClass(generateAdapter = true)
data class PaginatedLogsResponse(
    val data: List<CallLogDto> = emptyList(),
    @Json(name = "current_page") val currentPage: Int = 1,
    @Json(name = "last_page") val lastPage: Int = 1
)

// --- F. Endpoints Públicos (Visitante) ---

@JsonClass(generateAdapter = true)
data class PublicUnitDto(
    @Json(name = "unit_uuid") val unitUuid: String,
    @Json(name = "unit_label") val unitLabel: String
)

@JsonClass(generateAdapter = true)
data class PublicQrResponse(
    val name: String,
    val type: String = "individual",
    @Json(name = "asset_category") val assetCategory: String = "house",
    @Json(name = "is_paused") val isPaused: Boolean = false,
    @Json(name = "pause_message") val pauseMessage: String? = null,
    @Json(name = "paused_until") val pausedUntil: String? = null,
    @Json(name = "geofence_enabled") val geofenceEnabled: Boolean = false,
    val lat: Double? = null,
    val lng: Double? = null,
    @Json(name = "radius_meters") val radiusMeters: Int = 80,
    val units: List<PublicUnitDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class InitiateCallResponse(
    @Json(name = "call_uuid") val callUuid: String,
    @Json(name = "visitor_token") val visitorToken: String,
    @Json(name = "ice_servers") val iceServers: List<IceServerDto> = emptyList()
)

// --- Incoming Call Payload (Push / Reverb) ---

data class IncomingCallPayload(
    val callUuid: String,
    val doorbellUuid: String,
    val doorbellName: String,
    val unitLabel: String? = null,
    val snapshotUrl: String? = null,
    val localSnapshotPath: String? = null,
    val geofenceVerified: Boolean = false,
    val distanceMeters: Int? = null,
    val callerId: String? = null,
    val callerLabel: String? = null,
    val receivedAtMillis: Long = System.currentTimeMillis()
)

// --- Reverb Broadcasting Auth ---

@JsonClass(generateAdapter = true)
data class BroadcastingAuthRequest(
    @Json(name = "socket_id") val socketId: String,
    @Json(name = "channel_name") val channelName: String
)

@JsonClass(generateAdapter = true)
data class BroadcastingAuthResponse(
    val auth: String
)
