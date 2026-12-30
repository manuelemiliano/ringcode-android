package com.example.data.remote

import com.example.data.model.AuthResponse
import com.example.data.model.BroadcastingAuthRequest
import com.example.data.model.BroadcastingAuthResponse
import com.example.data.model.CallSignalRequest
import com.example.data.model.CondoUnitDto
import com.example.data.model.CreateDoorbellRequest
import com.example.data.model.CreateUnitRequest
import com.example.data.model.DoorbellDto
import com.example.data.model.FcmTokenRequest
import com.example.data.model.ForgotPasswordRequest
import com.example.data.model.IceServersResponse
import com.example.data.model.InitiateCallResponse
import com.example.data.model.InvitationDto
import com.example.data.model.InviteCodeResponse
import com.example.data.model.InviteEmailRequest
import com.example.data.model.LoginRequest
import com.example.data.model.MemberDto
import com.example.data.model.MessageResponse
import com.example.data.model.PaginatedLogsResponse
import com.example.data.model.PauseDoorbellRequest
import com.example.data.model.PublicQrResponse
import com.example.data.model.RedeemCodeRequest
import com.example.data.model.RegisterRequest
import com.example.data.model.ResendVerificationRequest
import com.example.data.model.ResetPasswordRequest
import com.example.data.model.UserDto
import com.example.data.model.VerifyEmailRequest
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface TimbreApiService {

    // --- A. Autenticación y Dispositivo ---

    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): Response<MessageResponse>

    @POST("auth/verify-email")
    suspend fun verifyEmail(@Body request: VerifyEmailRequest): Response<AuthResponse>

    @POST("auth/resend-verification")
    suspend fun resendVerification(@Body request: ResendVerificationRequest): Response<MessageResponse>

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body request: ForgotPasswordRequest): Response<MessageResponse>

    @POST("auth/reset-password")
    suspend fun resetPassword(@Body request: ResetPasswordRequest): Response<MessageResponse>

    @POST("auth/logout")
    suspend fun logout(): Response<Unit>

    @PUT("user/fcm-token")
    suspend fun updateFcmToken(@Body request: FcmTokenRequest): Response<MessageResponse>

    @GET("user/profile")
    suspend fun getProfile(): Response<UserDto>

    // --- B. Gestión de Timbres, QR, Geovalla y Pausa ---

    @GET("doorbells")
    suspend fun getDoorbells(@Query("role") role: String? = null): Response<List<DoorbellDto>>

    @POST("doorbells")
    suspend fun createDoorbell(@Body request: CreateDoorbellRequest): Response<DoorbellDto>

    @GET("doorbells/{uuid}")
    suspend fun getDoorbell(@Path("uuid") uuid: String): Response<DoorbellDto>

    @PUT("doorbells/{uuid}")
    suspend fun updateDoorbell(
        @Path("uuid") uuid: String,
        @Body request: CreateDoorbellRequest
    ): Response<DoorbellDto>

    @DELETE("doorbells/{uuid}")
    suspend fun deleteDoorbell(@Path("uuid") uuid: String): Response<Unit>

    @POST("doorbells/{uuid}/pause")
    suspend fun pauseDoorbell(
        @Path("uuid") uuid: String,
        @Body request: PauseDoorbellRequest
    ): Response<DoorbellDto>

    @DELETE("doorbells/{uuid}/pause")
    suspend fun resumeDoorbell(@Path("uuid") uuid: String): Response<DoorbellDto>

    // --- C. Condominios (Unidades Interiores) ---

    @GET("doorbells/{uuid}/units")
    suspend fun getUnits(@Path("uuid") uuid: String): Response<List<CondoUnitDto>>

    @POST("doorbells/{uuid}/units")
    suspend fun createUnit(
        @Path("uuid") uuid: String,
        @Body request: CreateUnitRequest
    ): Response<CondoUnitDto>

    @DELETE("doorbells/{uuid}/units/{unit_uuid}")
    suspend fun deleteUnit(
        @Path("uuid") uuid: String,
        @Path("unit_uuid") unitUuid: String
    ): Response<Unit>

    // --- D. Miembros e Invitaciones ---

    @GET("doorbells/{uuid}/members")
    suspend fun getMembers(@Path("uuid") uuid: String): Response<List<MemberDto>>

    @POST("doorbells/{uuid}/members/invite-email")
    suspend fun inviteMemberByEmail(
        @Path("uuid") uuid: String,
        @Body request: InviteEmailRequest
    ): Response<MessageResponse>

    @POST("doorbells/{uuid}/members/invite-code")
    suspend fun generateInviteCode(@Path("uuid") uuid: String): Response<InviteCodeResponse>

    @POST("invitations/redeem-code")
    suspend fun redeemInviteCode(@Body request: RedeemCodeRequest): Response<DoorbellDto>

    @GET("invitations")
    suspend fun getInvitations(): Response<List<InvitationDto>>

    @POST("invitations/{id}/accept")
    suspend fun acceptInvitation(@Path("id") id: Long): Response<MessageResponse>

    @POST("invitations/{id}/reject")
    suspend fun rejectInvitation(@Path("id") id: Long): Response<Unit>

    @DELETE("doorbells/{uuid}/members/{user_id}")
    suspend fun removeMember(
        @Path("uuid") uuid: String,
        @Path("user_id") userId: Long
    ): Response<Unit>

    // --- E. Llamadas y Señalización WebRTC (Residente) ---

    @GET("calls/ice-servers")
    suspend fun getIceServers(): Response<IceServersResponse>

    @POST("calls/{call_uuid}/answer")
    suspend fun answerCall(@Path("call_uuid") callUuid: String): Response<MessageResponse>

    @POST("calls/{call_uuid}/reject")
    suspend fun rejectCall(@Path("call_uuid") callUuid: String): Response<Unit>

    @POST("calls/{call_uuid}/signal")
    suspend fun sendResidentSignal(
        @Path("call_uuid") callUuid: String,
        @Body request: CallSignalRequest
    ): Response<Unit>

    @POST("calls/{call_uuid}/end")
    suspend fun endCall(@Path("call_uuid") callUuid: String): Response<MessageResponse>

    @GET("doorbells/{uuid}/logs")
    suspend fun getDoorbellLogs(
        @Path("uuid") uuid: String,
        @Query("page") page: Int = 1
    ): Response<PaginatedLogsResponse>

    // --- F. Endpoints Públicos (Visitante) ---

    @GET("public/qr/{qr_hash}")
    suspend fun resolvePublicQr(@Path("qr_hash") qrHash: String): Response<PublicQrResponse>

    @Multipart
    @POST("public/calls/initiate")
    suspend fun initiatePublicCall(
        @Part("qr_hash") qrHash: RequestBody,
        @Part("unit_uuid") unitUuid: RequestBody?,
        @Part("lat") lat: RequestBody?,
        @Part("lng") lng: RequestBody?,
        @Part snapshot: MultipartBody.Part?
    ): Response<InitiateCallResponse>

    @POST("public/calls/{call_uuid}/signal")
    suspend fun sendVisitorSignal(
        @Path("call_uuid") callUuid: String,
        @Header("X-Visitor-Token") visitorToken: String,
        @Body request: CallSignalRequest
    ): Response<Unit>

    @POST("public/calls/{call_uuid}/cancel")
    suspend fun cancelPublicCall(
        @Path("call_uuid") callUuid: String,
        @Header("X-Visitor-Token") visitorToken: String
    ): Response<Unit>

    // --- WebSockets (Laravel Reverb Auth) ---

    @POST
    suspend fun authenticateBroadcasting(
        @Url fullAuthUrl: String,
        @Body request: BroadcastingAuthRequest
    ): Response<BroadcastingAuthResponse>
}
