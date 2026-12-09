package com.pulsecity.app.city

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.Matrix
import com.pulsecity.app.data.CitySnapshot
import kotlin.math.roundToInt

internal fun BuildingSignalKind.accent(): Int = when (this) {
    BuildingSignalKind.LargeBuy, BuildingSignalKind.Gain -> 0x8ae9ba
    BuildingSignalKind.Active -> 0x9cc8ff
    BuildingSignalKind.NewPool -> 0xffd28c
    BuildingSignalKind.Loss -> 0xffa59a
}

internal class CityActivityOverlay(private val density: Float, private val wallpaper: Boolean) {
    private val program = CityRenderer.Program(CityShaders.overlayVertex, CityShaders.overlayFragment)
    private val projected = FloatArray(4)
    private val world = FloatArray(4).apply { this[3] = 1f }
    private val textures = mutableMapOf<BuildingSignal, Texture>()
    private var observedAt: String? = null
    private var playbackStart = 0f
    private var positions = emptyList<LocatedSignal>()
    @Volatile private var currentHit: Hit? = null
    @Volatile private var roofHit: Hit? = null
    private val roofHalo by lazy(LazyThreadSafetyMode.NONE, ::createRoofHalo)

    private data class LocatedSignal(val signal: BuildingSignal, val target: PickTarget, val expiresAt: Long)
    private data class Texture(val id: Int, val width: Int, val height: Int)
    private data class Hit(val target: PickTarget, val left: Float, val top: Float, val right: Float, val bottom: Float)

    data class Cue(
        val signal: BuildingSignal, val target: PickTarget, val phase: Float, val x: Float, val y: Float,
    ) {
        val paneGlow: Float get() = (ease(.12f, .95f, phase) - ease(2.4f, 4.0f, phase)) * (.67f + .33f * signal.strength)
        val roofGlow: Float get() = if (target.roofLightY == null) 0f else ease(.05f, .80f, phase) - ease(1.9f, 3.2f, phase)
    }

    fun update(snapshot: CitySnapshot?, picks: List<PickTarget>, reduced: Boolean, elapsed: Float) {
        val eligible = if (reduced) null else snapshot
        val targets = picks.associateBy(PickTarget::pool)
        val watchedPools = picks.filter { it.roofLightY != null }.mapTo(HashSet(), PickTarget::pool)
        val signals = eligible?.let { source ->
            val watchedSnapshot = source.copy(buildings = source.buildings.filter { it.pool in watchedPools })
            val district = BuildingActivity.select(watchedSnapshot, limit = watchedPools.size)
            val districtPools = district.mapTo(HashSet(), BuildingSignal::pool)
            val market = BuildingActivity.select(source).filterNot { it.pool in districtPools }
            val ordered = buildList {
                for (index in 0 until maxOf(district.size, market.size)) {
                    district.getOrNull(index)?.let(::add)
                    market.getOrNull(index)?.let(::add)
                }
            }
            ordered.mapNotNull { signal ->
                targets[signal.pool]?.let { LocatedSignal(signal, it, BuildingActivity.expiresAt(source, signal)) }
            }
        }.orEmpty()
        if (eligible?.updatedAt != observedAt || signals.map { it.signal } != positions.map { it.signal }) {
            observedAt = eligible?.updatedAt
            playbackStart = elapsed
            val active = signals.mapTo(HashSet()) { it.signal }
            textures.keys.filterNot(active::contains).forEach { signal ->
                textures.remove(signal)?.let { glDeleteTextures(1, intArrayOf(it.id), 0) }
            }
        }
        positions = signals
        currentHit = null
        roofHit = null
    }

    fun cue(elapsed: Float, matrix: FloatArray, width: Int, height: Int): Cue? {
        if (positions.isEmpty()) return null
        val now = System.currentTimeMillis()
        val time = (elapsed - playbackStart).coerceAtLeast(0f)
        val phase = time % CUE_SPACING
        if (phase >= VISIBLE_UNTIL) return null
        val start = (time / CUE_SPACING).toInt() % positions.size
        for (index in positions.indices) {
            val event = positions[(start + index) % positions.size]
            if (now >= event.expiresAt) continue
            val target = event.target
            world[0] = target.x
            world[1] = target.roofLightY ?: (target.height + .18f)
            world[2] = target.z
            Matrix.multiplyMV(projected, 0, matrix, 0, world, 0)
            val w = projected[3]
            if (w <= 0f) continue
            val x = (projected[0] / w + 1f) * width / 2f
            val y = (1f - projected[1] / w) * height / 2f
            // District towers can reach the edge on tall launchers. The bubble itself clamps to the viewport.
            if (x in width * .035f..width * .965f && y in height * .20f..height * .80f) {
                return Cue(event.signal, target, phase, x, y)
            }
        }
        return null
    }

    fun draw(cue: Cue?, width: Int, height: Int) {
        currentHit = null
        roofHit = null
        if (cue == null) return
        val roofGlow = cue.roofGlow
        if (roofGlow > .01f) {
            val size = (26f + 11f * ease(.1f, 1.8f, cue.phase)) * density
            val left = cue.x - size / 2f
            val top = cue.y - size / 2f
            paintTexture(roofHalo, left, top, size, size, width, height, roofGlow)
            if (roofGlow >= .45f) roofHit = Hit(cue.target, left, top, left + size, top + size)
        }
        val opacity = ease(.86f, 1.42f, cue.phase) - ease(4.15f, VISIBLE_UNTIL, cue.phase)
        if (opacity < .01f) return
        val texture = textures.getOrPut(cue.signal) { texture(cue.signal) }
        val inset = 12f * density
        val topBoundary = if (wallpaper) height * .22f else 49f * density
        val bubbleWidth = texture.width.toFloat().coerceAtMost((width - 2f * inset).coerceAtLeast(1f))
        val left = (cue.x - bubbleWidth / 2f).coerceIn(inset, (width - bubbleWidth - inset).coerceAtLeast(inset))
        val rise = (5f + 13f * ease(.85f, 3.95f, cue.phase)) * density
        val top = (cue.y - texture.height - rise).coerceAtLeast(topBoundary)
        if (top > cue.y - 10f * density) return

        paintTexture(texture, left, top, bubbleWidth, texture.height.toFloat(), width, height, opacity)
        if (opacity >= .50f) currentHit = Hit(cue.target, left, top, left + bubbleWidth, top + texture.height)
    }

    fun targetAt(x: Float, y: Float): PickTarget? = currentHit?.at(x, y) ?: roofHit?.at(x, y)

    private fun Hit.at(x: Float, y: Float): PickTarget? = target.takeIf { x in left..right && y in top..bottom }

    private fun paintTexture(
        texture: Texture, left: Float, top: Float, drawnWidth: Float, drawnHeight: Float,
        width: Int, height: Int, opacity: Float,
    ) {
        program.use()
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, texture.id)
        program.value("uOpacity", opacity)
        program.vector("uRect", 2f * left / width - 1f, 1f - 2f * (top + drawnHeight) / height,
            2f * drawnWidth / width, 2f * drawnHeight / height)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun createRoofHalo(): Texture {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val center = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(center, center, center, intArrayOf(0xead8cbff.toInt(), 0x558b69ff, 0x008b69ff),
            floatArrayOf(0f, .31f, 1f), Shader.TileMode.CLAMP)
        val canvas = Canvas(bitmap)
        canvas.drawCircle(center, center, center, paint)
        paint.shader = null
        paint.color = 0xb0d9ccff.toInt()
        paint.strokeWidth = 2.3f
        paint.style = Paint.Style.STROKE
        canvas.drawCircle(center, center, 24f, paint)
        paint.color = 0x52cbb3ff
        paint.strokeWidth = 1.4f
        canvas.drawCircle(center, center, 37f, paint)
        return upload(bitmap)
    }

    private fun texture(signal: BuildingSignal): Texture {
        val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = 13f * density
            color = 0xfff5f5ee.toInt()
        }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = 11f * density
            color = Color.BLACK or signal.kind.accent()
        }
        val symbol = signal.symbol.take(15)
        val padding = 14f * density
        val textLeft = padding + 7f * density
        val labelWidth = if (wallpaper) 0f else maxOf(label.measureText(signal.label), 58f * density)
        val width = (maxOf(heading.measureText(symbol), labelWidth) + textLeft + padding).roundToInt()
        val bodyBottom = (if (wallpaper) 32f else 47f) * density
        val height = (bodyBottom + 9f * density).roundToInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xf2202828.toInt() }
        val radius = 13f * density
        canvas.drawRoundRect(density, density, width - density, bodyBottom, radius, radius, paint)
        val center = width / 2f
        canvas.drawPath(Path().apply {
            moveTo(center - 5f * density, bodyBottom - density)
            lineTo(center, height - 2f * density)
            lineTo(center + 5f * density, bodyBottom - density)
            close()
        }, paint)
        paint.color = Color.BLACK or signal.kind.accent()
        canvas.drawCircle(padding - 1f * density, 17f * density, 2.7f * density, paint)
        canvas.drawText(symbol, textLeft, 21f * density, heading)
        if (!wallpaper) canvas.drawText(signal.label, textLeft, 36f * density, label)

        return upload(bitmap)
    }

    private fun upload(bitmap: Bitmap): Texture {
        val width = bitmap.width
        val height = bitmap.height
        val id = IntArray(1)
        glGenTextures(1, id, 0)
        glBindTexture(GL_TEXTURE_2D, id[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        return Texture(id[0], width, height)
    }

    private companion object {
        const val CUE_SPACING = 9f
        const val VISIBLE_UNTIL = 5.2f

        fun ease(start: Float, end: Float, time: Float): Float {
            val phase = ((time - start) / (end - start)).coerceIn(0f, 1f)
            return phase * phase * (3f - 2f * phase)
        }
    }
}
