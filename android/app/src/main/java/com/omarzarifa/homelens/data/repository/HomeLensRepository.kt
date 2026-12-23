package com.omarzarifa.homelens.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.local.CategoryEntity
import com.omarzarifa.homelens.data.local.HomeLensDatabase
import com.omarzarifa.homelens.data.local.PendingUploadEntity
import com.omarzarifa.homelens.data.local.PreferencesManager
import com.omarzarifa.homelens.data.local.UploadStatus
import com.omarzarifa.homelens.data.local.UserSession
import com.omarzarifa.homelens.data.remote.ApiClientFactory
import com.omarzarifa.homelens.data.remote.CategoryCreateDto
import com.omarzarifa.homelens.data.remote.LoginRequestDto
import com.omarzarifa.homelens.data.remote.MediaItemDto
import com.omarzarifa.homelens.data.remote.MediaUpdateDto
import com.omarzarifa.homelens.data.remote.RegisterRequestDto
import com.omarzarifa.homelens.util.FileHashUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

sealed class UploadOutcome {
    data class VerifiedAndDeleted(val storedPath: String) : UploadOutcome()
    data class RetryableError(val message: String) : UploadOutcome()
    data class AuthError(val message: String) : UploadOutcome()
}

class HomeLensRepository(context: Context) {
    private val db = HomeLensDatabase.getInstance(context)
    private val uploadDao = db.pendingUploadDao()
    private val categoryDao = db.categoryDao()
    val preferences = PreferencesManager(context)

    val sessionFlow: Flow<UserSession> = preferences.sessionFlow
    val appPreferencesFlow: Flow<AppPreferences> = preferences.appPreferencesFlow
    val categoriesFlow: Flow<List<CategoryEntity>> = categoryDao.observeCategories()
    val uploadsFlow: Flow<List<PendingUploadEntity>> = uploadDao.observeAll()
    val pendingCountFlow: Flow<Int> = uploadDao.observePendingCount()

    suspend fun testConnection(serverUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val api = ApiClientFactory.create(serverUrl)
            val res = api.health()
            if (!res.isSuccessful || res.body() == null) {
                error("السيرفر لم يستجب (HTTP ${res.code()})")
            }
            "متصل بنجاح (v${res.body()!!.version})"
        }
    }

    suspend fun checkServerOnline(): Boolean = withContext(Dispatchers.IO) {
        val session = preferences.getSession()
        if (!session.isLoggedIn) return@withContext false
        runCatching {
            ApiClientFactory.create(session.serverUrl, session.authToken).health().isSuccessful
        }.getOrDefault(false)
    }

    suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
    ): Result<UserSession> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = PreferencesManager.normalizeBaseUrl(serverUrl)
            val api = ApiClientFactory.create(normalizedUrl)
            val res = api.login(LoginRequestDto(username = username.trim(), password = password))
            if (!res.isSuccessful || res.body() == null) {
                error(parseErrorMessage(res.errorBody()?.string(), "فشل تسجيل الدخول (${res.code()})"))
            }
            val body = res.body()!!
            val session = UserSession(
                serverUrl = normalizedUrl,
                authToken = body.accessToken,
                username = body.user.username,
                displayName = body.user.displayName,
                isAdmin = body.user.isAdmin,
            )
            preferences.saveSession(session)
            syncCategories()
            session
        }
    }

    suspend fun register(
        serverUrl: String,
        username: String,
        displayName: String,
        password: String,
        inviteCode: String,
    ): Result<UserSession> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = PreferencesManager.normalizeBaseUrl(serverUrl)
            val api = ApiClientFactory.create(normalizedUrl)
            val res = api.register(
                RegisterRequestDto(
                    username = username.trim(),
                    displayName = displayName.trim().ifEmpty { username.trim() },
                    password = password,
                    inviteCode = inviteCode.trim(),
                )
            )
            if (!res.isSuccessful || res.body() == null) {
                error(parseErrorMessage(res.errorBody()?.string(), "فشل إنشاء الحساب (${res.code()})"))
            }
            val body = res.body()!!
            val session = UserSession(
                serverUrl = normalizedUrl,
                authToken = body.accessToken,
                username = body.user.username,
                displayName = body.user.displayName,
                isAdmin = body.user.isAdmin,
            )
            preferences.saveSession(session)
            syncCategories()
            session
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        preferences.clearSession()
        categoryDao.clearAll()
    }

    suspend fun syncCategories() = withContext(Dispatchers.IO) {
        val session = preferences.getSession()
        if (!session.isLoggedIn) return@withContext
        runCatching {
            val api = ApiClientFactory.create(session.serverUrl, session.authToken)
            val res = api.listCategories()
            if (res.isSuccessful && res.body() != null) {
                val remote = res.body()!!.map {
                    CategoryEntity(name = it.name, remoteId = it.id, sortOrder = it.sortOrder)
                }
                if (remote.isNotEmpty()) {
                    categoryDao.upsertAll(remote)
                }
            }
        }
        if (categoryDao.getAll().isEmpty()) {
            seedDefaultLocalCategories()
        }
    }

    private suspend fun seedDefaultLocalCategories() {
        val defaults = listOf("عام", "طبيعة", "طعام", "بحر", "بيوت", "سياحة")
        categoryDao.upsertAll(
            defaults.mapIndexed { idx, name -> CategoryEntity(name = name, sortOrder = idx) }
        )
    }

    suspend fun addCategory(rawName: String): Result<CategoryEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val cleaned = rawName.trim()
            require(cleaned.isNotEmpty()) { "اسم التصنيف لا يمكن أن يكون فارغاً" }

            val existingCount = categoryDao.getAll().size
            var entity = CategoryEntity(name = cleaned, sortOrder = existingCount)
            categoryDao.upsert(entity)

            val session = preferences.getSession()
            if (session.isLoggedIn) {
                runCatching {
                    val api = ApiClientFactory.create(session.serverUrl, session.authToken)
                    val res = api.createCategory(CategoryCreateDto(cleaned))
                    if (res.isSuccessful && res.body() != null) {
                        val dto = res.body()!!
                        entity = CategoryEntity(
                            name = dto.name,
                            remoteId = dto.id,
                            sortOrder = dto.sortOrder,
                        )
                        categoryDao.upsert(entity)
                    }
                }
            }
            preferences.setSelectedCategory(entity.name)
            entity
        }
    }

    suspend fun deleteCategory(category: CategoryEntity) = withContext(Dispatchers.IO) {
        categoryDao.deleteByName(category.name)
        val session = preferences.getSession()
        val remoteId = category.remoteId
        if (session.isLoggedIn && remoteId != null) {
            runCatching {
                ApiClientFactory.create(session.serverUrl, session.authToken)
                    .deleteCategory(remoteId)
            }
        }
        val current = preferences.getAppPreferences().selectedCategory
        if (current == category.name) {
            val fallback = categoryDao.getAll().firstOrNull()?.name ?: "عام"
            preferences.setSelectedCategory(fallback)
        }
    }

    suspend fun enqueueCapturedPhoto(
        file: File,
        category: String,
        capturedAtIso: String = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        mediaType: String = "photo",
    ): PendingUploadEntity = withContext(Dispatchers.IO) {
        require(file.isFile && file.length() > 0L) { "Captured media file is missing or empty" }
        val sha256 = FileHashUtil.sha256Hex(file)
        val entity = PendingUploadEntity(
            localPath = file.absolutePath,
            originalFilename = file.name,
            category = category.ifBlank { "عام" },
            mediaType = mediaType,
            sha256 = sha256,
            fileSize = file.length(),
            capturedAtIso = capturedAtIso,
            status = UploadStatus.PENDING,
        )
        val id = uploadDao.insert(entity)
        entity.copy(id = id)
    }

    suspend fun updateQueuedCategory(uploadId: Long, newCategory: String) = withContext(Dispatchers.IO) {
        uploadDao.updateCategory(uploadId, newCategory)
    }

    suspend fun clearUploadedHistory() = withContext(Dispatchers.IO) {
        uploadDao.clearUploadedHistory()
    }

    suspend fun getActionableUploads(): List<PendingUploadEntity> = withContext(Dispatchers.IO) {
        uploadDao.getActionableUploads()
    }

    suspend fun uploadSingleItem(item: PendingUploadEntity): UploadOutcome = withContext(Dispatchers.IO) {
        val session = preferences.getSession()
        if (!session.isLoggedIn) {
            return@withContext UploadOutcome.AuthError("غير مسجل الدخول")
        }

        val file = File(item.localPath)
        if (!file.isFile || file.length() == 0L) {
            uploadDao.deleteById(item.id)
            return@withContext UploadOutcome.RetryableError("الملف المؤقت غير موجود")
        }

        uploadDao.updateStatus(item.id, UploadStatus.UPLOADING, null)

        try {
            val api = ApiClientFactory.create(session.serverUrl, session.authToken)
            val mimeType = when (file.extension.lowercase()) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "heic", "heif" -> "image/heif"
                "dng" -> "image/x-adobe-dng"
                "mp4" -> "video/mp4"
                "mov" -> "video/quicktime"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "3gp" -> "video/3gpp"
                else -> if (item.mediaType == "video") "video/mp4" else "image/jpeg"
            }

            // Stream file directly from disk to HTTP multipart body without loading into RAM.
            val fileBody = file.asRequestBody(mimeType.toMediaType())
            val filePart = MultipartBody.Part.createFormData("file", item.originalFilename, fileBody)
            val textType = "text/plain".toMediaType()

            val response = api.uploadMedia(
                file = filePart,
                clientSha256 = item.sha256.toRequestBody(textType),
                category = item.category.toRequestBody(textType),
                capturedAt = item.capturedAtIso.toRequestBody(textType),
                mediaType = item.mediaType.toRequestBody(textType),
            )

            if (response.code() == 401) {
                uploadDao.markFailed(item.id, "انتهت الجلسة، يرجى تسجيل الدخول مجدداً")
                return@withContext UploadOutcome.AuthError("Unauthorized")
            }

            val body = response.body()
            if (!response.isSuccessful || body == null) {
                val msg = parseErrorMessage(response.errorBody()?.string(), "خطأ في السيرفر (${response.code()})")
                uploadDao.markFailed(item.id, msg)
                return@withContext UploadOutcome.RetryableError(msg)
            }

            // Strict lossless safety check: only delete local photo when server SHA-256 matches 100%.
            if (!body.sha256.equals(item.sha256, ignoreCase = true)) {
                val msg = "عدم تطابق بصمة التحقق SHA-256"
                uploadDao.markFailed(item.id, msg)
                return@withContext UploadOutcome.RetryableError(msg)
            }

            file.delete()
            uploadDao.markUploaded(item.id, body.storedPath)
            UploadOutcome.VerifiedAndDeleted(body.storedPath)
        } catch (ex: Exception) {
            val msg = ex.localizedMessage ?: "تعذر الاتصال بالسيرفر المنزلي"
            uploadDao.markFailed(item.id, msg)
            UploadOutcome.RetryableError(msg)
        }
    }

    suspend fun buildMediaStreamUrl(mediaId: Int): String? = withContext(Dispatchers.IO) {
        val session = preferences.getSession()
        if (!session.isLoggedIn) return@withContext null
        val base = PreferencesManager.normalizeBaseUrl(session.serverUrl)
        val encodedToken = java.net.URLEncoder.encode(session.authToken, "UTF-8")
        "${base}api/v1/media/$mediaId/file?token=$encodedToken"
    }

    suspend fun listServerYears(): Result<List<Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val session = preferences.getSession()
            if (!session.isLoggedIn) error("غير مسجل الدخول")
            val api = ApiClientFactory.create(session.serverUrl, session.authToken)
            val res = api.listYears()
            if (!res.isSuccessful || res.body() == null) {
                error("تعذر جلب السنوات (${res.code()})")
            }
            res.body()!!
        }
    }

    suspend fun listServerMedia(
        year: Int? = null,
        category: String? = null,
    ): Result<List<MediaItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val session = preferences.getSession()
            if (!session.isLoggedIn) error("غير مسجل الدخول")
            val api = ApiClientFactory.create(session.serverUrl, session.authToken)
            val res = api.listMedia(year = year, category = category?.ifBlank { null })
            if (!res.isSuccessful || res.body() == null) {
                error("تعذر جلب صور السيرفر (${res.code()})")
            }
            res.body()!!
        }
    }

    suspend fun fetchRemoteBitmap(
        mediaId: Int,
        maxDimensionPx: Int = 512,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val session = preferences.getSession()
        if (!session.isLoggedIn) return@withContext null
        runCatching {
            val api = ApiClientFactory.create(session.serverUrl, session.authToken)
            val res = api.downloadMediaFile(mediaId)
            if (!res.isSuccessful) return@runCatching null
            val bytes = res.body()?.bytes() ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sampleSize = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / sampleSize > maxDimensionPx) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return@runCatching null
            applyExifRotation(rawBitmap, bytes)
        }.getOrNull()
    }

    private fun applyExifRotation(bitmap: Bitmap, imageBytes: ByteArray): Bitmap {
        val orientation = runCatching {
            ByteArrayInputStream(imageBytes).use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }

        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                .also { if (it !== bitmap) bitmap.recycle() }
        }.getOrDefault(bitmap)
    }

    suspend fun moveServerMediaCategory(
        mediaId: Int,
        newCategory: String,
    ): Result<MediaItemDto> = withContext(Dispatchers.IO) {
        runCatching {
            val session = preferences.getSession()
            if (!session.isLoggedIn) error("غير مسجل الدخول")
            val api = ApiClientFactory.create(session.serverUrl, session.authToken)
            val res = api.updateMediaCategory(mediaId, MediaUpdateDto(category = newCategory.trim()))
            if (!res.isSuccessful || res.body() == null) {
                error(parseErrorMessage(res.errorBody()?.string(), "فشل نقل الصورة (${res.code()})"))
            }
            res.body()!!
        }
    }

    suspend fun deleteServerMedia(mediaId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = preferences.getSession()
            if (!session.isLoggedIn) error("غير مسجل الدخول")
            val api = ApiClientFactory.create(session.serverUrl, session.authToken)
            val res = api.deleteMediaItem(mediaId)
            if (!res.isSuccessful) {
                error(parseErrorMessage(res.errorBody()?.string(), "فشل حذف الصورة (${res.code()})"))
            }
        }
    }

    private fun parseErrorMessage(rawBody: String?, fallback: String): String {
        if (rawBody.isNullOrBlank()) return fallback
        val match = Regex("\"detail\"\\s*:\\s*\"([^\"]+)\"").find(rawBody)
        return match?.groupValues?.getOrNull(1) ?: fallback
    }
}
