package com.pulsecity.app.city

import android.app.WallpaperManager
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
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
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.WeatherStore
import com.pulsecity.app.data.WallpaperStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class PulseWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = PulseEngine()

    internal companion object {
        val cityIsForeground = MutableStateFlow(false)
    }

    private inner class PulseEngine : Engine() {
        private val city = CityRenderer(this@PulseWallpaperService, wallpaper = true)
        private val drawing = WallpaperSurface(city)
        private val store by lazy { CityStore.get(this@PulseWallpaperService) }
        private val weather by lazy { WeatherStore.get(this@PulseWallpaperService) }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val slop = ViewConfiguration.get(this@PulseWallpaperService).scaledTouchSlop
        private var viewing: Job? = null
        private var refreshing: Job? = null
        private var weatherRefresh: Job? = null
        private var launcherVisible = false
        private var touchX = 0f
        private var touchY = 0f
        private var tapCandidate = false
        private var lastTapAt = 0L

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            val settings = store.settings.value
            val local = weather.state.value.weather.takeIf { settings.localWeatherEnabled }
            city.source = SceneInput(
                snapshot = store.snapshot.value,
                watched = store.district.value.tokens.toSet(),
                districtBuildings = store.districtBuildings.value,
                theme = WallpaperStyle.fromKey(settings.effectiveTheme),
                weather = local,
                reduceMotion = settings.reduceMotion || !ValueAnimator.areAnimatorsEnabled(),
                zoneId = weather.state.value.zoneId.takeIf { settings.localWeatherEnabled },
            )
            scope.launch { cityIsForeground.collect { updateDrawingVisibility() } }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            launcherVisible = visible
            updateDrawingVisibility()
        }

        private fun updateDrawingVisibility() {
            val visible = launcherVisible && (isPreview || !cityIsForeground.value)
            drawing.setVisible(visible)
            if (visible && viewing == null) {
                viewing = scope.launch {
                    combine(store.snapshot, store.settings, store.district, store.districtBuildings, weather.state) { snapshot, settings, district, entries, conditions ->
                        val local = conditions.weather.takeIf { settings.localWeatherEnabled }
                        SceneInput(
                            snapshot, district.tokens.toSet(), entries, WallpaperStyle.fromKey(settings.effectiveTheme), local,
                            settings.reduceMotion || !ValueAnimator.areAnimatorsEnabled(),
                            conditions.zoneId.takeIf { settings.localWeatherEnabled },
                        )
                    }.distinctUntilChanged().collect {
                        city.source = it
                        drawing.redraw()
                    }
                }
                refreshing = scope.launch { store.refreshWhileVisible() }
                weatherRefresh = scope.launch {
                    store.settings.map { it.localWeatherEnabled }.distinctUntilChanged().collectLatest { enabled ->
                        if (enabled) weather.refreshWhileVisible()
                    }
                }
            } else if (!visible) {
                viewing?.cancel()
                refreshing?.cancel()
                weatherRefresh?.cancel()
                viewing = null
                refreshing = null
                weatherRefresh = null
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
            if (xOffset.isFinite() && xOffset in 0f..1f && !city.source.reduceMotion) city.parallax = (xOffset - .5f) * .9f
        }

        override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP && isVisible) openWallpaperTarget(x.toFloat(), y.toFloat())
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
                    if (tapCandidate && distanceOkay && event.eventTime - event.downTime < 500) openWallpaperTarget(event.x, event.y)
                    tapCandidate = false
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> tapCandidate = false
            }
        }

        private fun openWallpaperTarget(x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            if (now - lastTapAt < 650) return
            val building = city.pick(x, y)
            val intent = when {
                building != null -> {
                    val link = Uri.Builder().scheme("pulsecity").authority("token").appendPath(building.token)
                        .appendQueryParameter("pool", building.pool).build()
                    Intent(Intent.ACTION_VIEW, link).setPackage(packageName)
                }
                city.hitsPlatformCredit(x, y) -> Intent(Intent.ACTION_VIEW, Uri.parse(MarketSource.CoinGecko.url))
                else -> return
            }
            lastTapAt = now
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            } catch (error: SecurityException) {
                Log.w("PulseCity", "Launcher did not allow the wallpaper tap to open its target", error)
            } catch (error: ActivityNotFoundException) {
                Log.w("PulseCity", "No activity for the wallpaper tap target", error)
            }
        }

        override fun onDestroy() {
            scope.cancel()
            drawing.close()
            super.onDestroy()
        }
    }
}
