package com.omarzarifa.homelens.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.omarzarifa.homelens.camera.CameraXCaptureController
import com.omarzarifa.homelens.camera.PhotoStorageManager
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import com.omarzarifa.homelens.worker.UploadScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun CameraScreen(
    repository: HomeLensRepository,
    pendingCount: Int,
    onOpenQueue: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val categories by repository.categoriesFlow.collectAsState(initial = emptyList())
    val prefs by repository.appPreferencesFlow.collectAsState(initial = AppPreferences())

    val storageManager = remember { PhotoStorageManager(context) }
    val cameraController = remember { CameraXCaptureController(context) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var systemCaptureFile by remember { mutableStateOf<File?>(null) }
    var captureFeedback by remember { mutableStateOf<String?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var serverOnline by remember { mutableStateOf<Boolean?>(null) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }

    fun handleCapturedFile(file: File) {
        scope.launch {
            runCatching {
                repository.enqueueCapturedPhoto(file = file, category = prefs.selectedCategory)
                UploadScheduler.enqueueImmediate(context, prefs.wifiOnly)
                captureFeedback = "تم الحفظ المؤقت وجاري الرفع إلى «${prefs.selectedCategory}»"
            }.onFailure { err ->
                captureFeedback = err.localizedMessage ?: "فشل تجهيز الصورة للرفع"
            }
            isCapturing = false
        }
    }

    val systemCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = systemCaptureFile
        systemCaptureFile = null
        if (success && file != null && file.length() > 0L) {
            handleCapturedFile(file)
        } else {
            storageManager.cleanupEmptyFile(file)
            isCapturing = false
        }
    }

    fun launchSystemCamera() {
        val file = storageManager.createCaptureFile()
        systemCaptureFile = file
        val uri = storageManager.createFileProviderUri(file)
        systemCameraLauncher.launch(uri)
    }

    LaunchedEffect(Unit) {
        repository.syncCategories()
        while (true) {
            serverOnline = repository.checkServerOnline()
            delay(15_000)
        }
    }

    LaunchedEffect(captureFeedback) {
        if (captureFeedback != null) {
            delay(3_000)
            captureFeedback = null
        }
    }

    if (!hasCameraPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "نحتاج إذن الكاميرا لالتقاط الصور ورفعها مباشرة لسيرفرك المنزلي بدون حفظها في معرض الهاتف.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                Text("منح إذن الكاميرا")
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (!prefs.useSystemCamera) {
            val previewView = remember {
                PreviewView(context).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
            }

            LaunchedEffect(lensFacing, prefs.maximizeQuality) {
                runCatching {
                    cameraController.bindCamera(
                        lifecycleOwner = lifecycleOwner,
                        previewView = previewView,
                        lensFacing = lensFacing,
                        flashMode = flashMode,
                        maximizeQuality = prefs.maximizeQuality,
                    )
                }.onFailure {
                    captureFeedback = "تعذر تشغيل الكاميرا: ${it.localizedMessage}"
                }
            }

            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoCamera,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "وضع كاميرا النظام الأصلية مفعّل",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "تلتقط الصورة بكاميرا جهازك الأصلية وتُحفظ مباشرة في مجلد التطبيق الخاص ثم تُرفع إلى «${prefs.selectedCategory}» وتُحذف بعد التحقق.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFCBD5E1),
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = { launchSystemCamera() }) {
                    Text("فتح كاميرا الجهاز للتصوير")
                }
            }
        }

        // Top overlay bar: live server status + pending queue + quick camera controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier.clickable { onOpenQueue() },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val dotColor = when {
                        serverOnline == true -> Color(0xFF22C55E)
                        serverOnline == false -> Color(0xFFF59E0B)
                        else -> Color(0xFF94A3B8)
                    }
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    val label = when {
                        pendingCount > 0 -> "بالانتظار: $pendingCount"
                        serverOnline == true -> "متصل بالسيرفر"
                        serverOnline == false -> "غير متصل (حفظ مؤقت)"
                        else -> "جاري الفحص..."
                    }
                    Text(text = label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }

            if (!prefs.useSystemCamera) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = {
                        flashMode = when (flashMode) {
                            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                            else -> ImageCapture.FLASH_MODE_AUTO
                        }
                        cameraController.updateFlashMode(flashMode)
                    }) {
                        val icon = when (flashMode) {
                            ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
                            ImageCapture.FLASH_MODE_OFF -> Icons.Default.FlashOff
                            else -> Icons.Default.FlashAuto
                        }
                        Icon(icon, contentDescription = "فلاش", tint = Color.White)
                    }

                    IconButton(onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    }) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "تبديل الكاميرا", tint = Color.White)
                    }

                    OutlinedButton(
                        onClick = { launchSystemCamera() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("كاميرا النظام", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }

        // Bottom controls: feedback banner + category chips bar + shutter button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(top = 10.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            captureFeedback?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categories, key = { it.name }) { cat ->
                    val selected = cat.name == prefs.selectedCategory
                    FilterChip(
                        selected = selected,
                        onClick = {
                            scope.launch { repository.preferences.setSelectedCategory(cat.name) }
                        },
                        label = { Text(cat.name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = Color(0xFF1E293B).copy(alpha = 0.85f),
                            labelColor = Color.White,
                        ),
                    )
                }
                item(key = "__add_category__") {
                    FilterChip(
                        selected = false,
                        onClick = { showAddCategoryDialog = true },
                        leadingIcon = {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("تصنيف جديد") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0xFF334155).copy(alpha = 0.9f),
                            labelColor = Color.White,
                        ),
                    )
                }
            }

            if (!prefs.useSystemCamera) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isCapturing) Color.Gray else Color.White)
                        .clickable(enabled = !isCapturing) {
                            isCapturing = true
                            val file = storageManager.createCaptureFile()
                            cameraController.takePhoto(
                                outputFile = file,
                                onSaved = { savedFile -> handleCapturedFile(savedFile) },
                                onError = { err ->
                                    captureFeedback = err
                                    isCapturing = false
                                },
                            )
                        }
                )
            }
        }
    }

    if (showAddCategoryDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text("إضافة تصنيف جديد") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("مثلاً: سمك، رحلة، عائلة") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newName.trim()
                        if (trimmed.isNotEmpty()) {
                            scope.launch { repository.addCategory(trimmed) }
                        }
                        showAddCategoryDialog = false
                    },
                ) {
                    Text("إضافة")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) {
                    Text("إلغاء")
                }
            },
        )
    }
}
