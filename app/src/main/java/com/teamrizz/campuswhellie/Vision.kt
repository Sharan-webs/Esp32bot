package com.teamrizz.campuswhellie

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Base64
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.max

/** The camera, switched on only when the robot needs to see. */
class Vision(private val app: Context, private val owner: LifecycleOwner, private val log: (String) -> Unit) {
    var on = false
        private set

    private val worker = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null

    @Volatile private var want = false
    @Volatile private var frame: String? = null
    @Volatile private var seq = 0L

    fun turn(enable: Boolean) {
        if (enable == on) return
        on = enable
        log("Camera ${if (enable) "ON" else "OFF"}")
        if (!enable) {
            runCatching { provider?.unbindAll() }
            provider = null
            return
        }
        val future = ProcessCameraProvider.getInstance(app)
        future.addListener({
            try {
                if (!on) return@addListener
                val p = future.get()
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(worker) { proxy ->
                    try {
                        if (want) {
                            want = false
                            var bmp = proxy.toBitmap()
                            val scale = 512f / max(bmp.width, bmp.height)
                            val m = Matrix().apply {
                                if (scale < 1f) postScale(scale, scale)
                                postRotate(proxy.imageInfo.rotationDegrees.toFloat())
                            }
                            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                            val out = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 55, out)
                            frame = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            seq++
                        }
                    } catch (_: Exception) {
                    } finally {
                        proxy.close()
                    }
                }
                p.unbindAll()
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
                provider = p
            } catch (e: Exception) {
                log("Camera error: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(app))
    }

    /** A fresh picture, or null if the camera is off or not ready in time. */
    suspend fun look(): String? {
        if (!on) return null
        val before = seq
        repeat(80) {
            if (provider != null) want = true
            delay(30)
            if (seq != before) return frame
        }
        return null
    }

    fun close() {
        turn(false)
        worker.shutdown()
    }
}
