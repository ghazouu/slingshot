package com.example.slingshot

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent

/** Double-tap on the home screen to run [action] (the Tasks / Boo's room menu). */
class QuickOpen(ctx: Context, private val action: () -> Unit) {

    private val detector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            action()
            return true
        }
    })

    fun feed(ev: MotionEvent) {
        detector.onTouchEvent(ev)
    }
}
