package com.pulsecity.app.city

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.roundToInt

internal const val FRAME_INTERVAL_MS = 34L

internal class CityRenderer(context: Context, private val wallpaper: Boolean) : GLSurfaceView.Renderer {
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
    private lateinit var city: Program
    private lateinit var sky: Program
    private lateinit var sparks: Program
    private lateinit var rain: Program
    private var credit: Credit? = null
    private lateinit var blocks: MeshBatch
    private lateinit var buildings: MeshBatch
    private lateinit var beacons: MeshBatch
    private lateinit var particles: ParticleBatch
    private var screenVao = 0

    @Volatile var source = SceneInput()
    @Volatile var parallax = 0f
    @Volatile private var picking: PickingFrame? = null

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) = create()
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = resize(width, height)
    override fun onDrawFrame(gl: GL10?) = draw()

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
        sparks = Program(CityShaders.sparksVertex, CityShaders.sparksFragment)
        rain = Program(CityShaders.screenVertex, CityShaders.rainFragment)
        if (wallpaper) credit = Credit(density)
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
            preparedFor = input
            geometry = newGeometry
        }
        val frame = requireNotNull(geometry)
        val now = SystemClock.uptimeMillis()
        val dt = (now - previousFrame).coerceIn(0, FRAME_INTERVAL_MS * 2) / 1000f
        previousFrame = now
        elapsed += dt
        orbitShift += (parallax - orbitShift) * min(1f, dt * 5f)
        val angle = .59f + elapsed * .011f + orbitShift * .42f
        val aspect = width.toFloat() / height
        val mood = frame.sky
        matrices.update(angle, aspect, wallpaper)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)

        glDisable(GL_DEPTH_TEST)
        glDepthMask(false)
        sky.use()
        sky.value("uTime", elapsed)
        sky.value("uMood", mood)
        sky.value("uAspect", aspect)
        sky.value("uHorizon", if (wallpaper) .65f else .72f)
        screen()
        glDepthMask(true)
        glEnable(GL_DEPTH_TEST)

        city.use()
        city.matrix("uProjection", matrices.camera)
        city.vector("uEye", matrices.eyeX, matrices.eyeY, matrices.eyeZ)
        city.value("uTime", elapsed)
        city.value("uMood", mood)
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
        sparks.value("uTime", elapsed)
        sparks.value("uPointScale", min(width, height) / 14f)
        particles.draw()

        if (mood == 1f) {
            glDisable(GL_DEPTH_TEST)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            rain.use()
            rain.value("uTime", elapsed)
            rain.value("uAspect", aspect)
            screen()
            glEnable(GL_DEPTH_TEST)
        }
        credit?.let { overlay ->
            glDisable(GL_DEPTH_TEST)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            glBindVertexArray(screenVao)
            overlay.draw(width, height)
            glBindVertexArray(0)
            glEnable(GL_DEPTH_TEST)
        }
        glDisable(GL_BLEND)
        glDepthMask(true)
        picking = PickingFrame(matrices.camera.copyOf(), width, height, frame.picks)
    }

    fun pick(x: Float, y: Float): PickTarget? {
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

        fun update(angle: Float, aspect: Float, wallpaper: Boolean) {
            val focusX = 2.1f
            val focusZ = -2.6f
            val distance = if (wallpaper) 42f else 36.5f
            eyeX = focusX + sin(angle) * distance
            eyeZ = focusZ + cos(angle) * distance
            eyeY = if (wallpaper) 23f else 22f
            val horizontalHalfFov = tan(Math.toRadians(24.0))
            val fov = Math.toDegrees(2.0 * atan(horizontalHalfFov / aspect)).toFloat().coerceIn(41f, 77f)
            Matrix.perspectiveM(projection, 0, fov, aspect, .7f, 153f)
            projection[9] = if (wallpaper) .19f else .07f
            Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, focusX, 1.1f, focusZ, 0f, 1f, 0f)
            Matrix.multiplyMM(camera, 0, projection, 0, view, 0)
        }
    }

    private class Program(vertex: String, fragment: String) {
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
        fun matrix(name: String, value: FloatArray) = glUniformMatrix4fv(uniform(name), 1, false, value, 0)
        fun vector(name: String, x: Float, y: Float, z: Float) = glUniform3f(uniform(name), x, y, z)
        fun vector(name: String, x: Float, y: Float, z: Float, w: Float) = glUniform4f(uniform(name), x, y, z, w)
    }

    private class Credit(density: Float) {
        private val program = Program(CityShaders.creditVertex, CityShaders.creditFragment)
        private val texture = IntArray(1)
        private val width = (108 * density).roundToInt()
        private val height = (22 * density).roundToInt()
        private val inset = 14 * density

        init {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = Color.argb(180, 11, 19, 30)
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, paint)
            paint.color = Color.argb(222, 203, 224, 234)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 10 * density
            paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            canvas.drawText("Data by CoinGecko", width / 2f, (height - paint.ascent() - paint.descent()) / 2f, paint)
            glGenTextures(1, texture, 0)
            glBindTexture(GL_TEXTURE_2D, texture[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
            bitmap.recycle()
        }

        fun draw(screenWidth: Int, screenHeight: Int) {
            program.use()
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D, texture[0])
            program.vector("uRect", 1f - 2f * (width + inset) / screenWidth, .60f,
                2f * width / screenWidth, 2f * height / screenHeight)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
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
