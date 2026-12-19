package com.gamepad.universal

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.gamepad.universal.model.GamepadState

class TvGamepadAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: TvGamepadAccessibilityService? = null
        var lastState = GamepadState()
    }

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { super.onDestroy(); if (instance === this) instance = null }

    fun injectState(newState: GamepadState) {
        if (!lastState.home && newState.home) performGlobalAction(GLOBAL_ACTION_HOME)
        if (!lastState.btnRight && newState.btnRight) performGlobalAction(GLOBAL_ACTION_BACK)
        if (!lastState.options && newState.options) performGlobalAction(GLOBAL_ACTION_RECENTS)
        if (!lastState.btnBottom && newState.btnBottom && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val dm = resources.displayMetrics
            val path = Path().apply { moveTo(dm.widthPixels / 2f, dm.heightPixels / 2f) }
            val stroke = GestureDescription.StrokeDescription(path, 0, 45)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }
        lastState = newState.copy()
    }
}
