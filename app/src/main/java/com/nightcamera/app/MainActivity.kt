package com.nightcamera.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), SensorEventListener {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var sensorManager: SensorManager
    private val mainHandler = Handler()
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var useFrontCamera = false
    private var flashEnabled = false
    private var antiShake = true
    private var lastMotion = 0f
    private var captureWaitingForSteady = false
    private var captureInProgress = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.CAMERA] == true) {
            startCamera()
        } else {
            status.text = "برای استفاده از دوربین، مجوز دوربین را فعال کن."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        buildInterface()
        requestCameraPermissions()
    }

    override fun onResume() {
        super.onResume()
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        mainHandler.removeCallbacksAndMessages(null)
        captureWaitingForSteady = false
        super.onPause()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun buildInterface() {
        val backgroundColor = Color.rgb(8, 13, 10)
        val panelColor = Color.rgb(20, 29, 23)
        val accentColor = Color.rgb(190, 235, 143)
        val textColor = Color.rgb(232, 239, 233)
        val mutedColor = Color.rgb(145, 161, 149)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(backgroundColor)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(12))
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        brand.addView(label("NIGHT CAMERA", 22f, accentColor, true).apply {
            letterSpacing = 0.06f
        })
        brand.addView(label("LOW LIGHT  •  MOBILE PRO", 9f, mutedColor).apply {
            letterSpacing = 0.12f
        })
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("●  READY", 10f, accentColor, true).apply {
            background = rounded(Color.rgb(28, 48, 32), 30)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        })
        root.addView(header)

        val viewfinder = FrameLayout(this).apply {
            background = rounded(Color.rgb(24, 34, 27), 22, Color.rgb(55, 75, 59))
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply {
                bottomMargin = dp(12)
            }
        }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        viewfinder.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        val liveTag = label("● LIVE", 9f, Color.WHITE, true).apply {
            background = rounded(0xB8000000.toInt(), 8)
            setPadding(dp(9), dp(6), dp(9), dp(6))
        }
        viewfinder.addView(liveTag, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.START
            setMargins(dp(10), dp(10), 0, 0)
        })

        val focusMark = label("＋", 30f, 0xCCFFFFFF.toInt()).apply {
            gravity = Gravity.CENTER
        }
        viewfinder.addView(focusMark, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))

        val bottomHint = label("KEEP STEADY  •  HIGH QUALITY", 9f, Color.WHITE, true).apply {
            background = rounded(0x99000000.toInt(), 8)
            setPadding(dp(9), dp(6), dp(9), dp(6))
        }
        viewfinder.addView(bottomHint, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(10)
        })
        root.addView(viewfinder)

        status = label("در حال آماده‌سازی دوربین...", 12f, textColor).apply {
            gravity = Gravity.CENTER
            background = rounded(panelColor, 12, Color.rgb(43, 61, 47))
            setPadding(dp(10), dp(11), dp(10), dp(11))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            }
        }
        root.addView(status)

        fun controlRow(topMargin: Int = 0) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(topMargin)
            }
        }

        fun makeButton(
            title: String,
            primary: Boolean = false,
            action: (Button) -> Unit
        ) = Button(this).apply {
            text = title
            textSize = if (primary) 14f else 11f
            isAllCaps = false
            minHeight = dp(if (primary) 54 else 46)
            minimumHeight = minHeight
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setTextColor(if (primary) Color.rgb(12, 20, 13) else textColor)
            background = rounded(
                if (primary) accentColor else Color.rgb(29, 41, 32),
                if (primary) 18 else 13,
                if (primary) Color.TRANSPARENT else Color.rgb(54, 72, 57)
            )
            stateListAnimator = null
            setOnClickListener { action(this) }
        }

        fun addButton(row: LinearLayout, button: Button, weight: Float = 1f) {
            row.addView(button, LinearLayout.LayoutParams(0, -2, weight).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }

        val shutterRow = controlRow()
        addButton(shutterRow, makeButton("●  ثبت عکس", true) { takePhoto() }, 1.35f)
        addButton(shutterRow, makeButton("تعویض دوربین") {
            useFrontCamera = !useFrontCamera
            startCamera()
        })
        root.addView(shutterRow)

        val featureRow = controlRow(7)
        addButton(featureRow, makeButton("ضدلرزش: روشن") { button ->
            antiShake = !antiShake
            button.text = if (antiShake) "ضدلرزش: روشن" else "ضدلرزش: خاموش"
            status.text = if (antiShake) {
                "تشخیص حرکت فعال است؛ برای عکس واضح‌تر گوشی را ثابت نگه دار."
            } else {
                "ثبت عکس بدون انتظار برای ثبات حرکت."
            }
        })
        addButton(featureRow, makeButton("فلاش: خاموش") { button ->
            flashEnabled = !flashEnabled
            imageCapture?.flashMode =
                if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            button.text = if (flashEnabled) "فلاش: روشن" else "فلاش: خاموش"
        })
        root.addView(featureRow)

        val adjustRow = controlRow(7)
        addButton(adjustRow, makeButton("− زوم") { changeZoom(0.8f) })
        addButton(adjustRow, makeButton("+ زوم") { changeZoom(1.25f) })
        addButton(adjustRow, makeButton("نوردهی −") { changeExposure(-1) })
        addButton(adjustRow, makeButton("نوردهی +") { changeExposure(1) })
        root.addView(adjustRow)

        root.addView(label("OFFLINE CAMERA  •  NIGHT CAMERA", 8f, mutedColor).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            setPadding(0, dp(9), 0, 0)
        })

        setContentView(root)
    }

    private fun requestCameraPermissions() {
        val requested = mutableListOf(Manifest.permission.CAMERA)
        if (android.os.Build.VERSION.SDK_INT <= 28) {
            requested.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        val missing = requested.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startCamera() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(100)
                    .build()
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, selector, preview, capture)
                imageCapture = capture
                capture.flashMode =
                    if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                status.text = if (useFrontCamera) {
                    "دوربین جلو فعال است • کیفیت عکس روی حداکثر"
                } else {
                    "دوربین عقب فعال است • کیفیت عکس روی حداکثر"
                }
            } catch (exception: Exception) {
                status.text = "راه‌اندازی دوربین ناموفق بود: ${exception.localizedMessage ?: "خطای نامشخص"}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun changeZoom(factor: Float) {
        val zoom = camera?.cameraInfo?.zoomState?.value ?: return
        val target = (zoom.zoomRatio * factor).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
        camera?.cameraControl?.setZoomRatio(target)
    }

    private fun changeExposure(direction: Int) {
        val exposure = camera?.cameraInfo?.exposureState ?: return
        if (!exposure.isExposureCompensationSupported) {
            status.text = "تنظیم نوردهی در این دوربین پشتیبانی نمی‌شود."
            return
        }
        val range = exposure.exposureCompensationRange
        val target = (exposure.exposureCompensationIndex + direction)
            .coerceIn(range.lower, range.upper)
        camera?.cameraControl?.setExposureCompensationIndex(target)
    }

    private fun takePhoto() {
        if (captureInProgress || captureWaitingForSteady) return
        val capture = imageCapture ?: run {
            status.text = "دوربین هنوز آماده نیست."
            return
        }
        if (antiShake && lastMotion > 0.18f) {
            captureWaitingForSteady = true
            status.text = "لطفاً گوشی را ثابت نگه دار..."
            mainHandler.postDelayed({
                captureWaitingForSteady = false
                takePhoto()
            }, 400)
            return
        }

        captureInProgress = true
        val filename = "NIGHT_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NIGHT_CAMERA")
            }
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()

        status.text = "در حال ثبت عکس با کیفیت بالا..."
        capture.takePicture(output, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    captureInProgress = false
                    status.text = "عکس در پوشه Pictures/NIGHT_CAMERA ذخیره شد."
                }

                override fun onError(exception: ImageCaptureException) {
                    captureInProgress = false
                    status.text = "ذخیره عکس ناموفق بود: ${exception.message ?: "خطای دوربین"}"
                }
            })
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = sqrt(x * x + y * y + z * z)
        lastMotion = kotlin.math.abs(magnitude - SensorManager.GRAVITY_EARTH)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
