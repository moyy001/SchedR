package com.schedule.rachelding.ui.life

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import android.view.TextureView
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** One rear camera per visible scanner, no foreground service, no files, no recording. */
internal class DeviceCamera(
    context: Context,
    private val onRead: (DeviceResult) -> Unit,
    private val onReady: (Boolean) -> Unit,
    private val onFailure: () -> Unit,
) : TextureView.SurfaceTextureListener {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("CampusDeviceScan").apply { start() }
    private val worker = Handler(thread.looper)
    private val stopped = AtomicBoolean()
    private val delivered = AtomicBoolean()
    private var view: TextureView? = null
    private var angle = 0
    private var size: Size? = null
    // Accessed on the camera handler only.
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var surface: Surface? = null
    private var frames: ImageReader? = null
    private var focus = false
    private var flash = false
    private var torch = false
    private var nextRead = 0L

    fun attach(target: TextureView) {
        view = target
        target.surfaceTextureListener = this
        if (target.isAvailable) target.surfaceTexture?.let { open(it) }
    }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) = open(t)
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = fit()
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        close()
        return true
    }

    private fun fit() {
        val v = view ?: return
        val s = size ?: return
        val mapping = PreviewMapping.fit(
            s.width, s.height, v.width, v.height, angle, 90 * (v.display?.rotation ?: 0),
        ) ?: return
        v.setTransform(Matrix().apply {
            val cx = v.width / 2f
            val cy = v.height / 2f
            setScale(mapping.scaleX, mapping.scaleY, cx, cy)
            postRotate(mapping.turn, cx, cy)
        })
    }

    private fun guarded(action: () -> Unit) {
        if (stopped.get()) return
        try {
            action()
        } catch (_: Exception) {
            fail()
        }
    }

    @SuppressLint("MissingPermission") // Parent re-checks permission on every resume.
    private fun open(texture: SurfaceTexture) {
        worker.post {
            guarded {
                val service = checkNotNull(manager)
                val id = service.cameraIdList.first {
                    service.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] ==
                        CameraCharacteristics.LENS_FACING_BACK
                }
                val info = service.getCameraCharacteristics(id)
                val configs = checkNotNull(info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP])
                val previews = configs.getOutputSizes(SurfaceTexture::class.java).toSet()
                // Favour the native sensor aspect (normally 4:3), not a cropped movie mode.
                val area = info[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]
                val ratio = if (area == null || area.height() <= 0) 4f / 3 else area.width().toFloat() / area.height()
                val chosen = configs.getOutputSizes(ImageFormat.YUV_420_888)
                    .filter { it in previews && maxOf(it.width, it.height) <= 1920 }
                    .minBy { abs(it.width - 1280) + abs(it.height - 1280f / ratio.coerceIn(1f, 2f)) }
                flash = info[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true
                focus = info[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]
                    ?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true
                main.post {
                    if (!stopped.get()) {
                        angle = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0
                        size = chosen
                        fit()
                    }
                }
                texture.setDefaultBufferSize(chosen.width, chosen.height)
                surface = Surface(texture)
                frames = ImageReader.newInstance(chosen.width, chosen.height, ImageFormat.YUV_420_888, 3)
                    .apply { setOnImageAvailableListener(::consume, worker) }
                // Open callbacks on the main looper: a late onOpened must still close the camera.
                service.openCamera(id, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (stopped.get() || !worker.post { configure(camera) }) camera.close()
                    }
                    override fun onDisconnected(camera: CameraDevice) { camera.close(); fail() }
                    override fun onError(camera: CameraDevice, error: Int) { camera.close(); fail() }
                }, main)
            }
        }
    }

    @Suppress("DEPRECATION") // API 26-27 use the list-of-surfaces overload.
    private fun configure(camera: CameraDevice) {
        if (stopped.get()) { camera.close(); return }
        device = camera
        guarded {
            camera.createCaptureSession(
                listOf(checkNotNull(surface), checkNotNull(frames).surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(value: CameraCaptureSession) {
                        if (stopped.get()) { value.close(); return }
                        session = value
                        repeatPreview()
                        main.post { if (!stopped.get() && !delivered.get()) onReady(flash) }
                    }
                    override fun onConfigureFailed(value: CameraCaptureSession) { value.close(); fail() }
                }, worker,
            )
        }
    }

    fun toggleTorch(enabled: Boolean) {
        if (!stopped.get()) worker.post {
            if (enabled != torch) { torch = enabled; repeatPreview() }
        }
    }

    private fun repeatPreview() = guarded {
        val active = session ?: return@guarded
        val request = checkNotNull(device).createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(checkNotNull(surface))
            addTarget(checkNotNull(frames).surface)
            if (focus) set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            if (flash) set(CaptureRequest.FLASH_MODE,
                if (torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
        }.build()
        active.setRepeatingRequest(request, null, worker)
    }

    private fun consume(reader: ImageReader) = guarded {
        reader.acquireLatestImage()?.use { frame ->
            val now = SystemClock.elapsedRealtime()
            if (delivered.get() || now < nextRead) return@use
            nextRead = now + 230L
            val y = frame.planes[0]
            if (y.pixelStride != 1) { fail(); return@use }
            val result = ScanPixels.fromCamera(frame.width, frame.height, y.rowStride, y.buffer)
            if (result != null && delivered.compareAndSet(false, true)) {
                main.post { if (!stopped.get()) onRead(result) }
            }
        }
    }

    private fun fail() {
        if (delivered.compareAndSet(false, true)) main.post { if (!stopped.get()) onFailure() }
    }

    fun close() {
        if (!stopped.compareAndSet(false, true)) return
        view?.surfaceTextureListener = null
        view = null
        worker.post {
            runCatching { session?.close() }
            runCatching { device?.close() }
            runCatching { frames?.close() }
            runCatching { surface?.release() }
            thread.quitSafely()
        }
    }
}
