package com.pulsecity.app.city

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.util.Log
import java.io.IOException

/** One support image per active GL scene, replaced when the wallpaper style changes. */
internal class BackdropTexture(private val assets: AssetManager) {
    private var loadedTheme: SceneTheme? = null
    private var texture = 0
    private var aspect = 2f / 3f

    fun bind(theme: SceneTheme, sky: CityRenderer.Program) {
        glActiveTexture(GL_TEXTURE1)
        if (theme != loadedTheme) {
            loadedTheme = theme
            if (texture != 0) glDeleteTextures(1, intArrayOf(texture), 0)
            texture = theme.artwork?.let(::load) ?: 0
        }
        glBindTexture(GL_TEXTURE_2D, texture)
        sky.sampler("uArtwork", 1)
        sky.value("uArtworkAspect", if (texture == 0) 0f else aspect)
        glActiveTexture(GL_TEXTURE0)
    }

    private fun load(path: String): Int {
        val bitmap = try {
            assets.open(path).use { BitmapFactory.decodeStream(it) }
        } catch (failure: IOException) {
            Log.w("PulseCity", "Backdrop asset could not be loaded: $path", failure)
            null
        } ?: return 0
        val handle = IntArray(1)
        try {
            aspect = bitmap.width.toFloat() / bitmap.height
            glGenTextures(1, handle, 0)
            glBindTexture(GL_TEXTURE_2D, handle[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
        } finally {
            bitmap.recycle()
        }
        return handle[0]
    }
}
