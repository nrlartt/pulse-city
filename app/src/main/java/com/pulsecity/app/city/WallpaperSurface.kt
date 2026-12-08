package com.pulsecity.app.city

import android.opengl.EGL14.*
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal class WallpaperSurface(
    private val city: CityRenderer,
    threadName: String = "pulse-wallpaper-gl",
    private val frameIntervalMillis: Long = FRAME_INTERVAL_MS,
) {
    private val thread = HandlerThread(threadName).apply { start() }
    private val handler = Handler(thread.looper)
    @Volatile private var visible = false
    private var nativeSurface: Surface? = null
    private var width = 0
    private var height = 0
    private var retries = 0
    private var display: EGLDisplay = EGL_NO_DISPLAY
    private var context: EGLContext = EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL_NO_SURFACE

    private val frame = object : Runnable {
        override fun run() {
            val start = SystemClock.uptimeMillis()
            val target = nativeSurface ?: return
            if (!target.isValid) return
            try {
                if (context == EGL_NO_CONTEXT) initialize(target)
                city.draw()
                require(eglSwapBuffers(display, surface)) { "eglSwapBuffers ${eglGetError()}" }
                retries = 0
            } catch (error: Exception) {
                Log.w("PulseCity", "Wallpaper surface draw failed", error)
                releaseContext()
                if (visible && retries++ < 2) handler.postDelayed(this, 300)
                return
            }
            if (visible) {
                val next = if (city.source.reduceMotion) 60_000L - Math.floorMod(System.currentTimeMillis(), 60_000L)
                    else (frameIntervalMillis - SystemClock.uptimeMillis() + start).coerceAtLeast(0)
                handler.postDelayed(this, next)
            }
        }
    }

    fun attach(target: Surface, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        handler.post {
            if (target !== nativeSurface) releaseContext()
            nativeSurface = target
            this.width = width
            this.height = height
            retries = 0
            if (context != EGL_NO_CONTEXT) city.resize(width, height)
            reschedule()
        }
    }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        handler.post {
            if (this.visible) retries = 0
            reschedule()
        }
    }

    fun redraw() {
        handler.post { reschedule() }
    }

    fun detach() {
        val released = CountDownLatch(1)
        if (!handler.post {
                try {
                    handler.removeCallbacks(frame)
                    nativeSurface = null
                    releaseContext()
                } finally {
                    released.countDown()
                }
            }
        ) return
        released.await(1, TimeUnit.SECONDS)
    }

    fun close() {
        detach()
        thread.quitSafely()
    }

    fun closeAsync(onClosed: () -> Unit) {
        if (!handler.post {
                try {
                    handler.removeCallbacks(frame)
                    nativeSurface = null
                    releaseContext()
                } finally {
                    onClosed()
                    thread.quitSafely()
                }
            }
        ) onClosed()
    }

    private fun reschedule() {
        handler.removeCallbacks(frame)
        if (nativeSurface != null && visible) handler.post(frame)
    }

    private fun initialize(target: Surface) {
        display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
        require(display != EGL_NO_DISPLAY && eglInitialize(display, IntArray(2), 0, IntArray(2), 0))
        val attributes = intArrayOf(
            EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT_KHR
            EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
            EGL_RED_SIZE, 8,
            EGL_GREEN_SIZE, 8,
            EGL_BLUE_SIZE, 8,
            EGL_DEPTH_SIZE, 16,
            EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        require(eglChooseConfig(display, attributes, 0, configs, 0, configs.size, count, 0) && count[0] > 0)
        val config = requireNotNull(configs[0])
        context = eglCreateContext(display, config, EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE), 0)
        require(context != EGL_NO_CONTEXT) { "eglCreateContext ${eglGetError()}" }
        surface = eglCreateWindowSurface(display, config, target, intArrayOf(EGL_NONE), 0)
        require(surface != EGL_NO_SURFACE) { "eglCreateWindowSurface ${eglGetError()}" }
        require(eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent ${eglGetError()}" }
        eglSwapInterval(display, 1)
        city.create()
        city.resize(width, height)
    }

    private fun releaseContext() {
        if (display == EGL_NO_DISPLAY) return
        eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
        if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface)
        if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
        eglTerminate(display)
        eglReleaseThread()
        surface = EGL_NO_SURFACE
        context = EGL_NO_CONTEXT
        display = EGL_NO_DISPLAY
    }
}
