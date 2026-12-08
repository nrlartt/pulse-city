package com.pulsecity.app.city

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySnapshot
import kotlin.math.abs

class CityPreviewView(context: Context) : GLSurfaceView(context) {
    private val city = CityRenderer(context, wallpaper = false)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var active = true
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var touchStartShift = 0f
    private var dragging = false
    private val tick = object : Runnable {
        override fun run() {
            if (!active || !isAttachedToWindow || windowVisibility != View.VISIBLE) return
            requestRender()
            postDelayed(this, FRAME_INTERVAL_MS)
        }
    }

    var onTokenSelected: ((token: String, pool: String) -> Unit)? = null

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        setPreserveEGLContextOnPause(true)
        setRenderer(city)
        renderMode = RENDERMODE_WHEN_DIRTY
        isClickable = true
        contentDescription = "3D market city. Drag to turn, or tap a building to open its token."
    }

    fun submit(
        snapshot: CitySnapshot?,
        watchedTokens: Set<String> = emptySet(),
        theme: String = "market",
        districtBuildings: List<CityBuilding> = emptyList(),
    ) {
        val input = SceneInput(snapshot, watchedTokens, theme == "neon", theme == "night", districtBuildings)
        if (input != city.source) city.source = input
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        schedule()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        schedule()
    }

    override fun onResume() {
        super.onResume()
        active = true
        schedule()
    }

    override fun onPause() {
        active = false
        removeCallbacks(tick)
        super.onPause()
    }

    private fun schedule() {
        removeCallbacks(tick)
        if (active && isAttachedToWindow && windowVisibility == View.VISIBLE) post(tick)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchStartX = event.x
                touchStartY = event.y
                touchStartShift = city.parallax
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - touchStartX
                val dy = event.y - touchStartY
                if (!dragging && abs(dx) > slop && abs(dx) > abs(dy)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) city.parallax = (touchStartShift - dx / width.coerceAtLeast(1) * 3f).coerceIn(-3f, 3f)
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging && abs(event.y - touchStartY) <= slop && abs(event.x - touchStartX) <= slop &&
                    SystemClock.uptimeMillis() - event.downTime < 500
                ) {
                    performClick()
                    city.pick(event.x, event.y)?.let { onTokenSelected?.invoke(it.token, it.pool) }
                }
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
