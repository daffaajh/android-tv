package com.anyfilm.app.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.anyfilm.app.theme.CanvasDark
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import java.util.EnumMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** The same QR payload is not re-delivered faster than this (ms). */
private const val SAME_CODE_COOLDOWN_MS = 2_000L

/**
 * CameraX + ZXing QR scanner. Requests CAMERA on first composition, shows a
 * clear notice (with a retry and a settings shortcut) when the permission is
 * missing, and reports camera failures instead of crashing.
 */
@Composable
actual fun QrScannerView(
    modifier: Modifier,
    onQrScanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasCamera = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var denied by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (!granted) denied = true
    }

    // Ask once when the scanner appears; the system dialog is a no-op when the
    // permission is already granted or permanently denied.
    LaunchedEffect(hasCamera) {
        if (hasCamera && !hasPermission) {
            runCatching { launcher.launch(Manifest.permission.CAMERA) }.onFailure { denied = true }
        }
    }

    // Picking the permission back up from system settings resumes the scanner.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) {
                    hasPermission = true
                    denied = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = modifier.background(CanvasDark),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !hasCamera -> ScannerNotice(
                title = "Kamera tidak tersedia",
                message = "Perangkat ini tidak punya kamera. Masukkan kode dari QR TV di bawah.",
                modifier = Modifier.fillMaxSize(),
            )

            hasPermission && !cameraError -> CameraPreview(
                modifier = Modifier.fillMaxSize(),
                onQrScanned = onQrScanned,
                onCameraError = { cameraError = true },
            )

            cameraError -> ScannerNotice(
                title = "Kamera tidak bisa dibuka",
                message = "Masukkan kode dari QR TV di bawah, atau tutup lalu buka lagi dialog ini.",
                modifier = Modifier.fillMaxSize(),
            )

            else -> ScannerNotice(
                title = "Izin kamera diperlukan",
                message = "Scan QR TV membutuhkan kamera. Izinkan kamera, atau masukkan kode dari QR TV di bawah.",
                modifier = Modifier.fillMaxSize(),
                action = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        DarkPill("Izinkan kamera") {
                            runCatching { launcher.launch(Manifest.permission.CAMERA) }.onFailure { denied = true }
                        }
                        if (denied) {
                            Spacer(Modifier.height(Spacing.xs))
                            Text(
                                text = "Buka pengaturan",
                                style = EditorialType.caption,
                                color = JazeeraOrange,
                                modifier = Modifier
                                    .clickable {
                                        runCatching {
                                            val intent = Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", context.packageName, null),
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(intent)
                                        }
                                    }
                                    .padding(Spacing.xs),
                            )
                        }
                    }
                },
            )
        }
    }
}

/** Centered text notice shown inside the preview area instead of the camera. */
@Composable
private fun ScannerNotice(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.padding(Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = EditorialType.headlineSm, color = TextHeadline, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.xs))
        Text(message, style = EditorialType.caption, color = TextSecondary, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(Spacing.sm))
            action()
        }
    }
}

/**
 * Hosts a [PreviewView] and binds Preview + ImageAnalysis to the current
 * lifecycle. Everything is created inside [DisposableEffect] so leaving
 * composition unbinds the camera and stops the analyzer thread.
 */
@Composable
private fun CameraPreview(
    modifier: Modifier,
    onQrScanned: (String) -> Unit,
    onCameraError: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnScanned = rememberUpdatedState(onQrScanned)
    val latestOnError = rememberUpdatedState(onCameraError)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // COMPATIBLE (TextureView) renders reliably inside dialog windows.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }

    DisposableEffect(lifecycleOwner, previewView) {
        val disposed = AtomicBoolean(false)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        var provider: ProcessCameraProvider? = null

        val future = runCatching { ProcessCameraProvider.getInstance(context) }.getOrNull()
        if (future == null) {
            latestOnError.value()
        } else {
            future.addListener(
                {
                    if (disposed.get()) return@addListener
                    try {
                        val cameraProvider = future.get()
                        provider = cameraProvider
                        val selector = when {
                            cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ->
                                CameraSelector.DEFAULT_BACK_CAMERA
                            cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ->
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            else -> null
                        }
                        if (selector == null) {
                            latestOnError.value()
                            return@addListener
                        }
                        val preview = Preview.Builder().build().also { previewUseCase ->
                            previewUseCase.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                            .build()
                        analysis.setAnalyzer(
                            analysisExecutor,
                            QrCodeAnalyzer { value ->
                                mainExecutor.execute {
                                    if (!disposed.get()) latestOnScanned.value(value)
                                }
                            },
                        )
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    } catch (_: Exception) {
                        if (!disposed.get()) latestOnError.value()
                    }
                },
                mainExecutor,
            )
        }

        onDispose {
            disposed.set(true)
            runCatching { provider?.unbindAll() }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

/**
 * Turns Y-plane luminance of each camera frame into a ZXing luminance source,
 * rotates it upright and decodes QR codes only. Unreadable frames are skipped;
 * the image is always closed so CameraX keeps delivering frames.
 */
private class QrCodeAnalyzer(
    private val onScanned: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader().apply {
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java)
        hints[DecodeHintType.POSSIBLE_FORMATS] = listOf(BarcodeFormat.QR_CODE)
        hints[DecodeHintType.TRY_HARDER] = true
        hints[DecodeHintType.CHARACTER_SET] = "UTF-8"
        setHints(hints)
    }
    private var yPlane = ByteArray(0)
    private var rotated = ByteArray(0)
    private var lastText: String? = null
    private var lastAt = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes.firstOrNull() ?: return
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0) return
            val size = width * height
            if (yPlane.size < size) yPlane = ByteArray(size)
            if (!copyLuma(plane, width, height, yPlane)) return

            val data: ByteArray
            val dataWidth: Int
            val dataHeight: Int
            when (image.imageInfo.rotationDegrees) {
                90 -> {
                    if (rotated.size < size) rotated = ByteArray(size)
                    rotate90(yPlane, width, height, rotated)
                    data = rotated
                    dataWidth = height
                    dataHeight = width
                }
                180 -> {
                    if (rotated.size < size) rotated = ByteArray(size)
                    rotate180(yPlane, width, height, rotated)
                    data = rotated
                    dataWidth = width
                    dataHeight = height
                }
                270 -> {
                    if (rotated.size < size) rotated = ByteArray(size)
                    rotate270(yPlane, width, height, rotated)
                    data = rotated
                    dataWidth = height
                    dataHeight = width
                }
                else -> {
                    data = yPlane
                    dataWidth = width
                    dataHeight = height
                }
            }

            val source = PlanarYUVLuminanceSource(
                data, dataWidth, dataHeight, 0, 0, dataWidth, dataHeight, false,
            )
            val text = try {
                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text?.trim().orEmpty()
            } catch (_: ReaderException) {
                ""
            } catch (_: RuntimeException) {
                ""
            } finally {
                reader.reset()
            }
            if (text.isEmpty()) return

            val now = SystemClock.elapsedRealtime()
            if (text == lastText && now - lastAt < SAME_CODE_COOLDOWN_MS) return
            lastText = text
            lastAt = now
            onScanned(text)
        } catch (_: Exception) {
            // A malformed frame must never kill the analyzer thread.
        } finally {
            image.close()
        }
    }

    /** Copies the Y plane into [out] as a tightly packed width*height luma buffer. */
    private fun copyLuma(plane: ImageProxy.PlaneProxy, width: Int, height: Int, out: ByteArray): Boolean {
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val limit = buffer.limit()
        if (rowStride <= 0 || pixelStride <= 0 || limit <= 0) return false
        // duplicate() shares the bytes but has its own position, so absolute
        // reads never disturb CameraX's buffer.
        val dup = buffer.duplicate()
        if (pixelStride == 1) {
            for (y in 0 until height) {
                val rowStart = y * rowStride
                if (rowStart >= limit) break
                val length = minOf(width, limit - rowStart)
                dup.position(rowStart)
                dup.get(out, y * width, length)
            }
        } else {
            for (y in 0 until height) {
                val rowStart = y * rowStride
                if (rowStart >= limit) break
                for (x in 0 until width) {
                    val index = rowStart + x * pixelStride
                    if (index >= limit) break
                    out[y * width + x] = dup.get(index)
                }
            }
        }
        return true
    }

    /** 90° clockwise: destination is height x width. */
    private fun rotate90(src: ByteArray, width: Int, height: Int, dst: ByteArray) {
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                dst[x * height + (height - 1 - y)] = src[row + x]
            }
        }
    }

    private fun rotate180(src: ByteArray, width: Int, height: Int, dst: ByteArray) {
        val size = width * height
        for (i in 0 until size) dst[size - 1 - i] = src[i]
    }

    /** 90° counter-clockwise (270° clockwise): destination is height x width. */
    private fun rotate270(src: ByteArray, width: Int, height: Int, dst: ByteArray) {
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                dst[(width - 1 - x) * height + y] = src[row + x]
            }
        }
    }
}
