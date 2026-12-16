package com.example.profiles.data.remote

import com.google.gson.JsonObject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

/** The backend's REST API (Retrofit + coroutines). */
interface ProfilesApi {

    @GET("api/health")
    suspend fun health(): Response<JsonObject>

    @POST("api/auth/register")
    suspend fun register(@Body body: RegisterRequest): Response<AuthResponse>

    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequest): Response<AuthResponse>

    @POST("api/auth/logout")
    suspend fun logout(@Header("Authorization") auth: String): Response<JsonObject>

    @GET("api/auth/me")
    suspend fun me(@Header("Authorization") auth: String): Response<MeResponse>

    @GET("api/sync/status")
    suspend fun status(@Header("Authorization") auth: String): Response<StatusDto>

    @POST("api/sync/push")
    suspend fun push(@Header("Authorization") auth: String, @Body body: PushRequest): Response<PushResponse>

    @GET("api/sync/pull")
    suspend fun pull(@Header("Authorization") auth: String, @Query("since") since: Int?): Response<PullResponse>

    @POST("api/photos/missing")
    suspend fun missingPhotos(
        @Header("Authorization") auth: String,
        @Body body: MissingPhotosRequest
    ): Response<MissingPhotosResponse>

    @PUT("api/photos/{hash}")
    suspend fun uploadPhoto(
        @Header("Authorization") auth: String,
        @Path("hash") hash: String,
        @Body jpeg: RequestBody
    ): Response<JsonObject>

    @Streaming
    @GET("api/photos/{hash}")
    suspend fun downloadPhoto(@Header("Authorization") auth: String, @Path("hash") hash: String): Response<ResponseBody>
}
