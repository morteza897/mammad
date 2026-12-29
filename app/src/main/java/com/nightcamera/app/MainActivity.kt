package com.nightcamera.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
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
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101510.toInt())
            layoutParams = ViewGroup.LayoutParams(-1, -1)
        }
        val header = TextView(this).apply {
            text = "NIGHT CAMERA  •  PRO"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(0xFFB7D69A.toInt())
            setPadding(8, 12, 8, 12)
        }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        status = TextView(this).apply {
            text = "در حال آماده‌سازی..."
            gravity = Gravity.CENTER
            setTextColor(0xFFD7DFD1.toInt())
            setPadding(6, 8, 6, 8)
        }
        fun row() = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun button(label: String, action: (Button) -> Unit) = Button(this).apply {
            text = label
            textSize = 12f
            setOnClickListener { action(this) }
        }
        val controls = row()
        controls.addView(button("عکس گرفتن") { takePhoto() }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(button("جلو / عقب") {
            useFrontCamera = !useFrontCamera
            startCamera()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val settings = row()
        settings.addView(button("ضد لرزش: روشن") {
            antiShake = !antiShake
            (it as Button).text = if (antiShake) "ضد لرزش: روشن" else "ضد لرزش: خاموش"
        }, LinearLayout.LayoutParams(0, -2, 1f))
        settings.addView(button("فلاش") {
            flashEnabled = !flashEnabled
            imageCapture?.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            (it as Button).text = if (flashEnabled) "فلاش: روشن" else "فلاش: خاموش"
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val zoom = row()
        zoom.addView(button("− زوم") { changeZoom(0.8f) }, LinearLayout.LayoutParams(0, -2, 1f))
        zoom.addView(button("+ زوم") { changeZoom(1.25f) }, LinearLayout.LayoutParams(0, -2, 1f))
        zoom.addView(button("نوردهی +") { changeExposure(1) }, LinearLayout.LayoutParams(0, -2, 1f))
        zoom.addView(button("نوردهی −") { changeExposure(-1) }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)
        root.addView(previewView)
        root.addView(status)
        root.addView(controls)
        root.addView(settings)
        root.addView(zoom)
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
