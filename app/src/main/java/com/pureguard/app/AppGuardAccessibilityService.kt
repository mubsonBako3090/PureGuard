package com.pureguard.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/** Real-time, local screen analysis for apps explicitly selected by the user. */
class AppGuardAccessibilityService : AccessibilityService() {
    private var overlay: View? = null
    private var activePackage: String? = null
    private var scanner: NsfwImageScanner? = null
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var scanning = false
    @Volatile private var flaggedForCurrentScreen = false
    private var lastCaptureAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        if (packageName == applicationContext.packageName) return

        if (packageName != activePackage) {
            activePackage = packageName
            flaggedForCurrentScreen = false
            removeBlockScreen()
        }
        if (!RealTimeProtectionStore.isEnabled(this) ||
            !AppProtectionStore.isSelected(this, packageName) ||
            flaggedForCurrentScreen || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        val now = SystemClock.elapsedRealtime()
        if (scanning || now - lastCaptureAt < CAPTURE_INTERVAL_MS) return
        lastCaptureAt = now
        captureAndAnalyse()
    }

    private fun captureAndAnalyse() {
        scanning = true
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, worker,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        val bitmap = try {
                            Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false)
                        } catch (_: Exception) { null }
                        result.hardwareBuffer.close()
                        if (bitmap == null) {
                            scanning = false
                            return
                        }
                        worker.execute {
                            try {
                                val localScanner = scanner ?: NsfwImageScanner(applicationContext).also { scanner = it }
                                val detection = localScanner.scan(bitmap)
                                if (detection.flagged && !flaggedForCurrentScreen) {
                                    flaggedForCurrentScreen = true
                                    runOnUiThread { showContentBlockScreen() }
                                    getSharedPreferences("pureguard_live_stats", MODE_PRIVATE).edit()
                                        .putLong("detections", getSharedPreferences("pureguard_live_stats", MODE_PRIVATE).getLong("detections", 0L) + 1L)
                                        .apply()
                                }
                            } catch (_: Exception) {
                                // A failed scan must never crash or freeze the foreground app.
                            } finally {
                                bitmap.recycle()
                                scanning = false
                            }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        scanning = false
                    }
                })
        } catch (_: Exception) {
            scanning = false
        }
    }

    private fun runOnUiThread(action: () -> Unit) {
        android.os.Handler(mainLooper).post(action)
    }

    override fun onInterrupt() { removeBlockScreen() }

    override fun onDestroy() {
        removeBlockScreen()
        try { scanner?.close() } catch (_: Exception) { }
        scanner = null
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun showContentBlockScreen() {
        if (overlay != null) return
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 48, 36, 48)
            background = GradientDrawable().apply {
                setColor(Color.rgb(255, 247, 237))
                cornerRadius = 28f
            }
            isClickable = true
            isFocusable = true
        }
        val title = TextView(this).apply {
            text = "PureGuard detected potentially explicit content"
            textSize = 24f
            setTextColor(Color.rgb(67, 20, 7))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val message = TextView(this).apply {
            text = "This screen has been covered as a precaution. AI detection can make mistakes. You can leave this content and continue safely."
            textSize = 16f
            setTextColor(Color.rgb(154, 52, 18))
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 24)
        }
        val leave = Button(this).apply {
            text = "Leave this content"
            setOnClickListener { performGlobalAction(GLOBAL_ACTION_BACK) }
        }
        panel.addView(title, LinearLayout.LayoutParams(-1, -2))
        panel.addView(message, LinearLayout.LayoutParams(-1, -2))
        panel.addView(leave, LinearLayout.LayoutParams(-1, -2))
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        try {
            getSystemService(WindowManager::class.java).addView(panel, params)
            overlay = panel
        } catch (_: Exception) { overlay = null }
    }

    private fun removeBlockScreen() {
        val current = overlay ?: return
        try { getSystemService(WindowManager::class.java).removeView(current) } catch (_: Exception) { }
        overlay = null
    }

    companion object { private const val CAPTURE_INTERVAL_MS = 1200L }
}
