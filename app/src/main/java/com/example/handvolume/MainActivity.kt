package com.example.handvolume

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

class MainActivity : ComponentActivity() {

    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var volume: ProgressBar
    private lateinit var startStop: Button
    private lateinit var phoneVolume: PhoneVolumeControl

    private val worker = Executors.newSingleThreadExecutor()
    private val uiPending = AtomicBoolean(false)
    private var provider: ProcessCameraProvider? = null
    private var analyzer: ImageAnalysis? = null
    private var myHands: HandLandmarker? = null // worker thread only
    private var lastTimestamp = -1L
    @Volatile private var running = false
    @Volatile private var session = 0

    private val permission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { allowed ->
        if (allowed) startCamera()
        else status.text = "Camera permission denied. Tap START to try again."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        phoneVolume = PhoneVolumeControl(this)
        volumeControlStream = AudioManager.STREAM_MUSIC
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Simple Android dashboard, equivalent to the Streamlit screen.
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(Color.rgb(245, 247, 250))
        }
        val title = TextView(this).apply {
            text = "Hand Gesture Volume Control"
            textSize = 24f
            setTextColor(Color.rgb(20, 30, 45))
        }
        layout.addView(title)
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            contentDescription = "Processed camera video with hand landmarks"
        }
        layout.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        status = TextView(this).apply {
            text = "Tap START to enable phone volume control."
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(8))
        }
        layout.addView(status)
        volume = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = phoneVolume.volumePercent()
            contentDescription = "Media volume percentage"
        }
        layout.addView(volume, LinearLayout.LayoutParams(-1, dp(12)))
        startStop = Button(this).apply {
            text = "START"
            setOnClickListener {
                if (running) stopCamera()
                else if (ContextCompat.checkSelfPermission(
                        this@MainActivity, Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED) startCamera()
                else permission.launch(Manifest.permission.CAMERA)
            }
        }
        layout.addView(startStop)
        layout.addView(TextView(this).apply {
            text = "Spread fingers: volume up\nPinch fingers: volume down\nMedium distance: hold volume"
            textSize = 15f
        })
        setContentView(layout)
    }

    private fun dp(n: Int): Int = (n * resources.displayMetrics.density).toInt()

    private fun startCamera() {
        if (running || isFinishing || isDestroyed) return
        running = true
        val token = ++session
        startStop.text = "STOP"
        status.text = "Starting camera and hand model…"
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (!running || token != session || isDestroyed) return@addListener
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(640, 480))
                    .setTargetRotation(preview.display?.rotation ?: 0)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analyzer = analysis
                analysis.setAnalyzer(worker) { frame -> processFrame(frame, token) }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis
                )
            } catch (e: Exception) {
                stopCamera("Camera error: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun getHandModel(): HandLandmarker {
        myHands?.let { return it }
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder()
                .setModelAssetPath("hand_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumHands(1)
            .build()
        return HandLandmarker.createFromOptions(applicationContext, options)
            .also { myHands = it }
    }

    private fun processFrame(frame: ImageProxy, token: Int) {
        try {
            if (!running || token != session) return
            val rotation = frame.imageInfo.rotationDegrees
            val raw = frame.toBitmap()
            val matrix = Matrix().apply {
                postRotate(rotation.toFloat())
                postScale(-1f, 1f) // Mirror front camera like cv2.flip(image, 1).
            }

            val image = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)

            val timestamp = maxOf(SystemClock.uptimeMillis(), lastTimestamp + 1)
            lastTimestamp = timestamp

            // FIX: Copy bitmap before closing MediaPipe image
            val drawn = requireNotNull(image.copy(Bitmap.Config.ARGB_8888, true))

            val mpImage = BitmapImageBuilder(image).build()
            val result = try {
                getHandModel().detectForVideo(mpImage, timestamp)
            } finally { mpImage.close() }

            if (!running || token != session) return

            val canvas = Canvas(drawn)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            var message = "No hand detected"


            val hand = result.landmarks().firstOrNull()
            if (hand != null && hand.size >= 21) {
                val w = drawn.width.toFloat()
                val h = drawn.height.toFloat()
                fun x(id: Int) = hand[id].x() * w
                fun y(id: Int) = hand[id].y() * h

                // Draw the 21 landmarks, matching the desktop project.
                paint.color = Color.WHITE
                for (id in hand.indices) canvas.drawCircle(x(id), y(id), 3f, paint)

                val x1 = x(8) // Index finger
                val y1 = y(8)
                val x2 = x(4) // Thumb
                val y2 = y(4)

                paint.color = Color.GREEN
                paint.strokeWidth = 5f
                canvas.drawLine(x1, y1, x2, y2, paint)
                paint.color = Color.YELLOW
                canvas.drawCircle(x1, y1, 8f, paint)
                paint.color = Color.RED
                canvas.drawCircle(x2, y2, 8f, paint)

                // Scale to a 640px reference frame for phone resolutions.
                val dist = hypot(x2 - x1, y2 - y1) * 640f / maxOf(w, h)
                if (running && token == session) {
                    message = "${phoneVolume.processDistance(dist)} | Distance: ${dist.toInt()}"
                }
            }

            val percent = phoneVolume.volumePercent()
            if (uiPending.compareAndSet(false, true)) {
                runOnUiThread {
                    try {
                        if (running && token == session && !isDestroyed) {
                            preview.setImageBitmap(drawn)
                            status.text = "$message | Volume: $percent%"
                            volume.progress = percent
                        }
                    } finally { uiPending.set(false) }
                }
            }
        } catch (e: Exception) {
            runOnUiThread {
                if (running && token == session) stopCamera("Processing error: ${e.message}")
            }
        } finally { frame.close() }
    }

    private fun stopCamera(message: String = "Stopped. Tap START to resume.") {
        running = false
        session++
        analyzer?.clearAnalyzer()
        provider?.unbindAll()
        analyzer = null
        preview.setImageDrawable(null)
        startStop.text = "START"
        status.text = message
        volume.progress = phoneVolume.volumePercent()
    }

    override fun onStop() {
        stopCamera()
        super.onStop()
    }

    override fun onDestroy() {
        // Close the detector after pending analysis work finishes.
        worker.execute { myHands?.close(); myHands = null }
        worker.shutdown()
        super.onDestroy()
    }
}
