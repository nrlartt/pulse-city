package com.pulsecity.app

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.activity.ComponentActivity
import com.pulsecity.app.data.Candle
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.ui.change
import com.pulsecity.app.ui.dollars
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

internal data class PoolBrief(
    val building: CityBuilding,
    val candles: List<Candle>,
    val chartSource: String?,
    val chartProvider: MarketSource?,
    val marketSource: MarketSource?,
    val observedAt: String?,
) {
    val displayedChartProvider: MarketSource?
        get() = chartProvider?.takeIf { it != MarketSource.Mixed && candles.size >= 2 }
    val displayedScoreProvider: MarketSource?
        get() = building.riskSource?.takeIf { it != MarketSource.Mixed && building.gtScore != null }
}

internal fun poolUrl(pool: String): String = Uri.Builder().scheme("https").authority("www.geckoterminal.com")
    .appendPath("solana").appendPath("pools").appendPath(pool).build().toString()

internal object PoolShare {
    fun open(host: ComponentActivity, brief: PoolBrief) = host.lifecycleScope.launch {
        try {
            val stream = withContext(Dispatchers.IO) {
                val folder = File(host.cacheDir, "pool-briefs").apply { mkdirs() }
                folder.listFiles()?.sortedByDescending(File::lastModified)?.drop(7)?.forEach { it.delete() }
                val file = File.createTempFile("pulse-pool-", ".png", folder)
                val bitmap = render(brief)
                try {
                    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally {
                    bitmap.recycle()
                }
                FileProvider.getUriForFile(host, "${host.packageName}.pool.share", file)
            }
            host.startActivity(chooser(host, stream, brief))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(host, "Couldn’t create the pool card. Try again.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun chooser(host: Activity, uri: Uri, brief: PoolBrief): Intent {
        val building = brief.building
        val providers = listOfNotNull(brief.marketSource, brief.displayedChartProvider, brief.displayedScoreProvider).distinct()
        val caption = buildString {
            append("${building.symbol} on Solana · ${poolUrl(building.pool)}")
            providers.forEach { append("\n${it.credit} · ${it.url}") }
        }
        val content = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            clipData = ClipData.newUri(host.contentResolver, "Pulse City pool card", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(content, "Share pool card")
    }

    private fun render(brief: PoolBrief): Bitmap {
        val width = 1080
        val height = 1020
        val color = Color.rgb(229, 244, 249)
        val muted = Color.rgb(158, 183, 197)
        val accent = when {
            (brief.building.priceChange24h ?: 0.0) < 0.0 -> Color.rgb(255, 150, 138)
            else -> Color.rgb(99, 235, 198)
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bold = Typeface.create("sans-serif", Typeface.BOLD)
        fun text(value: String, x: Float, y: Float, size: Float, tint: Int, typeface: Typeface = Typeface.DEFAULT, maxWidth: Float = 950f) {
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = tint
            paint.textSize = size
            paint.typeface = typeface
            val count = paint.breakText(value, true, maxWidth, null)
            canvas.drawText(if (count < value.length) value.take((count - 1).coerceAtLeast(0)) + "…" else value, x, y, paint)
        }
        paint.shader = LinearGradient(0f, 0f, 1080f, 960f, intArrayOf(0xff0a1828.toInt(), 0xff0c1525.toInt(), 0xff202c47.toInt()), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.color = 0xff2a4054.toInt()
        paint.strokeWidth = 1.8f
        for (i in 0..20) {
            val x = 520f + i * 28
            canvas.drawLine(x, 0f, x - 100f, 210f, paint)
        }
        text("PULSE CITY", 64f, 94f, 32f, accent, bold)
        text("SOLANA POOL  /  MARKET BRIEF", 64f, 151f, 24f, muted, Typeface.MONOSPACE)
        val token = brief.building
        val market = brief.marketSource
        text(token.symbol, 59f, 253f, 91f, color, bold)
        text(token.name, 64f, 307f, 34f, muted)
        text(dollars(token.priceUsd), 61f, 415f, 62f, color, bold, 650f)
        text("${change(token.priceChange24h)}  ·  24H", 730f, 405f, 30f, accent, Typeface.MONOSPACE, 285f)

        paint.color = 0xff14243a.toInt()
        canvas.drawRoundRect(RectF(64f, 460f, 1016f, 695f), 27f, 27f, paint)
        val chartProvider = brief.displayedChartProvider
        if (chartProvider != null) {
            val chart = brief.candles.takeLast(24).map(Candle::close)
            val low = chart.min()
            val range = max(chart.max() - low, max(chart.max(), .000000001) * .001)
            val path = Path()
            chart.forEachIndexed { index, value ->
                val x = 91f + 898f * index / chart.lastIndex
                val y = 624f - ((value - low) / range).toFloat() * 122f
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val area = Path(path).apply { lineTo(989f, 629f); lineTo(91f, 629f); close() }
            paint.shader = LinearGradient(0f, 495f, 0f, 635f, (accent and 0x00ffffff) or 0x66000000, accent and 0x00ffffff, Shader.TileMode.CLAMP)
            canvas.drawPath(area, paint)
            paint.shader = null
            paint.color = accent
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5f
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(path, paint)
            text(if (brief.chartSource == "coin") "COIN PRICE HISTORY · USD" else "POOL HOURLY CLOSES · USD", 91f, 671f, 23f, muted, Typeface.MONOSPACE)
            if (chartProvider != market) {
                text(chartProvider.credit, 637f, 671f, 23f, muted, maxWidth = 354f)
            }
        } else {
            text("Price history unavailable", 91f, 592f, 29f, muted)
        }

        val scoreProvider = brief.displayedScoreProvider
        val score = token.gtScore?.takeIf { scoreProvider != null }
        listOf("24H VOLUME" to dollars(token.volume24h, true), "LIQUIDITY" to dollars(token.liquidityUsd, true),
            "GT SCORE" to (score?.let { "${it.toInt()} / 100" } ?: "—")).forEachIndexed { index, item ->
            val x = 64f + index * 322f
            text(item.first, x, 763f, 23f, muted, Typeface.MONOSPACE)
            text(item.second, x, 820f, 43f, color, bold, 293f)
        }
        if (scoreProvider != null && scoreProvider != market) {
            text(scoreProvider.credit, 708f, 856f, 21f, muted, maxWidth = 308f)
        }
        val time = brief.observedAt?.let { runCatching { utc.format(Instant.parse(it)) }.getOrNull() }
        time?.let { text("Snapshot $it", 64f, 902f, 25f, muted) }
        market?.let { text(it.credit, 64f, 960f, 29f, accent, bold) }
        return bitmap
    }

    private val utc = DateTimeFormatter.ofPattern("MMM d, HH:mm 'UTC'", Locale.US).withZone(ZoneOffset.UTC)
}
