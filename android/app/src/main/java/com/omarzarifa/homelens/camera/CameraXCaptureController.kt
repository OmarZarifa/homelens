package com.omarzarifa.homelens.camera

import android.annotation.SuppressLint
import android.content.Context
import android.util.Range
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.guava.await
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

data class CameraModeOption(
    val extensionMode: Int,
    val label: String,
)

data class CameraCapabilities(
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val exposureRange: Range<Int> = Range(0, 0),
    val exposureStep: Float = 0f,
    val availableModes: List<CameraModeOption> = listOf(CameraModeOption(ExtensionMode.NONE, "عادي")),
)

class CameraXCaptureController(
    private val context: Context,
) {
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var camera: Camera? = null
    private var cachedPreviewView: PreviewView? = null
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)

    suspend fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        flashMode: Int,
        maximizeQuality: Boolean,
        isVideoMode: Boolean = false,
        requestedExtensionMode: Int = ExtensionMode.AUTO,
        aspectRatio: Int = AspectRatio.RATIO_4_3,
    ): CameraCapabilities {
        cachedPreviewView = previewView
        stopVideoRecording()

        val cameraProvider = ProcessCameraProvider.getInstance(context).await()
        val baseSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        val aspectStrategy = if (aspectRatio == AspectRatio.RATIO_16_9 || isVideoMode) {
            AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        } else {
            AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        }

        val preview = Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspectStrategy)
                    .build()
            )
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        cameraProvider.unbindAll()

        val boundCamera: Camera
        val availableModes: List<CameraModeOption>

        if (isVideoMode) {
            val qualitySelector = QualitySelector.from(
                Quality.HIGHEST,
                FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD),
            )
            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()
            val vCapture = VideoCapture.withOutput(recorder)
            boundCamera = cameraProvider.bindToLifecycle(lifecycleOwner, baseSelector, preview, vCapture)
            videoCapture = vCapture
            imageCapture = null
            availableModes = emptyList()
        } else {
            val extensionsManager = runCatching {
                ExtensionsManager.getInstanceAsync(context, cameraProvider).await()
            }.getOrNull()

            val modeCandidates = listOf(
                CameraModeOption(ExtensionMode.NONE, "عادي"),
                CameraModeOption(ExtensionMode.AUTO, "تلقائي"),
                CameraModeOption(ExtensionMode.HDR, "HDR"),
                CameraModeOption(ExtensionMode.NIGHT, "ليلي"),
                CameraModeOption(ExtensionMode.BOKEH, "بورتريه"),
            )

            availableModes = modeCandidates.filter { opt ->
                opt.extensionMode == ExtensionMode.NONE ||
                    (extensionsManager?.isExtensionAvailable(baseSelector, opt.extensionMode) == true)
            }

            val activeMode = if (availableModes.any { it.extensionMode == requestedExtensionMode }) {
                requestedExtensionMode
            } else {
                availableModes.firstOrNull { it.extensionMode == ExtensionMode.AUTO }?.extensionMode
                    ?: ExtensionMode.NONE
            }

            val effectiveSelector = if (activeMode != ExtensionMode.NONE && extensionsManager != null) {
                runCatching {
                    extensionsManager.getExtensionEnabledCameraSelector(baseSelector, activeMode)
                }.getOrDefault(baseSelector)
            } else {
                baseSelector
            }

            val captureResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(aspectStrategy)
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                .build()

            val captureMode = if (maximizeQuality) {
                ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            } else {
                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            }

            val capture = ImageCapture.Builder()
                .setCaptureMode(captureMode)
                .setJpegQuality(100)
                .setFlashMode(flashMode)
                .setResolutionSelector(captureResolutionSelector)
                .build()

            boundCamera = cameraProvider.bindToLifecycle(lifecycleOwner, effectiveSelector, preview, capture)
            imageCapture = capture
            videoCapture = null
        }

        camera = boundCamera
        val zoomState = boundCamera.cameraInfo.zoomState.value
        val exposureState = boundCamera.cameraInfo.exposureState

        return CameraCapabilities(
            minZoomRatio = zoomState?.minZoomRatio ?: 1f,
            maxZoomRatio = zoomState?.maxZoomRatio ?: 1f,
            exposureRange = if (exposureState.isExposureCompensationSupported) {
                exposureState.exposureCompensationRange
            } else {
                Range(0, 0)
            },
            exposureStep = if (exposureState.isExposureCompensationSupported) {
                exposureState.exposureCompensationStep.toFloat()
            } else {
                0f
            },
            availableModes = availableModes,
        )
    }

    fun updateFlashMode(flashMode: Int) {
        imageCapture?.flashMode = flashMode
    }

    fun setZoomRatio(ratio: Float) {
        val cam = camera ?: return
        val zoomState = cam.cameraInfo.zoomState.value ?: return
        val clamped = ratio.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        cam.cameraControl.setZoomRatio(clamped)
    }

    fun getCurrentZoomRatio(): Float {
        return camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f
    }

    fun setExposureIndex(index: Int) {
        val cam = camera ?: return
        val state = cam.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val clamped = index.coerceIn(
            state.exposureCompensationRange.lower,
            state.exposureCompensationRange.upper,
        )
        cam.cameraControl.setExposureCompensationIndex(clamped)
    }

    fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        val view = cachedPreviewView ?: return
        val point = view.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    fun takePhoto(
        outputFile: File,
        onSaved: (File) -> Unit,
        onError: (String) -> Unit,
    ) {
        val capture = imageCapture
        if (capture == null) {
            onError("الكاميرا غير جاهزة بعد")
            return
        }

        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
        capture.takePicture(
            outputOptions,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onSaved(outputFile)
                }

                override fun onError(exception: ImageCaptureException) {
                    outputFile.delete()
                    onError(exception.localizedMessage ?: "فشل التقاط الصورة")
                }
            },
        )
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        outputFile: File,
        withAudio: Boolean,
        onStarted: () -> Unit,
        onFinalized: (File) -> Unit,
        onError: (String) -> Unit,
    ) {
        val vCapture = videoCapture
        if (vCapture == null) {
            onError("وضع الفيديو غير جاهز بعد")
            return
        }

        val outputOptions = FileOutputOptions.Builder(outputFile).build()
        val pending = vCapture.output.prepareRecording(context, outputOptions).let { rec ->
            if (withAudio) rec.withAudioEnabled() else rec
        }

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (!event.hasError() && outputFile.isFile && outputFile.length() > 0L) {
                        onFinalized(outputFile)
                    } else {
                        outputFile.delete()
                        onError("فشل تسجيل الفيديو (${event.error})")
                    }
                }
            }
        }
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }
}
