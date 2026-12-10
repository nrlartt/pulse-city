package com.pulsecity.app.city

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.util.Log
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.MarketSource
import java.io.IOException

internal object PlatformCredit {
    const val MIN_X = 12.32f
    const val MAX_X = 14.28f
    const val MIN_Z = 4.98f
    const val MAX_Z = 10.84f
    const val TEXTURE_UNIT = 2

    private const val WIDTH = 640
    private const val HEIGHT = 160
    private const val LOGO_REGION = 150f
    const val LOGO_U_END = LOGO_REGION / WIDTH

    fun source(snapshot: CitySnapshot): MarketSource? {
        val coinGeckoSky = when (snapshot.sky.source) {
            "fear-greed" -> snapshot.sky.fearGreed?.let { it in 0..100 } == true
            "market-change" -> snapshot.sky.marketChange24h?.isFinite() == true
            else -> false
        }
        return when (snapshot.marketSource) {
            MarketSource.Mixed, MarketSource.CoinGecko -> snapshot.marketSource
            MarketSource.GeckoTerminal -> if (coinGeckoSky) MarketSource.Mixed else MarketSource.GeckoTerminal
            null -> MarketSource.CoinGecko.takeIf { coinGeckoSky }
        }
    }

    fun providerAt(source: MarketSource, x: Float): MarketSource = when {
        source != MarketSource.Mixed -> source
        x < (MIN_X + MAX_X) / 2f -> MarketSource.CoinGecko
        else -> MarketSource.GeckoTerminal
    }

    fun load(assets: AssetManager, source: MarketSource): Int {
        val symbol = if (source == MarketSource.GeckoTerminal) null else coinGeckoSymbol(assets)
        val artwork = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val texture = IntArray(1)
        try {
            val canvas = Canvas(artwork)
            val mixed = source == MarketSource.Mixed
            if (source != MarketSource.GeckoTerminal) {
                val centerY = HEIGHT * (if (mixed) .25f else .5f)
                symbol?.let { drawSymbol(canvas, it, centerY, if (mixed) 59f else 92f) }
                drawLine(canvas, "CoinGecko", centerY, mixed)
            }
            if (source != MarketSource.CoinGecko) {
                drawLine(canvas, "GeckoTerminal", HEIGHT * (if (mixed) .75f else .5f), mixed)
            }

            glGenTextures(1, texture, 0)
            glBindTexture(GL_TEXTURE_2D, texture[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, artwork, 0)
            glGenerateMipmap(GL_TEXTURE_2D)
        } finally {
            artwork.recycle()
            symbol?.recycle()
        }
        return texture[0]
    }

    // Color CG Symbol from the official CoinGecko Brand Kit, reduced in resolution.
    private fun coinGeckoSymbol(assets: AssetManager): Bitmap? = try {
        assets.open("branding/coingecko-symbol.png").use { BitmapFactory.decodeStream(it) }
    } catch (error: IOException) {
        Log.w("PulseCity", "Platform attribution asset could not be loaded", error)
        null
    }

    private fun drawSymbol(canvas: Canvas, symbol: Bitmap, centerY: Float, height: Float) {
        val width = height * symbol.width / symbol.height * (WIDTH.toFloat() / HEIGHT) *
            ((MAX_X - MIN_X) / (MAX_Z - MIN_Z))
        val left = (LOGO_REGION - width) / 2f
        canvas.drawBitmap(symbol, null, RectF(left, centerY - height / 2f, left + width, centerY + height / 2f),
            Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun drawLine(canvas: Canvas, name: String, centerY: Float, mixed: Boolean) {
        val prefix = "Powered by"
        val left = LOGO_REGION + 10f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            textSize = if (mixed) 33f else 43f
        }
        val brandX = left + paint.measureText(prefix) + 12f
        val brand = Paint(paint).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            textSize = if (mixed) 48f else 64f
            textScaleX = ((WIDTH - brandX - 12f) / measureText(name)).coerceAtMost(1f)
        }
        val baseline = centerY - (brand.ascent() + brand.descent()) / 2f
        paint.alpha = 220
        canvas.drawText(prefix, left, baseline, paint)
        canvas.drawText(name, brandX, baseline, brand)
    }
}
