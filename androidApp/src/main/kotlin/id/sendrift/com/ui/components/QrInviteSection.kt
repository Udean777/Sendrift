package id.sendrift.com.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter

@Composable
internal fun QrCodeImage(
    content: String,
    modifier: Modifier = Modifier,
) {
    val bitmap =
        remember(content) {
            renderQrBitmap(content, sizePx = 480)
        } ?: return
    Image(
        bitmap = bitmap,
        contentDescription = "Invitation QR code",
        modifier =
            modifier
                .size(180.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(8.dp),
    )
}

private fun renderQrBitmap(
    content: String,
    sizePx: Int,
): ImageBitmap? =
    runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888).asImageBitmap()
    }.getOrNull()

@Composable
internal fun QrScannerDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onScanned: (String) -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasPermission = granted
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scan QR invitation") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (!hasPermission) {
                    Text(
                        "Camera permission is required to scan a Sendrift QR code.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Allow camera")
                    }
                } else {
                    Text(
                        "Point your camera at a Sendrift invitation QR code.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    CameraQrPreview(
                        onScanned = { value ->
                            onScanned(value)
                            onDismiss()
                        },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(12.dp)),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@SuppressLint("MissingPermission")
@Composable
private fun CameraQrPreview(
    onScanned: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reader = remember { QRCodeReader() }
    var detected by remember { mutableStateOf(false) }

    val cameraThread = remember { HandlerThread("sendrift-qr-cam").apply { start() } }
    val cameraHandler = remember { Handler(cameraThread.looper) }
    var cameraDevice by remember { mutableStateOf<CameraDevice?>(null) }
    var captureSession by remember { mutableStateOf<CameraCaptureSession?>(null) }
    var imageReader by remember { mutableStateOf<ImageReader?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            val ignoredSessionCloseResult = runCatching { captureSession?.close() }
            val ignoredDeviceCloseResult = runCatching { cameraDevice?.close() }
            val ignoredReaderCloseResult = runCatching { imageReader?.close() }
            cameraThread.quitSafely()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener =
                    object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            val manager = ctx.getSystemService(CameraManager::class.java) ?: return
                            val cameraId =
                                manager.cameraIdList.firstOrNull { id ->
                                    manager
                                        .getCameraCharacteristics(id)
                                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                                } ?: manager.cameraIdList.firstOrNull() ?: return

                            val yuvReader =
                                ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 2).also {
                                    imageReader = it
                                }
                            yuvReader.setOnImageAvailableListener({ ir ->
                                val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                                try {
                                    if (detected) return@setOnImageAvailableListener
                                    val plane = image.planes[0]
                                    val buffer = plane.buffer
                                    val bytes = ByteArray(buffer.remaining())
                                    buffer.get(bytes)
                                    val source =
                                        PlanarYUVLuminanceSource(
                                            bytes,
                                            plane.rowStride,
                                            image.height,
                                            0,
                                            0,
                                            image.width,
                                            image.height,
                                            false,
                                        )
                                    val result =
                                        runCatching {
                                            reader.decode(BinaryBitmap(HybridBinarizer(source)))
                                        }.getOrNull()
                                    val text = result?.text?.trim()
                                    if (!text.isNullOrEmpty()) {
                                        detected = true
                                        post { onScanned(text) }
                                    }
                                } finally {
                                    image.close()
                                }
                            }, cameraHandler)

                            try {
                                manager.openCamera(
                                    cameraId,
                                    object : CameraDevice.StateCallback() {
                                        override fun onOpened(device: CameraDevice) {
                                            cameraDevice = device
                                            surfaceTexture.setDefaultBufferSize(640, 480)
                                            val previewSurface = Surface(surfaceTexture)
                                            val request =
                                                device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                                    addTarget(previewSurface)
                                                    addTarget(yuvReader.surface)
                                                }
                                            val stateCallback =
                                                object : CameraCaptureSession.StateCallback() {
                                                    override fun onConfigured(session: CameraCaptureSession) {
                                                        captureSession = session
                                                        try {
                                                            session.setRepeatingRequest(request.build(), null, cameraHandler)
                                                        } catch (_: Exception) {
                                                            // The camera may already be closed when configuration completes.
                                                        }
                                                    }

                                                    override fun onConfigureFailed(session: CameraCaptureSession) = Unit
                                                }
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                                device.createCaptureSession(
                                                    SessionConfiguration(
                                                        SessionConfiguration.SESSION_REGULAR,
                                                        listOf(
                                                            OutputConfiguration(previewSurface),
                                                            OutputConfiguration(yuvReader.surface),
                                                        ),
                                                        { runnable -> cameraHandler.post(runnable) },
                                                        stateCallback,
                                                    ),
                                                )
                                            } else {
                                                @Suppress("DEPRECATION")
                                                device.createCaptureSession(
                                                    listOf(previewSurface, yuvReader.surface),
                                                    stateCallback,
                                                    cameraHandler,
                                                )
                                            }
                                        }

                                        override fun onDisconnected(device: CameraDevice) {
                                            device.close()
                                        }

                                        override fun onError(
                                            device: CameraDevice,
                                            error: Int,
                                        ) {
                                            device.close()
                                        }
                                    },
                                    cameraHandler,
                                )
                            } catch (_: Exception) {
                                // The camera can become unavailable after the permission check.
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
            }
        },
    )
}
