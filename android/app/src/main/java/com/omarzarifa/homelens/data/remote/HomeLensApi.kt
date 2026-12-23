package com.omarzarifa.homelens.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface HomeLensApi {
    @GET("api/v1/health")
    suspend fun health(): Response<HealthDto>

    @POST("api/v1/auth/register")
    suspend fun register(@Body body: RegisterRequestDto): Response<AuthResponseDto>

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<AuthResponseDto>

    @GET("api/v1/auth/me")
    suspend fun me(): Response<UserDto>

    @GET("api/v1/categories")
    suspend fun listCategories(): Response<List<CategoryDto>>

    @POST("api/v1/categories")
    suspend fun createCategory(@Body body: CategoryCreateDto): Response<CategoryDto>

    @DELETE("api/v1/categories/{id}")
    suspend fun deleteCategory(@Path("id") id: Int): Response<Unit>

    @Multipart
    @POST("api/v1/media/upload")
    suspend fun uploadMedia(
        @Part file: MultipartBody.Part,
        @Part("client_sha256") clientSha256: RequestBody,
        @Part("category") category: RequestBody,
        @Part("captured_at") capturedAt: RequestBody,
        @Part("media_type") mediaType: RequestBody,
    ): Response<MediaUploadResponseDto>

    @GET("api/v1/media")
    suspend fun listMedia(
        @Query("year") year: Int? = null,
        @Query("category") category: String? = null,
        @Query("limit") limit: Int = 60,
        @Query("offset") offset: Int = 0,
    ): Response<List<MediaItemDto>>

    @GET("api/v1/media/years")
    suspend fun listYears(): Response<List<Int>>

    @Streaming
    @GET("api/v1/media/{id}/file")
    suspend fun downloadMediaFile(@Path("id") id: Int): Response<ResponseBody>

    @PATCH("api/v1/media/{id}")
    suspend fun updateMediaCategory(
        @Path("id") id: Int,
        @Body body: MediaUpdateDto,
    ): Response<MediaItemDto>

    @DELETE("api/v1/media/{id}")
    suspend fun deleteMediaItem(@Path("id") id: Int): Response<Unit>
}
