package com.omarzarifa.homelens.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.extensions.ExtensionMode
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.omarzarifa.homelens.camera.CameraCapabilities
import com.omarzarifa.homelens.camera.CameraXCaptureController
import com.omarzarifa.homelens.camera.PhotoStorageManager
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import com.omarzarifa.homelens.worker.UploadScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    repository: HomeLensRepository,
    pendingCount: Int,
    onOpenQueue: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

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
    var isVideoMode by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var serverOnline by remember { mutableStateOf<Boolean?>(null) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var activeExtensionMode by remember { mutableIntStateOf(ExtensionMode.AUTO) }
    var aspectRatio by remember { mutableIntStateOf(AspectRatio.RATIO_4_3) }
    var showGrid by remember { mutableStateOf(false) }
    var timerSeconds by remember { mutableIntStateOf(0) }
    var countdownValue by remember { mutableIntStateOf(0) }
    var showExposurePanel by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }

    var capabilities by remember { mutableStateOf(CameraCapabilities()) }
    var currentZoom by remember { mutableFloatStateOf(1f) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }

    fun handleCapturedFile(file: File, mediaType: String = "photo") {
        scope.launch {
            runCatching {
                repository.enqueueCapturedPhoto(
                    file = file,
                    category = prefs.selectedCategory,
                    mediaType = mediaType,
                )
                UploadScheduler.enqueueImmediate(context, prefs.wifiOnly)
                val kind = if (mediaType == "video") "الفيديو" else "الصورة"
                captureFeedback = "تم حفظ $kind مؤقتاً وجاري الرفع إلى «${prefs.selectedCategory}»"
            }.onFailure { err ->
                captureFeedback = err.localizedMessage ?: "فشل تجهيز الملف للرفع"
            }
            isCapturing = false
        }
    }

    fun startRecordingInternal(withAudio: Boolean) {
        val file = storageManager.createVideoCaptureFile()
        cameraController.startVideoRecording(
            outputFile = file,
            withAudio = withAudio,
            onStarted = {
                isRecording = true
                recordingSeconds = 0
            },
            onFinalized = { savedFile ->
                isRecording = false
                recordingSeconds = 0
                handleCapturedFile(savedFile, mediaType = "video")
            },
            onError = { err ->
                isRecording = false
                recordingSeconds = 0
                captureFeedback = err
            },
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        startRecordingInternal(withAudio = granted)
    }

    fun toggleVideoRecording() {
        if (isRecording) {
            cameraController.stopVideoRecording()
            return
        }
        val hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (hasAudio) {
            startRecordingInternal(withAudio = true)
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            while (isRecording) {
                delay(1_000)
                recordingSeconds++
            }
        }
    }

    fun triggerCapture() {
        if (isCapturing) return
        scope.launch {
            isCapturing = true
            if (timerSeconds > 0) {
                for (sec in timerSeconds downTo 1) {
                    countdownValue = sec
                    delay(1_000)
                }
                countdownValue = 0
            }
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

    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1_500)
            focusTapOffset = null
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

            LaunchedEffect(lensFacing, prefs.maximizeQuality, activeExtensionMode, aspectRatio, isVideoMode) {
                runCatching {
                    capabilities = cameraController.bindCamera(
                        lifecycleOwner = lifecycleOwner,
                        previewView = previewView,
                        lensFacing = lensFacing,
                        flashMode = flashMode,
                        maximizeQuality = prefs.maximizeQuality,
                        isVideoMode = isVideoMode,
                        requestedExtensionMode = activeExtensionMode,
                        aspectRatio = aspectRatio,
                    )
                    currentZoom = cameraController.getCurrentZoomRatio()
                    exposureIndex = 0
                }.onFailure { err ->
                    if (err !is kotlinx.coroutines.CancellationException) {
                        captureFeedback = "تعذر تشغيل الكاميرا: ${err.localizedMessage}"
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            focusTapOffset = offset
                            cameraController.focusAt(offset.x, offset.y)
                        }
                    }
                    .pointerInput(capabilities.minZoomRatio, capabilities.maxZoomRatio) {
                        detectTransformGestures { _, _, zoomChange, _ ->
                            if (abs(zoomChange - 1f) > 0.01f) {
                                val next = (currentZoom * zoomChange)
                                    .coerceIn(capabilities.minZoomRatio, capabilities.maxZoomRatio)
                                currentZoom = next
                                cameraController.setZoomRatio(next)
                            }
                        }
                    }
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize(),
                )

                if (showGrid) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val lineColor = Color.White.copy(alpha = 0.35f)
                        val thirdW = size.width / 3f
                        val thirdH = size.height / 3f
                        drawLine(lineColor, Offset(thirdW, 0f), Offset(thirdW, size.height), strokeWidth = 1.5f)
                        drawLine(lineColor, Offset(thirdW * 2, 0f), Offset(thirdW * 2, size.height), strokeWidth = 1.5f)
                        drawLine(lineColor, Offset(0f, thirdH), Offset(size.width, thirdH), strokeWidth = 1.5f)
                        drawLine(lineColor, Offset(0f, thirdH * 2), Offset(size.width, thirdH * 2), strokeWidth = 1.5f)
                    }
                }

                focusTapOffset?.let { pt ->
                    val halfPx = with(density) { 30.dp.roundToPx() }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(pt.x.roundToInt() - halfPx, pt.y.roundToInt() - halfPx) }
                            .size(60.dp)
                            .border(2.dp, Color(0xFFFACC15), CircleShape)
                    )
                }

                if (countdownValue > 0) {
                    Text(
                        text = countdownValue.toString(),
                        color = Color.White,
                        fontSize = 72.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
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
                    text = "تلتقط الصورة بكاميرا Google Pixel الأصلية وتُحفظ مباشرة في مجلد التطبيق الخاص ثم تُرفع إلى «${prefs.selectedCategory}» وتُحذف بعد التحقق.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFCBD5E1),
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = { launchSystemCamera() }) {
                    Text("فتح كاميرا الجهاز للتصوير")
                }
            }
        }

        // Top overlay bar: live server status + camera quick tools
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                            serverOnline == true -> "متصل"
                            serverOnline == false -> "حفظ مؤقت"
                            else -> "فحص..."
                        }
                        Text(text = label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (!prefs.useSystemCamera) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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

                        IconButton(onClick = { showGrid = !showGrid }) {
                            Icon(
                                if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff,
                                contentDescription = "الشبكة",
                                tint = if (showGrid) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }

                        IconButton(onClick = {
                            timerSeconds = when (timerSeconds) {
                                0 -> 3
                                3 -> 10
                                else -> 0
                            }
                        }) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Timer,
                                    contentDescription = "مؤقت",
                                    tint = if (timerSeconds > 0) MaterialTheme.colorScheme.primary else Color.White,
                                )
                                if (timerSeconds > 0) {
                                    Text(
                                        text = "$timerSeconds",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.offset(y = 8.dp),
                                    )
                                }
                            }
                        }

                        IconButton(onClick = { showExposurePanel = !showExposurePanel }) {
                            Icon(
                                Icons.Default.Tune,
                                contentDescription = "الإضاءة",
                                tint = if (showExposurePanel) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }

                        OutlinedButton(
                            onClick = { launchSystemCamera() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Pixel", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            }

            if (!prefs.useSystemCamera && showExposurePanel) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (aspectRatio == AspectRatio.RATIO_4_3) "4:3" else "16:9",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                            .clickable {
                                aspectRatio = if (aspectRatio == AspectRatio.RATIO_4_3) {
                                    AspectRatio.RATIO_16_9
                                } else {
                                    AspectRatio.RATIO_4_3
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    if (capabilities.exposureRange.upper > capabilities.exposureRange.lower) {
                        Text("إضاءة", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = exposureIndex.toFloat(),
                            onValueChange = {
                                val rounded = it.roundToInt()
                                exposureIndex = rounded
                                cameraController.setExposureIndex(rounded)
                            },
                            valueRange = capabilities.exposureRange.lower.toFloat()..
                                capabilities.exposureRange.upper.toFloat(),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Text(
                            text = "المس الشاشة للتركيز",
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        // Bottom controls: zoom pills, camera modes, category chips, shutter + switch camera
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(top = 8.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            captureFeedback?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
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

            if (!prefs.useSystemCamera) {
                val zoomPresets = remember(capabilities.minZoomRatio, capabilities.maxZoomRatio) {
                    buildList {
                        if (capabilities.minZoomRatio <= 0.65f) add(capabilities.minZoomRatio to "0.5")
                        add(1f to "1x")
                        if (capabilities.maxZoomRatio >= 2f) add(2f to "2")
                        if (capabilities.maxZoomRatio >= 5f) add(5f to "5")
                        if (capabilities.maxZoomRatio >= 10f) add(10f to "10")
                    }
                }
                if (zoomPresets.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            zoomPresets.forEach { (ratio, label) ->
                                val active = abs(currentZoom - ratio) < 0.25f
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) Color.White else Color.Transparent)
                                        .clickable {
                                            currentZoom = ratio
                                            cameraController.setZoomRatio(ratio)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) Color.Black else Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }

                if (capabilities.availableModes.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 4.dp),
                    ) {
                        items(capabilities.availableModes, key = { it.extensionMode }) { opt ->
                            val selected = activeExtensionMode == opt.extensionMode
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                                modifier = Modifier.clickable { activeExtensionMode = opt.extensionMode },
                            ) {
                                Text(
                                    text = opt.label,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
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
                        label = { Text("جديد") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0xFF334155).copy(alpha = 0.9f),
                            labelColor = Color.White,
                        ),
                    )
                }
            }

            if (!prefs.useSystemCamera) {
                Spacer(modifier = Modifier.height(8.dp))
                if (isRecording) {
                    val mins = recordingSeconds / 60
                    val secs = recordingSeconds % 60
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFFDC2626),
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        Text(
                            text = String.format(java.util.Locale.US, "● %02d:%02d", mins, secs),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (!isVideoMode) Color.White else Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.clickable { isVideoMode = false },
                        ) {
                            Text(
                                text = "صورة",
                                color = if (!isVideoMode) Color.Black else Color.White,
                                fontWeight = if (!isVideoMode) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isVideoMode) Color(0xFFDC2626) else Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.clickable { isVideoMode = true },
                        ) {
                            Text(
                                text = "فيديو",
                                color = Color.White,
                                fontWeight = if (isVideoMode) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(modifier = Modifier.size(48.dp))
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(if (isRecording) 18.dp else 6.dp)
                            .clip(if (isRecording) RoundedCornerShape(10.dp) else CircleShape)
                            .background(
                                when {
                                    isVideoMode -> Color(0xFFEF4444)
                                    isCapturing -> Color.Gray
                                    else -> Color.White
                                }
                            )
                            .clickable(enabled = !isCapturing || isVideoMode) {
                                if (isVideoMode) {
                                    toggleVideoRecording()
                                } else {
                                    triggerCapture()
                                }
                            }
                    )
                    IconButton(
                        enabled = !isRecording,
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else {
                                CameraSelector.LENS_FACING_BACK
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                    ) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "تبديل العدسة", tint = Color.White)
                    }
                }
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
