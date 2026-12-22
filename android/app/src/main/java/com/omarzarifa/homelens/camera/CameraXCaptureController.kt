package com.omarzarifa.homelens.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.guava.await
import java.io.File
import java.util.concurrent.Executor

class CameraXCaptureController(
    private val context: Context,
) {
    private var imageCapture: ImageCapture? = null
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)

    suspend fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        flashMode: Int,
        maximizeQuality: Boolean,
    ): Boolean {
        val cameraProvider = ProcessCameraProvider.getInstance(context).await()
        val baseSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        // Use OEM camera extensions (Auto/HDR) when the device supports them for native-grade quality.
        val effectiveSelector = runCatching {
            val extensionsManager = ExtensionsManager.getInstanceAsync(context, cameraProvider).await()
            when {
                extensionsManager.isExtensionAvailable(baseSelector, ExtensionMode.AUTO) ->
                    extensionsManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.AUTO)
                extensionsManager.isExtensionAvailable(baseSelector, ExtensionMode.HDR) ->
                    extensionsManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.HDR)
                else -> baseSelector
            }
        }.getOrDefault(baseSelector)

        val preview = Preview.Builder()
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        val resolutionSelector = ResolutionSelector.Builder()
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
            .setResolutionSelector(resolutionSelector)
            .build()

        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(lifecycleOwner, effectiveSelector, preview, capture)
        imageCapture = capture
        return effectiveSelector != baseSelector
    }

    fun updateFlashMode(flashMode: Int) {
        imageCapture?.flashMode = flashMode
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
}
