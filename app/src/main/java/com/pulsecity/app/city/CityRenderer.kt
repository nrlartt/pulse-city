package com.pulsecity.app.city

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.LocalWeather
import com.pulsecity.app.data.WEATHER_SOURCE_URL
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.roundToInt

internal const val FRAME_INTERVAL_MS = 34L

internal class CityRenderer(context: Context, private val wallpaper: Boolean) {
    private val assets = context.applicationContext.assets
    private val density = context.resources.displayMetrics.density
    private val matrices = SceneMatrices()
    private var width = 1
    private var height = 1
    private var elapsed = 0f
    private var previousFrame = 0L
    private var orbitShift = 0f
    private var geometry: CityGeometry? = null
    private var preparedFor: SceneInput? = null
    private var calendar: SceneCalendar? = null
    private var calendarWeather: LocalWeather? = null
    private var calendarMinute = Long.MIN_VALUE
    private var calendarZone: ZoneId? = null
    private lateinit var city: Program
    private lateinit var sky: Program
    private lateinit var backdrop: BackdropTexture
    private lateinit var sparks: Program
    private lateinit var precipitation: Program
    @Volatile private var credit: Credit? = null
    @Volatile private var activity: CityActivityOverlay? = null
    private lateinit var blocks: MeshBatch
    private lateinit var buildings: MeshBatch
    private lateinit var beacons: MeshBatch
    private lateinit var particles: ParticleBatch
    private var screenVao = 0

    @Volatile var source = SceneInput()
    @Volatile var parallax = 0f
    @Volatile private var picking: PickingFrame? = null

    fun create() {
        glClearColor(.045f, .069f, .125f, 1f)
        glEnable(GL_CULL_FACE)
        glCullFace(GL_BACK)
        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_LEQUAL)
        val names = IntArray(1)
        glGenVertexArrays(1, names, 0)
        screenVao = names[0]
        city = Program(CityShaders.cityVertex, CityShaders.cityFragment)
        sky = Program(CityShaders.screenVertex, CityShaders.skyFragment)
        backdrop = BackdropTexture(assets)
        sparks = Program(CityShaders.sparksVertex, CityShaders.sparksFragment)
        precipitation = Program(CityShaders.screenVertex, CityShaders.precipitationFragment)
        if (wallpaper) credit = Credit(density)
        activity = CityActivityOverlay(density)
        blocks = MeshBatch(GltfMesh.cube())
        buildings = MeshBatch(GltfMesh.load(assets, "tower"))
        beacons = MeshBatch(GltfMesh.load(assets, "beacon"))
        particles = ParticleBatch()
        preparedFor = null
        geometry = null
        picking = null
    }

    fun resize(width: Int, height: Int) {
        this.width = width.coerceAtLeast(1)
        this.height = height.coerceAtLeast(1)
        glViewport(0, 0, this.width, this.height)
    }

    fun draw() {
        val input = source
        if (input !== preparedFor) {
            val newGeometry = CityScene.build(input)
            blocks.update(newGeometry.blocks)
            buildings.update(newGeometry.buildings)
            beacons.update(newGeometry.beacons)
            particles.update(newGeometry.sparks)
            activity?.update(input.snapshot, newGeometry.picks, input.reduceMotion, elapsed)
            preparedFor = input
            geometry = newGeometry
        }
        val frame = requireNotNull(geometry)
        val now = SystemClock.uptimeMillis()
        val dt = (now - previousFrame).coerceIn(0, FRAME_INTERVAL_MS * 2) / 1000f
        previousFrame = now
        if (!input.reduceMotion) elapsed += dt
        orbitShift = if (input.reduceMotion) {
            if (wallpaper) 0f else parallax
        } else orbitShift + (parallax - orbitShift) * min(1f, dt * 5f)
        val time = if (input.reduceMotion) 0f else elapsed
        val angle = .59f + time * .011f + orbitShift * .42f
        val aspect = width.toFloat() / height
        val atmosphere = frame.atmosphere
        val clock = currentCalendar(input.weather, input.zoneId)
        matrices.update(angle, aspect, wallpaper, atmosphere.theme)
        val cue = activity?.cue(elapsed, matrices.camera, width, height)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)

        glDisable(GL_DEPTH_TEST)
        glDepthMask(false)
        sky.use()
        sky.value("uTime", time)
        sky.atmosphere(atmosphere, clock)
        sky.value("uAspect", aspect)
        backdrop.bind(atmosphere.theme, sky)
        val horizon = when (atmosphere.theme) {
            SceneTheme.Harbor -> if (wallpaper) .64f else .68f
            SceneTheme.Blueprint -> if (wallpaper) .72f else .78f
            else -> if (wallpaper) .65f else .72f
        }
        sky.value("uHorizon", horizon)
        screen()
        glDepthMask(true)
        glEnable(GL_DEPTH_TEST)

        city.use()
        city.matrix("uProjection", matrices.camera)
        city.vector("uEye", matrices.eyeX, matrices.eyeY, matrices.eyeZ)
        city.value("uTime", time)
        city.value("uRoofGlow", cue?.roofGlow ?: 0f)
        if (cue == null) city.vector("uWindowPulse", 0f, 0f, 0f, 0f) else {
            val tint = Rgb(cue.signal.kind.accent())
            city.vector("uWindowPulse", cue.target.x, cue.target.paneY, cue.target.z, cue.paneGlow)
            city.vector("uPulseTint", tint.r, tint.g, tint.b)
        }
        city.atmosphere(atmosphere, clock)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        blocks.draw()
        glDisable(GL_BLEND)
        buildings.draw()
        beacons.draw()

        glDepthMask(false)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE)
        sparks.use()
        sparks.matrix("uProjection", matrices.camera)
        sparks.value("uTime", time)
        sparks.value("uPointScale", min(width, height) / 14f)
        if (!input.reduceMotion) particles.draw()

        if (atmosphere.weather in precipitationConditions) {
            glDisable(GL_DEPTH_TEST)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            precipitation.use()
            precipitation.atmosphere(atmosphere, clock)
            precipitation.value("uTime", time)
            precipitation.value("uAspect", aspect)
            screen()
            glEnable(GL_DEPTH_TEST)
        }
        activity?.let { overlay ->
            glDisable(GL_DEPTH_TEST)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            glBindVertexArray(screenVao)
            overlay.draw(cue, width, height, wallpaper)
            glBindVertexArray(0)
            glEnable(GL_DEPTH_TEST)
        }
        credit?.let { overlay ->
            glDisable(GL_DEPTH_TEST)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            glBindVertexArray(screenVao)
            val source = input.snapshot?.let { it.marketSource ?: MarketSource.Mixed }
            val sentiment = source == MarketSource.GeckoTerminal && atmosphere.marketSource
            overlay.draw(width, height, source, atmosphere.liveWeather, sentiment)
            glBindVertexArray(0)
            glEnable(GL_DEPTH_TEST)
        }
        glDisable(GL_BLEND)
        glDepthMask(true)
        picking = PickingFrame(matrices.camera.copyOf(), width, height, frame.picks)
    }

    private fun currentCalendar(weather: LocalWeather?, selectedZone: ZoneId?): SceneCalendar {
        val now = Instant.now()
        val minute = Math.floorDiv(now.epochSecond, 60L)
        val zone = weather?.zoneId ?: selectedZone ?: ZoneId.systemDefault()
        val previous = calendar
        if (previous != null && minute == calendarMinute && weather === calendarWeather && zone == calendarZone) return previous
        calendarMinute = minute
        calendarWeather = weather
        calendarZone = zone
        return SceneCalendar.at(now, weather, zone).also { calendar = it }
    }

    fun sourceLinkAt(x: Float, y: Float): String? = credit?.linkAt(x, y)

    fun pick(x: Float, y: Float): PickTarget? {
        activity?.targetAt(x, y)?.let { return it }
        val frame = picking ?: return null
        if (frame.targets.isEmpty()) return null
        val inverse = FloatArray(16)
        if (!Matrix.invertM(inverse, 0, frame.viewProjection, 0)) return null
        val screenX = 2f * x / frame.width - 1f
        val screenY = 1f - 2f * y / frame.height
        fun project(z: Float): FloatArray {
            val vector = FloatArray(4)
            Matrix.multiplyMV(vector, 0, inverse, 0, floatArrayOf(screenX, screenY, z, 1f), 0)
            return FloatArray(3) { vector[it] / vector[3] }
        }
        val origin = project(-1f)
        val end = project(1f)
        val direction = FloatArray(3) { end[it] - origin[it] }
        var best: PickTarget? = null
        var bestDistance = Float.POSITIVE_INFINITY
        for (target in frame.targets) {
            val low = floatArrayOf(target.x - target.halfWidth, .10f, target.z - target.halfDepth)
            val high = floatArrayOf(target.x + target.halfWidth, target.height, target.z + target.halfDepth)
            var enter = 0f
            var exit = 1f
            for (axis in 0..2) {
                val d = direction[axis]
                if (abs(d) < .00001f) {
                    if (origin[axis] < low[axis] || origin[axis] > high[axis]) exit = -1f
                } else {
                    val a = (low[axis] - origin[axis]) / d
                    val b = (high[axis] - origin[axis]) / d
                    enter = max(enter, min(a, b))
                    exit = min(exit, max(a, b))
                }
            }
            if (enter <= exit && enter < bestDistance) {
                bestDistance = enter
                best = target
            }
        }
        return best
    }

    private fun screen() {
        glBindVertexArray(screenVao)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        glBindVertexArray(0)
    }

    private data class PickingFrame(val viewProjection: FloatArray, val width: Int, val height: Int, val targets: List<PickTarget>)

    private class SceneMatrices {
        val camera = FloatArray(16)
        private val projection = FloatArray(16)
        private val view = FloatArray(16)
        var eyeX = 0f
            private set
        var eyeY = 0f
            private set
        var eyeZ = 0f
            private set

        fun update(angle: Float, aspect: Float, wallpaper: Boolean, theme: SceneTheme) {
            val focusX = if (theme.artwork == null) 2.1f else 3.3f
            val focusZ = if (theme.artwork == null) -2.6f else -1.9f
            val distance = when (theme) {
                SceneTheme.Porcelain -> if (wallpaper) 43f else 38f
                SceneTheme.Aurora, SceneTheme.Eclipse, SceneTheme.Coast, SceneTheme.Alpine -> if (wallpaper) 45f else 39f
                else -> if (wallpaper) 42f else 36.5f
            }
            eyeX = focusX + sin(angle) * distance
            eyeZ = focusZ + cos(angle) * distance
            eyeY = when (theme) {
                SceneTheme.Harbor -> if (wallpaper) 19.4f else 17.8f
                SceneTheme.Blueprint -> if (wallpaper) 28.6f else 30.9f
                SceneTheme.Aurora -> if (wallpaper) 20.0f else 22f
                SceneTheme.Porcelain -> if (wallpaper) 26f else 28f
                SceneTheme.Eclipse -> if (wallpaper) 18f else 20f
                SceneTheme.Coast -> if (wallpaper) 19f else 21f
                SceneTheme.Alpine -> if (wallpaper) 24f else 26f
                else -> if (wallpaper) 23f else 22f
            }
            val horizontalHalfFov = tan(Math.toRadians(24.0))
            val fov = Math.toDegrees(2.0 * atan(horizontalHalfFov / aspect)).toFloat().coerceIn(41f, 77f)
            Matrix.perspectiveM(projection, 0, fov, aspect, .7f, 153f)
            projection[9] = when {
                wallpaper && theme.artwork != null -> .24f
                wallpaper -> .19f
                else -> .07f
            }
            Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, focusX, 1.1f, focusZ, 0f, 1f, 0f)
            Matrix.multiplyMM(camera, 0, projection, 0, view, 0)
        }
    }

    internal class Program(vertex: String, fragment: String) {
        private val handle: Int
        private val uniforms = HashMap<String, Int>()

        init {
            val vertexHandle = compile(GL_VERTEX_SHADER, vertex)
            val fragmentHandle = compile(GL_FRAGMENT_SHADER, fragment)
            handle = glCreateProgram()
            glAttachShader(handle, vertexHandle)
            glAttachShader(handle, fragmentHandle)
            glLinkProgram(handle)
            val status = IntArray(1)
            glGetProgramiv(handle, GL_LINK_STATUS, status, 0)
            glDeleteShader(vertexHandle)
            glDeleteShader(fragmentHandle)
            check(status[0] == GL_TRUE) { glGetProgramInfoLog(handle) }
        }

        private fun compile(type: Int, source: String): Int {
            val handle = glCreateShader(type)
            glShaderSource(handle, source)
            glCompileShader(handle)
            val status = IntArray(1)
            glGetShaderiv(handle, GL_COMPILE_STATUS, status, 0)
            check(status[0] == GL_TRUE) { glGetShaderInfoLog(handle) }
            return handle
        }

        private fun uniform(name: String) = uniforms.getOrPut(name) { glGetUniformLocation(handle, name) }
        fun use() = glUseProgram(handle)
        fun value(name: String, value: Float) = glUniform1f(uniform(name), value)
        fun sampler(name: String, textureUnit: Int) = glUniform1i(uniform(name), textureUnit)
        fun matrix(name: String, value: FloatArray) = glUniformMatrix4fv(uniform(name), 1, false, value, 0)
        fun vector(name: String, x: Float, y: Float, z: Float) = glUniform3f(uniform(name), x, y, z)
        fun vector(name: String, x: Float, y: Float, z: Float, w: Float) = glUniform4f(uniform(name), x, y, z, w)
        fun atmosphere(value: CityAtmosphere, clock: SceneCalendar) {
            vector("uAtmosphere", value.theme.shaderId, value.weather.shaderId, clock.daylight, value.marketLight)
            vector("uCalendar", clock.twilight, clock.sunProgress, clock.moonIllumination, clock.winter)
        }
    }

    private class Credit(private val density: Float) {
        private val program = Program(CityShaders.creditVertex, CityShaders.creditFragment)
        private val height = (20 * density).roundToInt()
        private val markets = MarketSource.entries.associateWith { texture(it.credit, it.url) }
        private val weather = texture("open-meteo.com", WEATHER_SOURCE_URL)
        private val sentiment = texture("CoinGecko API", MarketSource.CoinGecko.url)
        @Volatile private var row: CreditRow? = null

        private data class Texture(val id: Int, val width: Int, val url: String)
        private data class PositionedCredit(val texture: Texture, val left: Float, val width: Float)
        private data class CreditRow(
            val screenWidth: Int, val screenHeight: Int, val textures: List<Texture>,
            val top: Float, val credits: List<PositionedCredit>,
        )

        private fun texture(label: String, url: String): Texture {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 10 * density
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            val width = (paint.measureText(label) + 16 * density).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            paint.color = Color.argb(180, 11, 19, 30)
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, paint)
            paint.color = Color.argb(222, 203, 224, 234)
            canvas.drawText(label, width / 2f, (height - paint.ascent() - paint.descent()) / 2f, paint)
            val texture = IntArray(1)
            glGenTextures(1, texture, 0)
            glBindTexture(GL_TEXTURE_2D, texture[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
            bitmap.recycle()
            return Texture(texture[0], width, url)
        }

        fun draw(screenWidth: Int, screenHeight: Int, source: MarketSource?, hasWeather: Boolean, hasSentiment: Boolean) {
            val market = source?.let(markets::getValue)
            val textures = listOfNotNull(market, sentiment.takeIf { hasSentiment }, weather.takeIf { hasWeather })
            val existing = row
            val layout = if (existing != null && existing.screenWidth == screenWidth && existing.screenHeight == screenHeight &&
                existing.textures == textures
            ) existing else place(screenWidth, screenHeight, textures).also { row = it }
            program.use()
            program.value("uOpacity", 1f)
            glActiveTexture(GL_TEXTURE0)
            val bottom = 1f - 2f * (layout.top + height) / screenHeight
            for (credit in layout.credits) {
                glBindTexture(GL_TEXTURE_2D, credit.texture.id)
                program.vector("uRect", 2f * credit.left / screenWidth - 1f, bottom,
                    2f * credit.width / screenWidth, 2f * height / screenHeight)
                glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            }
        }

        fun linkAt(x: Float, y: Float): String? {
            val layout = row ?: return null
            if (y < layout.top || y > layout.top + height) return null
            return layout.credits.firstOrNull { x >= it.left && x <= it.left + it.width }?.texture?.url
        }

        private fun place(screenWidth: Int, screenHeight: Int, textures: List<Texture>): CreditRow {
            val gap = 4 * density
            val width = textures.sumOf { it.width } + gap * (textures.size - 1).coerceAtLeast(0)
            val scale = ((screenWidth - 24 * density).coerceAtLeast(1f) / width.coerceAtLeast(1f)).coerceAtMost(1f)
            var left = (screenWidth - width * scale) / 2f
            val credits = textures.map { texture ->
                val badge = PositionedCredit(texture, left, texture.width * scale)
                left += badge.width + gap * scale
                badge
            }
            // Place credits below the compact panel in the first launcher row.
            val top = if (screenWidth < screenHeight) max(104 * density, screenHeight * .14f) else screenHeight * .27f
            return CreditRow(screenWidth, screenHeight, textures, top, credits)
        }
    }

    private class MeshBatch(vertices: FloatArray) {
        private val vertexArray = IntArray(1)
        private val buffers = IntArray(2)
        private val vertexCount = vertices.size / 6
        private var instances = 0

        init {
            glGenVertexArrays(1, vertexArray, 0)
            glGenBuffers(2, buffers, 0)
            glBindVertexArray(vertexArray[0])
            glBindBuffer(GL_ARRAY_BUFFER, buffers[0])
            upload(vertices)
            attribute(0, 3, 6, 0)
            attribute(1, 3, 6, 3)
            glBindBuffer(GL_ARRAY_BUFFER, buffers[1])
            for (index in 0..2) {
                attribute(index + 2, 4, CityScene.BOX_FLOATS, index * 4)
                glVertexAttribDivisor(index + 2, 1)
            }
            glBindVertexArray(0)
        }

        fun update(data: FloatArray) {
            instances = data.size / CityScene.BOX_FLOATS
            glBindBuffer(GL_ARRAY_BUFFER, buffers[1])
            upload(data)
        }

        fun draw() {
            glBindVertexArray(vertexArray[0])
            glDrawArraysInstanced(GL_TRIANGLES, 0, vertexCount, instances)
            glBindVertexArray(0)
        }
    }

    private class ParticleBatch {
        private val vertexArray = IntArray(1)
        private val buffer = IntArray(1)
        private var count = 0

        init {
            glGenVertexArrays(1, vertexArray, 0)
            glGenBuffers(1, buffer, 0)
            glBindVertexArray(vertexArray[0])
            glBindBuffer(GL_ARRAY_BUFFER, buffer[0])
            attribute(0, 4, CityScene.SPARK_FLOATS, 0)
            attribute(1, 3, CityScene.SPARK_FLOATS, 4)
            attribute(2, 2, CityScene.SPARK_FLOATS, 7)
            glBindVertexArray(0)
        }

        fun update(data: FloatArray) {
            count = data.size / CityScene.SPARK_FLOATS
            glBindBuffer(GL_ARRAY_BUFFER, buffer[0])
            upload(data)
        }

        fun draw() {
            glBindVertexArray(vertexArray[0])
            glDrawArrays(GL_POINTS, 0, count)
            glBindVertexArray(0)
        }
    }

    companion object {
        private val precipitationConditions = setOf(SceneWeather.Rain, SceneWeather.Storm, SceneWeather.Snow)

        private fun attribute(index: Int, size: Int, stride: Int, offset: Int) {
            glEnableVertexAttribArray(index)
            glVertexAttribPointer(index, size, GL_FLOAT, false, stride * Float.SIZE_BYTES, offset * Float.SIZE_BYTES)
        }

        private fun upload(input: FloatArray) {
            val data = ByteBuffer.allocateDirect(input.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
            data.put(input).position(0)
            glBufferData(GL_ARRAY_BUFFER, input.size * Float.SIZE_BYTES, data, GL_STATIC_DRAW)
        }
    }
}
