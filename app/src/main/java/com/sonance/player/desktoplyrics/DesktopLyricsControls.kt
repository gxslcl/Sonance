package com.sonance.player.desktoplyrics

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.LinearLayout

/** Keeps the controls measured while collapsed and blocks interaction during fade-out. */
internal class DesktopLyricsControls(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    var isExpanded = false
        set(value) {
            field = value
            importantForAccessibility = if (value) {
                IMPORTANT_FOR_ACCESSIBILITY_AUTO
            } else {
                IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean =
        !isExpanded || super.onInterceptTouchEvent(event)
}
