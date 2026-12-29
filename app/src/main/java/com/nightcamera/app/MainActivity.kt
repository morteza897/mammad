package com.nightcamera.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private var useFrontCamera = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else status.text = "برای اجرای دوربین، مجوز لازم است."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED) startCamera()
        else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101510.toInt())
            layoutParams = ViewGroup.LayoutParams(-1, -1)
        }
        val header = TextView(this).apply {
            text = "NIGHT CAMERA"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(0xFFB7D69A.toInt())
            setPadding(12, 18, 12, 18)
        }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        status = TextView(this).apply {
            text = "آماده‌سازی دوربین..."
            gravity = Gravity.CENTER
            setTextColor(0xFFD7DFD1.toInt())
            setPadding(8, 10, 8, 10)
        }
        val switchButton = Button(this).apply {
            text = "تغییر دوربین جلو / عقب"
            setOnClickListener {
                useFrontCamera = !useFrontCamera
                startCamera()
            }
        }
        root.addView(header)
        root.addView(previewView)
        root.addView(status)
        root.addView(switchButton)
        setContentView(root)
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                    else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, preview)
                status.text = if (useFrontCamera) "دوربین جلو فعال است" else "دوربین عقب فعال است"
            } catch (error: Exception) {
                status.text = "خطا در راه‌اندازی دوربین: ${error.localizedMessage ?: "نامشخص"}"
            }
        }, ContextCompat.getMainExecutor(this))
    }
}
