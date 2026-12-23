package com.omarzarifa.homelens.data.remote

import com.google.gson.annotations.SerializedName

data class HealthDto(
    val status: String,
    val service: String,
    val version: String,
)

data class UserDto(
    val id: Int,
    val username: String,
    @SerializedName("display_name") val displayName: String,
    @SerializedName("is_admin") val isAdmin: Boolean,
    @SerializedName("created_at") val createdAt: String,
)

data class RegisterRequestDto(
    val username: String,
    @SerializedName("display_name") val displayName: String,
    val password: String,
    @SerializedName("invite_code") val inviteCode: String = "",
)

data class LoginRequestDto(
    val username: String,
    val password: String,
)

data class AuthResponseDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String,
    val user: UserDto,
)

data class CategoryDto(
    val id: Int,
    val name: String,
    @SerializedName("sort_order") val sortOrder: Int,
    @SerializedName("created_at") val createdAt: String,
)

data class CategoryCreateDto(
    val name: String,
)

data class MediaUploadResponseDto(
    val status: String,
    val deduplicated: Boolean,
    @SerializedName("media_id") val mediaId: Int,
    val sha256: String,
    @SerializedName("file_size") val fileSize: Long,
    @SerializedName("stored_path") val storedPath: String,
    val category: String,
    @SerializedName("media_type") val mediaType: String,
    @SerializedName("captured_at") val capturedAt: String,
)

data class MediaItemDto(
    val id: Int,
    val category: String,
    @SerializedName("media_type") val mediaType: String,
    @SerializedName("original_filename") val originalFilename: String,
    @SerializedName("stored_path") val storedPath: String,
    val sha256: String,
    @SerializedName("file_size") val fileSize: Long,
    @SerializedName("captured_at") val capturedAt: String,
    @SerializedName("uploaded_at") val uploadedAt: String,
    val year: Int,
)

data class MediaUpdateDto(
    val category: String,
)
