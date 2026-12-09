package com.pureguard.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class AppGuardAccessibilityService : AccessibilityService() {
    private var overlay: View? = null
    private var blockedPackage: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        val shouldBlock = packageName != applicationContext.packageName &&
            AppProtectionStore.isSelected(this, packageName)

        if (shouldBlock) {
            if (blockedPackage != packageName || overlay == null) {
                showBlockScreen(packageName)
            }
        } else {
            blockedPackage = null
            removeBlockScreen()
        }
    }

    override fun onInterrupt() {
        removeBlockScreen()
    }

    override fun onDestroy() {
        removeBlockScreen()
        super.onDestroy()
    }

    private fun showBlockScreen(packageName: String) {
        removeBlockScreen()
        blockedPackage = packageName

        val background = GradientDrawable().apply {
            setColor(Color.rgb(255, 247, 237))
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 48, 36, 48)
            this.background = background
            isClickable = true
            isFocusable = true
        }

        val title = TextView(this).apply {
            text = "Pause with PureGuard"
            textSize = 27f
            setTextColor(Color.rgb(67, 20, 7))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val message = TextView(this).apply {
            text = "You chose to restrict this app. Take a moment and choose something that supports your goals."
            textSize = 17f
            setTextColor(Color.rgb(154, 52, 18))
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 28)
        }

        val back = Button(this).apply {
            text = "Leave this app"
            setOnClickListener {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
        }

        panel.addView(title, LinearLayout.LayoutParams(-1, -2))
        panel.addView(message, LinearLayout.LayoutParams(-1, -2))
        panel.addView(back, LinearLayout.LayoutParams(-1, -2))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            getSystemService(WindowManager::class.java).addView(panel, params)
            overlay = panel
        } catch (_: Exception) {
            overlay = null
        }
    }

    private fun removeBlockScreen() {
        val current = overlay ?: return

        try {
            getSystemService(WindowManager::class.java).removeView(current)
        } catch (_: Exception) {
        }

        overlay = null
    }
}
