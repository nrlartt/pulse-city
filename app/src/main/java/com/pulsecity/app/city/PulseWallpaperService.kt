package com.pulsecity.app.city

import android.app.WallpaperManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.ViewConfiguration
import com.pulsecity.app.data.CityStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

class PulseWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = PulseEngine()

    private inner class PulseEngine : Engine() {
        private val city = CityRenderer(this@PulseWallpaperService, wallpaper = true)
        private val drawing = WallpaperSurface(city)
        private val store by lazy { CityStore.get(this@PulseWallpaperService) }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val slop = ViewConfiguration.get(this@PulseWallpaperService).scaledTouchSlop
        private var viewing: Job? = null
        private var refreshing: Job? = null
        private var touchX = 0f
        private var touchY = 0f
        private var tapCandidate = false
        private var lastTapAt = 0L

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            city.source = SceneInput(
                snapshot = store.snapshot.value,
                watched = store.district.value.tokens.toSet(),
                neonNight = store.settings.value.effectiveTheme == "neon",
                night = store.settings.value.effectiveTheme == "night",
                districtBuildings = store.districtBuildings.value,
            )
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            drawing.setVisible(visible)
            if (visible && viewing == null) {
                viewing = scope.launch {
                    combine(store.snapshot, store.settings, store.district, store.districtBuildings) { snapshot, settings, district, entries ->
                        SceneInput(snapshot, district.tokens.toSet(), settings.effectiveTheme == "neon", settings.effectiveTheme == "night", entries)
                    }.collect { city.source = it }
                }
                refreshing = scope.launch { store.refreshWhileVisible() }
            } else if (!visible) {
                viewing?.cancel()
                refreshing?.cancel()
                viewing = null
                refreshing = null
                tapCandidate = false
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawing.attach(holder.surface, width, height)
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            drawing.redraw()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            drawing.detach()
            super.onSurfaceDestroyed(holder)
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xOffsetStep: Float, yOffsetStep: Float, xPixelOffset: Int, yPixelOffset: Int) {
            if (xOffset.isFinite() && xOffset in 0f..1f) city.parallax = (xOffset - .5f) * .9f
        }

        override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP && isVisible) openBuilding(x.toFloat(), y.toFloat())
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (!isVisible) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchX = event.x
                    touchY = event.y
                    tapCandidate = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - touchX) > slop || abs(event.y - touchY) > slop) tapCandidate = false
                }
                MotionEvent.ACTION_UP -> {
                    val distanceOkay = abs(event.x - touchX) <= slop && abs(event.y - touchY) <= slop
                    if (tapCandidate && distanceOkay && event.eventTime - event.downTime < 500) openBuilding(event.x, event.y)
                    tapCandidate = false
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> tapCandidate = false
            }
        }

        private fun openBuilding(x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            if (now - lastTapAt < 650) return
            val building = city.pick(x, y) ?: return
            lastTapAt = now
            val deeplink = Uri.Builder().scheme("pulsecity").authority("token").appendPath(building.token)
                .appendQueryParameter("pool", building.pool).build()
            try {
                startActivity(Intent(Intent.ACTION_VIEW, deeplink).setPackage(packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            } catch (error: SecurityException) {
                Log.w("PulseCity", "Launcher did not allow the wallpaper tap to open the token", error)
            }
        }

        override fun onDestroy() {
            scope.cancel()
            drawing.close()
            super.onDestroy()
        }
    }
}
