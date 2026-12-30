package com.nightcamera.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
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
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var useFrontCamera = false
    private var flashEnabled = false
    private var steadySince = 0L
    private var lastMotion = 0f
    private var antiShake = true

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.CAMERA] == true) startCamera()
        else status.text = "برای استفاده از دوربین، مجوز لازم است."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        buildInterface()
        requestCameraPermissions()
    }

    override fun onResume() {
        super.onResume()
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.also {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    private fun requestCameraPermissions() {
        val permissions = mutableListOf(Manifest.permission.CAMERA)
        if (android.os.Build.VERSION.SDK_INT <= 28) permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startCamera() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun buildInterface() {
        val page = 0xFF090D0B.toInt()
        val panel = 0xFF141B17.toInt()
        val accent = 0xFFB7E38A.toInt()
        val muted = 0xFF9BA99E.toInt()

        fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
        fun rounded(color: Int, radius: Int = 16, stroke: Int = 0): GradientDrawable =
            GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(radius).toFloat()
                if (stroke != 0) setStroke(dp(1), stroke)
            }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(page)
            setPadding(dp(14), dp(10), dp(14), dp(12))
            layoutParams = ViewGroup.LayoutParams(-1, -1)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(5), dp(4), dp(12))
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        brand.addView(TextView(this).apply {
            text = "NIGHT CAMERA"
            textSize = 21f
            setTextColor(accent)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            letterSpacing = 0.08f
        })
        brand.addView(TextView(this).apply {
            text = "MOBILE PHOTOGRAPHY  •  PRO"
            textSize = 9f
            setTextColor(muted)
            letterSpacing = 0.13f
        })
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "●  READY"
            textSize = 10f
            setTextColor(accent)
            background = rounded(0xFF1D2A20.toInt(), 20)
            setPadding(dp(11), dp(7), dp(11), dp(7))
        })

        val previewFrame = android.widget.FrameLayout(this).apply {
            background = rounded(0xFF202720.toInt(), 20, 0xFF354238.toInt())
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply {
                bottomMargin = dp(12)
            }
        }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        previewFrame.addView(previewView, android.widget.FrameLayout.LayoutParams(-1, -1))
        val previewTag = TextView(this).apply {
            text = "LIVE VIEW"
            textSize = 9f
            setTextColor(0xFFFFFFFF.toInt())
            background = rounded(0x99000000.toInt(), 8)
            setPadding(dp(9), dp(5), dp(9), dp(5))
        }
        previewFrame.addView(previewTag, android.widget.FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.START
            setMargins(dp(10), dp(10), 0, 0)
        })

        status = TextView(this).apply {
            text = "در حال آماده‌سازی دوربین..."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFFDCE8DE.toInt())
            background = rounded(panel, 12, 0xFF26352A.toInt())
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            }
        }

        fun row(top: Int = 0) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(top)
            }
        }

        fun button(label: String, primary: Boolean = false, action: (Button) -> Unit) =
            Button(this).apply {
                text = label
                textSize = 12f
                isAllCaps = false
                minHeight = dp(46)
                minimumHeight = dp(46)
                setPadding(dp(8), dp(5), dp(8), dp(5))
                setTextColor(if (primary) 0xFF10170F.toInt() else 0xFFE0E9E1.toInt())
                background = rounded(
                    if (primary) accent else 0xFF202A23.toInt(),
                    14,
                    if (primary) 0 else 0xFF35463A.toInt()
                )
                stateListAnimator = null
                setOnClickListener { action(this) }
            }

        fun addWeighted(target: LinearLayout, view: Button, weight: Float = 1f) {
            target.addView(view, LinearLayout.LayoutParams(0, -2, weight).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }

        val mainControls = row()
        addWeighted(mainControls, button("●  عکس گرفتن", true) { takePhoto() }, 1.35f)
        addWeighted(mainControls, button("تعویض دوربین") {
            useFrontCamera = !useFrontCamera
            startCamera()
        })

        val settings = row(7)
        addWeighted(settings, button("ضد لرزش: روشن") {
            antiShake = !antiShake
            it.text = if (antiShake) "ضد لرزش: روشن" else "ضد لرزش: خاموش"
        })
        addWeighted(settings, button("فلاش: خاموش") {
            flashEnabled = !flashEnabled
            imageCapture?.flashMode =
                if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            it.text = if (flashEnabled) "فلاش: روشن" else "فلاش: خاموش"
        })

        val adjustments = row(7)
        addWeighted(adjustments, button("− زوم") { changeZoom(0.8f) })
        addWeighted(adjustments, button("+ زوم") { changeZoom(1.25f) })
        addWeighted(adjustments, button("نوردهی −") { changeExposure(-1) })
        addWeighted(adjustments, button("نوردهی +") { changeExposure(1) })

        root.addView(header)
        root.addView(previewFrame)
        root.addView(status)
        root.addView(mainControls)
        root.addView(settings)
        root.addView(adjustments)
        setContentView(root)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(100)
                    .build()
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                    else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, selector, preview, imageCapture)
                imageCapture?.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                status.text = if (useFrontCamera) "دوربین جلو • کیفیت حداکثری" else "دوربین عقب • کیفیت حداکثری"
            } catch (e: Exception) {
                status.text = "دوربین در دسترس نیست: ${e.localizedMessage ?: "خطا"}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun changeZoom(factor: Float) {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        camera?.cameraControl?.setZoomRatio((state.zoomRatio * factor).coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }

    private fun changeExposure(direction: Int) {
        val state = camera?.cameraInfo?.exposureState ?: return
        if (!state.isExposureCompensationSupported) {
            status.text = "تنظیم نوردهی در این دوربین پشتیبانی نمی‌شود."
            return
        }
        val range = state.exposureCompensationRange
        val next = (state.exposureCompensationIndex + direction).coerceIn(range.lower, range.upper)
        camera?.cameraControl?.setExposureCompensationIndex(next)
    }

    private fun takePhoto() {
        val capture = imageCapture ?: run {
            status.text = "دوربین هنوز آماده نیست."
            return
        }
        if (antiShake && lastMotion > 0.12f) {
            status.text = "گوشی را ثابت نگه دار؛ ضدلرزش منتظر ثبات است..."
            android.os.Handler(mainLooper).postDelayed({ takePhoto() }, 350)
            return
        }
        val name = "NIGHT_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (android.os.Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NIGHT_CAMERA")
        }
        val options = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        status.text = "در حال ثبت عکس با کیفیت بالا..."
        capture.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    status.text = "عکس با موفقیت در گالری ذخیره شد."
                }
                override fun onError(exception: ImageCaptureException) {
                    status.text = "ذخیره عکس ناموفق بود: ${exception.message}"
                }
            })
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = sqrt(x*x + y*y + z*z)
        lastMotion = kotlin.math.abs(magnitude - SensorManager.GRAVITY_EARTH)
        if (lastMotion < 0.12f) {
            if (steadySince == 0L) steadySince = System.currentTimeMillis()
        } else steadySince = 0L
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
