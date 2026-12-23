package com.omarzarifa.homelens.ui.gallery

import android.content.Intent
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayCircleOutline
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.remote.MediaItemDto
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import com.omarzarifa.homelens.util.MediaImportHelper
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun GalleryScreen(repository: HomeLensRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by repository.categoriesFlow.collectAsState(initial = emptyList())
    val prefs by repository.appPreferencesFlow.collectAsState(initial = AppPreferences())

    // In-memory thumbnail cache only — media files are never saved to phone storage.
    val thumbCache = remember { LruCache<Int, Bitmap>(48) }

    var years by remember { mutableStateOf<List<Int>>(emptyList()) }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var mediaItems by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var previewStartIndex by remember { mutableStateOf<Int?>(null) }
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
                    text = "صور وفيديو بدون تنزيل على ذاكرة الهاتف",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { importPickerLauncher.launch(arrayOf("image/*", "video/*")) },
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
                        text = "لا توجد صور أو فيديوهات على السيرفر في هذا القسم بعد.",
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
                    itemsIndexed(mediaItems, key = { _, it -> it.id }) { index, item ->
                        RemoteMediaTile(
                            item = item,
                            repository = repository,
                            thumbCache = thumbCache,
                            onClick = { previewStartIndex = index },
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
            title = { Text("حذف الملف من السيرفر") },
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
                                    err.localizedMessage ?: "فشل حذف الملف"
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
            title = { Text("رفع ${urisToImport.size} ملف (صور/فيديو) إلى السيرفر") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "اختر التصنيف الذي تريد حفظ الملفات بداخله:",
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
                            val count = MediaImportHelper.importMediaUris(
                                context = context,
                                uris = urisToImport,
                                category = chosenCategory,
                            )
                            statusMessage = if (count > 0) {
                                "تمت إضافة $count ملف لطابور الرفع إلى «$chosenCategory»."
                            } else {
                                "تعذر قراءة الملفات المختارة."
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

    val startIdx = previewStartIndex
    if (startIdx != null && mediaItems.isNotEmpty()) {
        RemoteMediaPagerDialog(
            items = mediaItems,
            initialIndex = startIdx.coerceIn(0, mediaItems.lastIndex),
            repository = repository,
            categoryNames = categories.map { it.name },
            onDismiss = { previewStartIndex = null },
            onItemDeleted = { deletedId ->
                thumbCache.remove(deletedId)
                val updatedList = mediaItems.filterNot { it.id == deletedId }
                mediaItems = updatedList
                if (updatedList.isEmpty()) {
                    previewStartIndex = null
                } else {
                    previewStartIndex = (previewStartIndex ?: 0).coerceIn(0, updatedList.lastIndex)
                }
                refresh()
            },
            onItemMoved = { updated ->
                mediaItems = mediaItems.map { if (it.id == updated.id) updated else it }
                refresh()
            },
        )
    }
}

@Composable
private fun RemoteMediaTile(
    item: MediaItemDto,
    repository: HomeLensRepository,
    thumbCache: LruCache<Int, Bitmap>,
    onClick: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val isVideo = item.mediaType == "video"
    var bitmap by remember(item.id) { mutableStateOf(if (isVideo) null else thumbCache.get(item.id)) }
    var failedToLoad by remember(item.id) { mutableStateOf(false) }

    LaunchedEffect(item.id) {
        if (!isVideo && bitmap == null) {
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
            isVideo -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.PlayCircleOutline,
                    contentDescription = "فيديو",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = "فيديو",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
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
private fun RemoteMediaPagerDialog(
    items: List<MediaItemDto>,
    initialIndex: Int,
    repository: HomeLensRepository,
    categoryNames: List<String>,
    onDismiss: () -> Unit,
    onItemDeleted: (Int) -> Unit,
    onItemMoved: (MediaItemDto) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size },
    )
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }

    val safeIndex = pagerState.currentPage.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val currentItem = items.getOrNull(safeIndex) ?: return
    val sizeMb = String.format(Locale.US, "%.2f MB", currentItem.fileSize / (1024.0 * 1024.0))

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
                        text = "${safeIndex + 1} / ${items.size} · ${currentItem.category} (${currentItem.year})",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.size(48.dp))
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black),
                ) { pageIndex ->
                    val pageItem = items[pageIndex]
                    if (pageItem.mediaType == "video") {
                        RemoteVideoPage(
                            mediaId = pageItem.id,
                            isCurrentPage = pageIndex == pagerState.currentPage,
                            repository = repository,
                        )
                    } else {
                        RemotePhotoPage(
                            item = pageItem,
                            repository = repository,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${currentItem.storedPath}  ($sizeMb)",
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
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null)
                            Spacer(modifier = Modifier.size(4.dp))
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
                            Spacer(modifier = Modifier.size(4.dp))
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
            title = { Text("حذف الملف من السيرفر") },
            text = { Text("هل تريد حذف «${currentItem.originalFilename}» نهائياً من السيرفر؟") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    scope.launch {
                        repository.deleteServerMedia(currentItem.id)
                            .onSuccess { onItemDeleted(currentItem.id) }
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
            title = { Text("نقل الملف إلى تصنيف") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    categoryNames.forEach { catName ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showMoveDialog = false
                                scope.launch {
                                    repository.moveServerMediaCategory(currentItem.id, catName)
                                        .onSuccess { onItemMoved(it) }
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

@Composable
private fun RemotePhotoPage(
    item: MediaItemDto,
    repository: HomeLensRepository,
) {
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }

    LaunchedEffect(item.id) {
        loading = true
        bitmap = repository.fetchRemoteBitmap(item.id, maxDimensionPx = 1600)
        loading = false
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
}

@Composable
private fun RemoteVideoPage(
    mediaId: Int,
    isCurrentPage: Boolean,
    repository: HomeLensRepository,
) {
    val context = LocalContext.current
    var streamUrl by remember(mediaId) { mutableStateOf<String?>(null) }
    var isBuffering by remember(mediaId) { mutableStateOf(true) }
    var playbackError by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        playbackError = null
        streamUrl = repository.buildMediaStreamUrl(mediaId)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val url = streamUrl
        when {
            url == null -> CircularProgressIndicator()
            !isCurrentPage -> Icon(
                imageVector = Icons.Default.PlayCircleOutline,
                contentDescription = "فيديو",
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(64.dp),
            )
            else -> {
                val exoPlayer = remember(url) {
                    ExoPlayer.Builder(context).build().apply {
                        setMediaItem(MediaItem.fromUri(Uri.parse(url)))
                        playWhenReady = true
                        prepare()
                    }
                }

                DisposableEffect(exoPlayer) {
                    val listener = object : Player.Listener {
                        override fun onPlaybackStateChanged(state: Int) {
                            isBuffering = state == Player.STATE_BUFFERING
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            isBuffering = false
                            playbackError = error.localizedMessage ?: "تعذر تشغيل الفيديو"
                        }
                    }
                    exoPlayer.addListener(listener)
                    onDispose {
                        exoPlayer.removeListener(listener)
                        exoPlayer.release()
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        }
                    },
                    update = { view ->
                        view.player = exoPlayer
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                if (isBuffering && playbackError == null) {
                    CircularProgressIndicator()
                }

                playbackError?.let { err ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "تعذر تشغيل الفيديو داخل التطبيق: $err",
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(url), "video/*")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("فتح بمشغّل آخر")
                        }
                    }
                }

                if (playbackError == null) {
                    IconButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(url), "video/*")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = "فتح بمشغّل خارجي",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
