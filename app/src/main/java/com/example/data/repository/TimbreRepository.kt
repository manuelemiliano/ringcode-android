package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.BlockedCallerEntity
import com.example.data.local.CallLogEntity
import com.example.data.local.DoorbellCacheEntity
import com.example.data.local.SessionConfig
import com.example.data.local.SessionStore
import com.example.data.model.AuthResponse
import com.example.data.model.CallLogDto
import com.example.data.model.CallSignalRequest
import com.example.data.model.CondoUnitDto
import com.example.data.model.CreateDoorbellRequest
import com.example.data.model.CreateUnitRequest
import com.example.data.model.DoorbellDto
import com.example.data.model.FcmTokenRequest
import com.example.data.model.ForgotPasswordRequest
import com.example.data.model.IceServerDto
import com.example.data.model.InitiateCallResponse
import com.example.data.model.InvitationDto
import com.example.data.model.InviteCodeResponse
import com.example.data.model.InviteEmailRequest
import com.example.data.model.LoginRequest
import com.example.data.model.MemberDto
import com.example.data.model.PauseDoorbellRequest
import com.example.data.model.PublicQrResponse
import com.example.data.model.QrStyleConfig
import com.example.data.model.RedeemCodeRequest
import com.example.data.model.RegisterRequest
import com.example.data.model.ResendVerificationRequest
import com.example.data.model.ResetPasswordRequest
import com.example.data.model.SignalPayloadDto
import com.example.data.model.UserDto
import com.example.data.model.VerifyEmailRequest
import com.example.data.remote.TimbreApiService
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import retrofit2.Response
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class ApiResult<out T> {
    data class Success<T>(val data: T, val httpCode: Int = 200) : ApiResult<T>()
    data class Error(val message: String, val httpCode: Int? = null) : ApiResult<Nothing>()
}

class TimbreRepository(
    private val context: Context,
    private val api: TimbreApiService,
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val db: AppDatabase,
    val sessionStore: SessionStore
) {
    private val qrStyleAdapter = moshi.adapter(QrStyleConfig::class.java)

    val sessionFlow: Flow<SessionConfig> = sessionStore.sessionFlow

    val cachedDoorbellsFlow: Flow<List<DoorbellDto>> = db.doorbellCacheDao().observeAll().map { entities ->
        entities.map { it.toDto() }
    }

    val localCallLogsFlow: Flow<List<CallLogEntity>> = db.callLogDao().observeAllLogs()

    val blockedCallersFlow: Flow<List<BlockedCallerEntity>> = db.blockedCallerDao().observeAll()

    suspend fun isCallerBlocked(callerId: String?): Boolean {
        if (callerId.isNullOrBlank()) return false
        return db.blockedCallerDao().isBlocked(callerId)
    }

    suspend fun blockCaller(callerId: String, label: String, doorbellName: String) {
        if (callerId.isBlank()) return
        db.blockedCallerDao().upsert(
            BlockedCallerEntity(
                callerId = callerId.trim(),
                label = label.ifBlank { "Visitante" },
                doorbellName = doorbellName.ifBlank { "Timbre QR" }
            )
        )
    }

    suspend fun unblockCaller(callerId: String) {
        db.blockedCallerDao().deleteById(callerId)
    }

    fun observeLogsForDoorbell(doorbellUuid: String): Flow<List<CallLogEntity>> =
        db.callLogDao().observeLogsForDoorbell(doorbellUuid)

    // --- A. Autenticación y Dispositivo ---

    suspend fun register(name: String, email: String, password: String): ApiResult<String> =
        safeCall { api.register(RegisterRequest(email = email.trim(), password = password, name = name.trim())) }
            .let { result ->
                when (result) {
                    is ApiResult.Success -> ApiResult.Success(result.data.message ?: "Código de verificación enviado a tu correo.", result.httpCode)
                    is ApiResult.Error -> result
                }
            }

    suspend fun verifyEmail(email: String, code: String, fcmToken: String): ApiResult<AuthResponse> {
        val deviceId = sessionStore.ensureDeviceId()
        val res = safeCall {
            api.verifyEmail(
                VerifyEmailRequest(
                    email = email.trim(),
                    code = code.trim(),
                    deviceId = deviceId,
                    fcmToken = fcmToken
                )
            )
        }
        if (res is ApiResult.Success) {
            sessionStore.saveSession(
                token = res.data.accessToken,
                userId = res.data.user.id,
                name = res.data.user.name,
                email = res.data.user.email
            )
        }
        return res
    }

    suspend fun resendVerification(email: String): ApiResult<String> =
        safeCall { api.resendVerification(ResendVerificationRequest(email.trim())) }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Código reenviado.")
                is ApiResult.Error -> res
            }
        }

    suspend fun login(email: String, password: String, fcmToken: String): ApiResult<AuthResponse> {
        val deviceId = sessionStore.ensureDeviceId()
        val res = safeCall {
            api.login(
                LoginRequest(
                    email = email.trim(),
                    password = password,
                    deviceId = deviceId,
                    fcmToken = fcmToken
                )
            )
        }
        if (res is ApiResult.Success) {
            sessionStore.saveSession(
                token = res.data.accessToken,
                userId = res.data.user.id,
                name = res.data.user.name,
                email = res.data.user.email
            )
        }
        return res
    }

    suspend fun forgotPassword(email: String): ApiResult<String> =
        safeCall { api.forgotPassword(ForgotPasswordRequest(email.trim())) }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Código de recuperación enviado.")
                is ApiResult.Error -> res
            }
        }

    suspend fun resetPassword(email: String, code: String, newPassword: String): ApiResult<String> =
        safeCall {
            api.resetPassword(ResetPasswordRequest(email.trim(), code.trim(), newPassword))
        }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Contraseña restablecida correctamente.")
                is ApiResult.Error -> res
            }
        }

    suspend fun logout(): ApiResult<Unit> {
        runCatching { api.logout() }
        sessionStore.clearSession()
        db.doorbellCacheDao().clearAll()
        return ApiResult.Success(Unit, 204)
    }

    suspend fun updateFcmToken(fcmToken: String): ApiResult<String> {
        val deviceId = sessionStore.ensureDeviceId()
        sessionStore.saveFcmToken(fcmToken)
        return safeCall { api.updateFcmToken(FcmTokenRequest(deviceId, fcmToken.trim())) }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Token FCM sincronizado.")
                is ApiResult.Error -> res
            }
        }
    }

    suspend fun fetchProfile(): ApiResult<UserDto> {
        val res = safeCall { api.getProfile() }
        if (res is ApiResult.Success) {
            sessionStore.updateUserProfile(res.data.id, res.data.name, res.data.email)
        }
        return res
    }

    // --- B. Gestión de Timbres, QR, Geovalla y Pausa ---

    suspend fun fetchDoorbells(roleFilter: String? = null): ApiResult<List<DoorbellDto>> {
        val res = safeCall { api.getDoorbells(roleFilter) }
        if (res is ApiResult.Success && roleFilter == null) {
            db.doorbellCacheDao().clearAll()
            db.doorbellCacheDao().upsertAll(res.data.map { it.toEntity() })
        }
        return res
    }

    suspend fun fetchDoorbellDetail(uuid: String): ApiResult<DoorbellDto> {
        val res = safeCall { api.getDoorbell(uuid) }
        if (res is ApiResult.Success) {
            db.doorbellCacheDao().upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun getCachedDoorbell(uuid: String): DoorbellDto? =
        db.doorbellCacheDao().getByUuid(uuid)?.toDto()

    suspend fun createDoorbell(request: CreateDoorbellRequest): ApiResult<DoorbellDto> {
        val res = safeCall { api.createDoorbell(request) }
        if (res is ApiResult.Success) {
            db.doorbellCacheDao().upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun updateDoorbell(uuid: String, request: CreateDoorbellRequest): ApiResult<DoorbellDto> {
        val res = safeCall { api.updateDoorbell(uuid, request) }
        if (res is ApiResult.Success) {
            db.doorbellCacheDao().upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun deleteDoorbell(uuid: String): ApiResult<Unit> {
        val res = safeUnitCall { api.deleteDoorbell(uuid) }
        if (res is ApiResult.Success) {
            db.doorbellCacheDao().deleteByUuid(uuid)
        }
        return res
    }

    suspend fun pauseDoorbell(uuid: String, request: PauseDoorbellRequest): ApiResult<DoorbellDto> {
        val res = safeCall { api.pauseDoorbell(uuid, request) }
        if (res is ApiResult.Success) {
            db.doorbellCacheDao().upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun resumeDoorbell(uuid: String): ApiResult<DoorbellDto> {
        val res = safeCall { api.resumeDoorbell(uuid) }
        if (res is ApiResult.Success) {
            db.doorbellCacheDao().upsert(res.data.toEntity())
        }
        return res
    }

    // --- C. Condominios ---

    suspend fun fetchUnits(doorbellUuid: String): ApiResult<List<CondoUnitDto>> =
        safeCall { api.getUnits(doorbellUuid) }

    suspend fun createUnit(doorbellUuid: String, label: String, ownerEmail: String): ApiResult<CondoUnitDto> =
        safeCall { api.createUnit(doorbellUuid, CreateUnitRequest(label.trim(), ownerEmail.trim())) }

    suspend fun deleteUnit(doorbellUuid: String, unitUuid: String): ApiResult<Unit> =
        safeUnitCall { api.deleteUnit(doorbellUuid, unitUuid) }

    // --- D. Miembros e Invitaciones ---

    suspend fun fetchMembers(doorbellUuid: String): ApiResult<List<MemberDto>> =
        safeCall { api.getMembers(doorbellUuid) }

    suspend fun inviteMemberByEmail(doorbellUuid: String, email: String): ApiResult<String> =
        safeCall { api.inviteMemberByEmail(doorbellUuid, InviteEmailRequest(email.trim())) }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Invitación enviada por correo.")
                is ApiResult.Error -> res
            }
        }

    suspend fun generateInviteCode(doorbellUuid: String): ApiResult<InviteCodeResponse> =
        safeCall { api.generateInviteCode(doorbellUuid) }

    suspend fun redeemInviteCode(code: String): ApiResult<DoorbellDto> {
        val res = safeCall { api.redeemInviteCode(RedeemCodeRequest(code.trim().uppercase())) }
        if (res is ApiResult.Success) {
            db.doorbellCacheDao().upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun fetchInvitations(): ApiResult<List<InvitationDto>> =
        safeCall { api.getInvitations() }

    suspend fun acceptInvitation(id: Long): ApiResult<String> =
        safeCall { api.acceptInvitation(id) }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Acceso aceptado.")
                is ApiResult.Error -> res
            }
        }

    suspend fun rejectInvitation(id: Long): ApiResult<Unit> =
        safeUnitCall { api.rejectInvitation(id) }

    suspend fun removeMember(doorbellUuid: String, userId: Long): ApiResult<Unit> =
        safeUnitCall { api.removeMember(doorbellUuid, userId) }

    // --- E. Llamadas, Señalización y Bitácora Local ---

    suspend fun fetchIceServers(): ApiResult<List<IceServerDto>> =
        safeCall { api.getIceServers() }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.iceServers)
                is ApiResult.Error -> res
            }
        }

    suspend fun answerCall(callUuid: String): ApiResult<String> =
        safeCall { api.answerCall(callUuid) }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Llamada tomada en exclusiva.", res.httpCode)
                is ApiResult.Error -> {
                    if (res.httpCode == 409) {
                        ApiResult.Error("Otro miembro ya contestó esta llamada en exclusiva.", 409)
                    } else {
                        res
                    }
                }
            }
        }

    suspend fun rejectCall(callUuid: String): ApiResult<Unit> =
        safeUnitCall { api.rejectCall(callUuid) }

    suspend fun sendResidentSignal(callUuid: String, type: String, payload: SignalPayloadDto): ApiResult<Unit> =
        safeUnitCall { api.sendResidentSignal(callUuid, CallSignalRequest(type, payload)) }

    suspend fun endCall(callUuid: String): ApiResult<String> =
        safeCall { api.endCall(callUuid) }.let { res ->
            when (res) {
                is ApiResult.Success -> ApiResult.Success(res.data.message ?: "Llamada finalizada.")
                is ApiResult.Error -> res
            }
        }

    suspend fun syncDoorbellLogs(doorbellUuid: String, doorbellName: String, page: Int = 1): ApiResult<List<CallLogDto>> {
        val res = safeCall { api.getDoorbellLogs(doorbellUuid, page) }
        if (res is ApiResult.Success) {
            val entities = res.data.data.map { dto ->
                val existing = db.callLogDao().getByUuid(dto.callUuid)
                CallLogEntity(
                    callUuid = dto.callUuid,
                    doorbellUuid = dto.doorbellUuid.ifBlank { doorbellUuid },
                    doorbellName = dto.doorbellName.ifBlank { doorbellName },
                    unitLabel = dto.unitLabel,
                    status = dto.status,
                    startedAt = dto.startedAt,
                    endedAt = dto.endedAt,
                    durationSeconds = dto.durationSeconds,
                    answeredByName = dto.answeredByName,
                    remoteSnapshotUrl = dto.snapshotUrl,
                    localSnapshotPath = existing?.localSnapshotPath,
                    localRecordingPath = existing?.localRecordingPath,
                    recordingSizeBytes = existing?.recordingSizeBytes ?: 0L,
                    updatedAtMillis = existing?.updatedAtMillis ?: System.currentTimeMillis()
                )
            }
            db.callLogDao().upsertAll(entities)
            return ApiResult.Success(res.data.data)
        }
        return when (res) {
            is ApiResult.Error -> res
            is ApiResult.Success -> ApiResult.Success(emptyList())
        }
    }

    suspend fun recordIncomingOrActiveLog(
        callUuid: String,
        doorbellUuid: String,
        doorbellName: String,
        unitLabel: String?,
        status: String,
        remoteSnapshotUrl: String? = null,
        localSnapshotPath: String? = null,
        answeredByName: String? = null,
        durationSeconds: Int = 0,
        callerId: String? = null,
        callerLabel: String? = null
    ) {
        val existing = db.callLogDao().getByUuid(callUuid)
        val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())
        db.callLogDao().upsert(
            CallLogEntity(
                callUuid = callUuid,
                doorbellUuid = doorbellUuid,
                doorbellName = doorbellName,
                unitLabel = unitLabel ?: existing?.unitLabel,
                status = status,
                startedAt = existing?.startedAt ?: isoNow,
                endedAt = if (status != "ringing") isoNow else existing?.endedAt,
                durationSeconds = maxOf(durationSeconds, existing?.durationSeconds ?: 0),
                answeredByName = answeredByName ?: existing?.answeredByName,
                remoteSnapshotUrl = remoteSnapshotUrl ?: existing?.remoteSnapshotUrl,
                localSnapshotPath = localSnapshotPath ?: existing?.localSnapshotPath,
                localRecordingPath = existing?.localRecordingPath,
                recordingSizeBytes = existing?.recordingSizeBytes ?: 0L,
                callerId = callerId ?: existing?.callerId,
                callerLabel = callerLabel ?: existing?.callerLabel,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun attachLocalRecording(callUuid: String, file: File, durationSeconds: Int) {
        db.callLogDao().updateLocalRecording(
            callUuid = callUuid,
            path = file.absolutePath,
            sizeBytes = file.length(),
            durationSeconds = durationSeconds
        )
    }

    suspend fun downloadSnapshotLocally(callUuid: String, remoteUrl: String): ApiResult<File> =
        withContext(Dispatchers.IO) {
            val validated = SessionStore.normalizeHttpUrl(remoteUrl)?.removeSuffix("/")
                ?: return@withContext ApiResult.Error("URL de fotografía inválida.")
            val safeId = callUuid.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val baseDir = File(context.filesDir, "snapshots").apply { mkdirs() }
            val targetFile = File(baseDir, "$safeId.jpg")
            if (!targetFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator)) {
                return@withContext ApiResult.Error("Ruta de archivo no permitida.")
            }
            runCatching {
                val request = Request.Builder().url(validated).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext ApiResult.Error("No se pudo descargar la foto (${response.code}).", response.code)
                    }
                    val bytes = response.body?.bytes()
                        ?: return@withContext ApiResult.Error("Fotografía vacía.")
                    targetFile.writeBytes(bytes)
                }
                db.callLogDao().updateLocalSnapshotPath(callUuid, targetFile.absolutePath)
                ApiResult.Success(targetFile)
            }.getOrElse {
                ApiResult.Error("Error al descargar fotografía: ${it.localizedMessage ?: "sin conexión"}")
            }
        }

    suspend fun deleteLocalLog(callUuid: String) = withContext(Dispatchers.IO) {
        val log = db.callLogDao().getByUuid(callUuid)
        log?.localSnapshotPath?.let { runCatching { File(it).delete() } }
        log?.localRecordingPath?.let { runCatching { File(it).delete() } }
        db.callLogDao().deleteByUuid(callUuid)
    }

    // --- F. Endpoints Públicos (Visitante) ---

    suspend fun resolvePublicQr(qrHash: String): ApiResult<PublicQrResponse> =
        safeCall { api.resolvePublicQr(qrHash.trim()) }

    suspend fun initiatePublicCall(
        qrHash: String,
        unitUuid: String?,
        lat: Double?,
        lng: Double?,
        snapshotFile: File?
    ): ApiResult<InitiateCallResponse> {
        val textPlain = "text/plain".toMediaType()
        val qrPart = qrHash.trim().toRequestBody(textPlain)
        val unitPart = unitUuid?.takeIf { it.isNotBlank() }?.toRequestBody(textPlain)
        val latPart = lat?.toString()?.toRequestBody(textPlain)
        val lngPart = lng?.toString()?.toRequestBody(textPlain)
        val filePart = snapshotFile?.takeIf { it.exists() }?.let { file ->
            MultipartBody.Part.createFormData(
                name = "snapshot",
                filename = "visitor_snapshot.jpg",
                body = file.asRequestBody("image/jpeg".toMediaType())
            )
        }
        val res = safeCall {
            api.initiatePublicCall(
                qrHash = qrPart,
                unitUuid = unitPart,
                lat = latPart,
                lng = lngPart,
                snapshot = filePart
            )
        }
        return when (res) {
            is ApiResult.Success -> res
            is ApiResult.Error -> when (res.httpCode) {
                403 -> ApiResult.Error("Fuera del radio de geovalla permitido. Acércate físicamente al timbre.", 403)
                423 -> ApiResult.Error("Este timbre se encuentra temporalmente en Modo Pausa.", 423)
                else -> res
            }
        }
    }

    suspend fun sendVisitorSignal(
        callUuid: String,
        visitorToken: String,
        type: String,
        payload: SignalPayloadDto
    ): ApiResult<Unit> = safeUnitCall {
        api.sendVisitorSignal(callUuid, visitorToken, CallSignalRequest(type, payload))
    }

    suspend fun cancelPublicCall(callUuid: String, visitorToken: String): ApiResult<Unit> =
        safeUnitCall { api.cancelPublicCall(callUuid, visitorToken) }

    // --- Helpers ---

    private suspend fun <T> safeCall(block: suspend () -> Response<T>): ApiResult<T> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = block()
                if (response.isSuccessful) {
                    val body = response.body()
                    if (body != null) {
                        ApiResult.Success(body, response.code())
                    } else {
                        ApiResult.Error("Respuesta vacía del servidor (${response.code()}).", response.code())
                    }
                } else {
                    ApiResult.Error(parseErrorMessage(response), response.code())
                }
            }.getOrElse { ex ->
                ApiResult.Error("Error de conexión con el servidor API: ${ex.localizedMessage ?: "verifica la URL y conexión"}")
            }
        }

    private suspend fun safeUnitCall(block: suspend () -> Response<Unit>): ApiResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = block()
                if (response.isSuccessful) {
                    ApiResult.Success(Unit, response.code())
                } else {
                    ApiResult.Error(parseErrorMessage(response), response.code())
                }
            }.getOrElse { ex ->
                ApiResult.Error("Error de conexión: ${ex.localizedMessage ?: "verifica la URL del servidor"}")
            }
        }

    private fun parseErrorMessage(response: Response<*>): String {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            val jsonMsg = runCatching { JSONObject(raw).optString("message") }.getOrNull()
            if (!jsonMsg.isNullOrBlank()) return jsonMsg
        }
        return when (response.code()) {
            401 -> "Sesión expirada o credenciales inválidas."
            403 -> "Acción no autorizada o fuera de geovalla."
            404 -> "Recurso no encontrado en el servidor."
            409 -> "Conflicto: la acción ya fue atendida por otro dispositivo."
            422 -> "Datos inválidos. Verifica los campos ingresados."
            423 -> "El timbre se encuentra en Modo Pausa."
            else -> "Error del servidor (${response.code()})."
        }
    }

    private fun DoorbellDto.toEntity(): DoorbellCacheEntity = DoorbellCacheEntity(
        uuid = uuid,
        name = name,
        type = type,
        assetCategory = assetCategory,
        role = role,
        qrHash = qrHash,
        qrUrl = qrUrl,
        geofenceEnabled = geofenceEnabled,
        lat = lat,
        lng = lng,
        radiusMeters = radiusMeters,
        isPaused = isPaused,
        pausedUntil = pausedUntil,
        pauseMessage = pauseMessage,
        membersCount = membersCount,
        unitsCount = unitsCount,
        qrStyleJson = qrStyleConfig?.let { qrStyleAdapter.toJson(it) }
    )

    private fun DoorbellCacheEntity.toDto(): DoorbellDto = DoorbellDto(
        uuid = uuid,
        name = name,
        type = type,
        assetCategory = assetCategory,
        role = role,
        qrHash = qrHash,
        qrUrl = qrUrl,
        geofenceEnabled = geofenceEnabled,
        lat = lat,
        lng = lng,
        radiusMeters = radiusMeters,
        isPaused = isPaused,
        pausedUntil = pausedUntil,
        pauseMessage = pauseMessage,
        membersCount = membersCount,
        unitsCount = unitsCount,
        qrStyleConfig = qrStyleJson?.let { runCatching { qrStyleAdapter.fromJson(it) }.getOrNull() }
            ?: QrStyleConfig()
    )
}
