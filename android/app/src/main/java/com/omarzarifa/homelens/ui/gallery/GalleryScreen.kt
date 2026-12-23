package com.omarzarifa.homelens.ui.gallery

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omarzarifa.homelens.camera.PixelCameraSyncManager
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.remote.MediaItemDto
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun GalleryScreen(repository: HomeLensRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by repository.categoriesFlow.collectAsState(initial = emptyList())
    val prefs by repository.appPreferencesFlow.collectAsState(initial = AppPreferences())

    // In-memory thumbnail cache only — photos are never saved to phone storage.
    val thumbCache = remember { LruCache<Int, Bitmap>(48) }

    var years by remember { mutableStateOf<List<Int>>(emptyList()) }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var mediaItems by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var previewItem by remember { mutableStateOf<MediaItemDto?>(null) }
    var deleteTarget by remember { mutableStateOf<MediaItemDto?>(null) }
    var pendingImportUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val importPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingImportUris = uris
        }
    }

    fun refresh() {
        scope.launch {
            loading = true
            errorMessage = null
            repository.listServerYears().onSuccess { years = it }
            repository.listServerMedia(year = selectedYear, category = selectedCategory)
                .onSuccess { mediaItems = it }
                .onFailure { errorMessage = it.localizedMessage ?: "تعذر الاتصال بالسيرفر" }
            loading = false
        }
    }

    LaunchedEffect(selectedYear, selectedCategory) {
        refresh()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "معرض السيرفر (أونلاين)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "تصفّح بدون تنزيل الصور على ذاكرة الهاتف",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { importPickerLauncher.launch(arrayOf("image/*")) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("إضافة", style = MaterialTheme.typography.labelLarge)
                }
                IconButton(onClick = { refresh() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "تحديث")
                }
            }
        }

        statusMessage?.let { msg ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = msg,
                color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (years.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp),
            ) {
                item {
                    FilterChip(
                        selected = selectedYear == null,
                        onClick = { selectedYear = null },
                        label = { Text("كل السنوات") },
                    )
                }
                items(years, key = { it }) { yr ->
                    FilterChip(
                        selected = selectedYear == yr,
                        onClick = { selectedYear = yr },
                        label = { Text(yr.toString()) },
                    )
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            item {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("كل التصنيفات") },
                )
            }
            items(categories, key = { it.name }) { cat ->
                FilterChip(
                    selected = selectedCategory == cat.name,
                    onClick = { selectedCategory = cat.name },
                    label = { Text(cat.name) },
                )
            }
        }

        errorMessage?.let { err ->
            Text(
                text = err,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        when {
            loading && mediaItems.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            mediaItems.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "لا توجد صور على السيرفر في هذا القسم بعد.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(mediaItems, key = { it.id }) { item ->
                        RemotePhotoTile(
                            item = item,
                            repository = repository,
                            thumbCache = thumbCache,
                            onClick = { previewItem = item },
                            onRequestDelete = { deleteTarget = item },
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف الصورة من السيرفر") },
            text = { Text("هل تريد حذف «${item.originalFilename}» نهائياً من السيرفر؟") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        repository.deleteServerMedia(item.id)
                            .onSuccess {
                                thumbCache.remove(item.id)
                                refresh()
                            }
                            .onFailure { err ->
                                errorMessage = if (err.message?.contains("405") == true) {
                                    "حدّث مجلد السيرفر (server/app) على الكمبيوتر لتفعيل الحذف من التطبيق."
                                } else {
                                    err.localizedMessage ?: "فشل حذف الصورة"
                                }
                            }
                    }
                }) {
                    Text("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            },
        )
    }

    if (pendingImportUris.isNotEmpty()) {
        val urisToImport = pendingImportUris
        val catNames = categories.map { it.name }.ifEmpty { listOf("عام") }
        var chosenCategory by remember(urisToImport) {
            mutableStateOf(selectedCategory ?: prefs.selectedCategory.ifBlank { "عام" })
        }
        AlertDialog(
            onDismissRequest = { pendingImportUris = emptyList() },
            title = { Text("رفع ${urisToImport.size} صورة إلى السيرفر") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "اختر التصنيف الذي تريد حفظ الصور بداخله:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(catNames, key = { it }) { name ->
                            FilterChip(
                                selected = chosenCategory == name,
                                onClick = { chosenCategory = name },
                                label = { Text(name) },
                            )
                        }
                    }
                    Text(
                        text = "تبقى الملفات الأصلية محفوظة على جهازك بدون حذف.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImportUris = emptyList()
                        scope.launch {
                            val count = PixelCameraSyncManager.importMediaUris(
                                context = context,
                                uris = urisToImport,
                                category = chosenCategory,
                            )
                            statusMessage = if (count > 0) {
                                "تمت إضافة $count صورة لطابور الرفع إلى «$chosenCategory»."
                            } else {
                                "تعذر قراءة الصور المختارة."
                            }
                            refresh()
                        }
                    },
                ) {
                    Text("رفع الآن")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportUris = emptyList() }) {
                    Text("إلغاء")
                }
            },
        )
    }

    previewItem?.let { item ->
        RemotePhotoPreviewDialog(
            item = item,
            repository = repository,
            categoryNames = categories.map { it.name },
            onDismiss = { previewItem = null },
            onDeleted = {
                thumbCache.remove(item.id)
                previewItem = null
                refresh()
            },
            onMoved = { updated ->
                previewItem = updated
                refresh()
            },
        )
    }
}

@Composable
private fun RemotePhotoTile(
    item: MediaItemDto,
    repository: HomeLensRepository,
    thumbCache: LruCache<Int, Bitmap>,
    onClick: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    var bitmap by remember(item.id) { mutableStateOf(thumbCache.get(item.id)) }
    var failedToLoad by remember(item.id) { mutableStateOf(false) }

    LaunchedEffect(item.id) {
        if (bitmap == null) {
            failedToLoad = false
            val loaded = repository.fetchRemoteBitmap(item.id, maxDimensionPx = 420)
            if (loaded != null) {
                thumbCache.put(item.id, loaded)
                bitmap = loaded
            } else {
                failedToLoad = true
            }
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1E293B))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap
        when {
            current != null -> Image(
                bitmap = current.asImageBitmap(),
                contentDescription = item.originalFilename,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            failedToLoad -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = "الملف غير موجود",
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = "محذوفة",
                    color = Color(0xFF94A3B8),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            else -> CircularProgressIndicator(
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(24.dp),
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { onRequestDelete() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "حذف من السيرفر",
                tint = Color(0xFFFCA5A5),
                modifier = Modifier.size(16.dp),
            )
        }

        Surface(
            color = Color.Black.copy(alpha = 0.55f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Text(
                text = item.category,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun RemotePhotoPreviewDialog(
    item: MediaItemDto,
    repository: HomeLensRepository,
    categoryNames: List<String>,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
    onMoved: (MediaItemDto) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    val sizeMb = String.format(Locale.US, "%.2f MB", item.fileSize / (1024.0 * 1024.0))

    LaunchedEffect(item.id) {
        loading = true
        bitmap = repository.fetchRemoteBitmap(item.id, maxDimensionPx = 1600)
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = Color(0xFF0F172A),
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                    Text(
                        text = "${item.category} · ${item.year}",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        loading -> CircularProgressIndicator()
                        bitmap != null -> Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = item.originalFilename,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> Text("تعذر تحميل معاينة الصورة", color = Color.LightGray)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${item.storedPath}  ($sizeMb)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    actionError?.let {
                        Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { showMoveDialog = true },
                        ) {
                            Icon(Icons.Default.DriveFileMove, contentDescription = null)
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text("نقل لتصنيف")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            onClick = { showDeleteConfirm = true },
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text("حذف من السيرفر")
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("حذف الصورة من السيرفر") },
            text = { Text("هل تريد حذف «${item.originalFilename}» نهائياً من السيرفر؟") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    scope.launch {
                        repository.deleteServerMedia(item.id)
                            .onSuccess { onDeleted() }
                            .onFailure { actionError = it.localizedMessage }
                    }
                }) {
                    Text("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("إلغاء") }
            },
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("نقل الصورة إلى تصنيف") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    categoryNames.forEach { catName ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showMoveDialog = false
                                scope.launch {
                                    repository.moveServerMediaCategory(item.id, catName)
                                        .onSuccess { onMoved(it) }
                                        .onFailure { actionError = it.localizedMessage }
                                }
                            },
                        ) {
                            Text(catName)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveDialog = false }) { Text("إغلاق") }
            },
        )
    }
}
