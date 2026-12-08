package com.pulsecity.app.city

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.LocalWeather
import com.pulsecity.app.data.WallpaperStyle
import java.time.ZoneId
import kotlin.math.abs

class CityPreviewView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private var input = SceneInput()
    private var city: CityRenderer? = null
    private var parallax = 0f
    private var drawing: WallpaperSurface? = null
    private var target: Surface? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var active = true
    private var readyToDraw = false
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var touchStartShift = 0f
    private var dragging = false
    var onTokenSelected: ((token: String, pool: String) -> Unit)? = null

    init {
        surfaceTextureListener = this
        isClickable = true
        contentDescription = "3D market city. Drag to turn, or tap a building to open its token."
    }

    fun submit(
        snapshot: CitySnapshot?,
        watchedTokens: Set<String> = emptySet(),
        theme: String = "market",
        districtBuildings: List<CityBuilding> = emptyList(),
        weather: LocalWeather? = null,
        reduceMotion: Boolean = false,
        zoneId: ZoneId? = null,
    ) {
        val input = SceneInput(
            snapshot = snapshot,
            watched = watchedTokens,
            districtBuildings = districtBuildings,
            theme = WallpaperStyle.fromKey(theme),
            weather = weather,
            reduceMotion = reduceMotion || !ValueAnimator.areAnimatorsEnabled(),
            zoneId = zoneId,
        )
        if (input == this.input) return
        this.input = input
        city?.source = input
        if (active) drawing?.redraw()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateVisibility()
    }

    override fun onDetachedFromWindow() {
        drawing?.setVisible(false)
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateVisibility()
    }

    fun setAnimationActive(enabled: Boolean) {
        active = enabled
        updateVisibility()
    }

    private fun updateVisibility() {
        drawing?.setVisible(readyToDraw && active && isAttachedToWindow && windowVisibility == View.VISIBLE)
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val surface = Surface(texture)
        target = surface
        val renderer = CityRenderer(context, wallpaper = false).also {
            it.source = input
            it.parallax = parallax
        }
        city = renderer
        drawing = WallpaperSurface(renderer, "pulse-preview-gl", frameIntervalMillis = 50L).also {
            it.attach(surface, width, height)
        }
        // Let Android's UI renderer present the first screen frame before starting the EGL preview.
        val start = Runnable {
            if (target === surface) {
                readyToDraw = true
                updateVisibility()
            }
        }
        if (Build.VERSION.SDK_INT >= 29 && isHardwareAccelerated && viewTreeObserver.isAlive) {
            viewTreeObserver.registerFrameCommitCallback { post(start) }
        } else {
            postDelayed(start, 500L)
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        target?.let { drawing?.attach(it, width, height) }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        val surface = target
        val renderer = drawing
        readyToDraw = false
        city = null
        target = null
        drawing = null
        val release = {
            surface?.release()
            texture.release()
        }
        if (renderer != null) renderer.closeAsync(release) else release()
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchStartX = event.x
                touchStartY = event.y
                touchStartShift = parallax
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - touchStartX
                val dy = event.y - touchStartY
                if (!dragging && abs(dx) > slop && abs(dx) > abs(dy)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    parallax = (touchStartShift - dx / width.coerceAtLeast(1) * 3f).coerceIn(-3f, 3f)
                    city?.parallax = parallax
                    if (input.reduceMotion) drawing?.redraw()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging && abs(event.y - touchStartY) <= slop && abs(event.x - touchStartX) <= slop &&
                    SystemClock.uptimeMillis() - event.downTime < 500
                ) {
                    performClick()
                    city?.pick(event.x, event.y)?.let { onTokenSelected?.invoke(it.token, it.pool) }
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
