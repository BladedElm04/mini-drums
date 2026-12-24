package br.com.minidrums

import android.app.Activity
import android.content.res.AssetFileDescriptor
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.media.AudioAttributes
import android.media.SoundPool
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class MainActivity : Activity() {
    private lateinit var soundPool: SoundPool
    private val sounds = mutableMapOf<String, Int>()
    private val pending = mutableMapOf<String, Int>()
    private lateinit var drumView: Drum3DView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            )
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        soundPool = SoundPool.Builder().setMaxStreams(16).setAudioAttributes(attrs).build()
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                val key = pending.entries.firstOrNull { it.value == sampleId }?.key
                if (key != null) sounds[key] = sampleId
            }
        }
        listOf("kick", "snare", "tom_high", "tom_mid", "tom_floor", "hat_closed",
            "hat_open", "crash", "ride", "side_stick").forEach { key ->
            try {
                val afd: AssetFileDescriptor = assets.openFd("drums/$key.wav")
                val id = soundPool.load(afd, 1)
                pending[key] = id
                afd.close()
            } catch (_: Exception) { }
        }

        drumView = Drum3DView(this) { key ->
            sounds[key]?.let { soundPool.play(it, 1f, 1f, 1, 0, 1f) }
        }
        setContentView(drumView)
    }

    override fun onPause() {
        super.onPause()
        if (::drumView.isInitialized) drumView.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::drumView.isInitialized) drumView.onResume()
    }

    override fun onDestroy() {
        if (::soundPool.isInitialized) soundPool.release()
        super.onDestroy()
    }
}

private class Drum3DView(
    activity: Activity,
    private val onHit: (String) -> Unit
) : GLSurfaceView(activity) {
    private val renderer3d = Drum3DRenderer()

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer3d)
        renderMode = RENDERMODE_CONTINUOUSLY
        preserveEGLContextOnPause = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN ||
            event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            val key = renderer3d.hitTest(
                event.getX(event.actionIndex),
                event.getY(event.actionIndex),
                width.coerceAtLeast(1),
                height.coerceAtLeast(1)
            )
            if (key != null) {
                queueEvent { renderer3d.strike(key) }
                onHit(key)
            }
        }
        return true
    }
}

private class Drum3DRenderer : GLSurfaceView.Renderer {
    private var program = 0
    private var positionHandle = 0
    private var mvpHandle = 0
    private var colorHandle = 0
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    private val animation = mutableMapOf<String, Float>()
    private var lastFrame = System.nanoTime()

    // Hit targets use the exact same 3D centers and radii as the rendered instruments.
    // This keeps touch input attached to the visible drum/cymbal, regardless of perspective.
    private data class TouchTarget(val key: String, val x: Float, val y: Float, val z: Float, val radius: Float)
    private val touchTargets = listOf(
        TouchTarget("crash", -3.0f, 1.42f, .95f, .92f),
        TouchTarget("ride", 3.0f, 1.42f, .95f, .92f),
        TouchTarget("hat_open", -3.75f, -.25f, .60f, .58f),
        TouchTarget("hat_closed", -1.95f, -.68f, .60f, .58f),
        TouchTarget("side_stick", 1.15f, -1.12f, .35f, .34f),
        TouchTarget("tom_high", -1.0f, .055f, .35f, .82f),
        TouchTarget("tom_mid", .85f, .055f, .35f, .82f),
        TouchTarget("tom_floor", 2.95f, .045f, -1.05f, 1.05f),
        TouchTarget("snare", -1.95f, .045f, -1.35f, .95f),
        TouchTarget("kick", 0f, .025f, -1.75f, 1.12f)
    )

    @Synchronized
    fun hitTest(touchX: Float, touchY: Float, viewWidth: Int, viewHeight: Int): String? {
        var bestKey: String? = null
        var bestScore = Float.MAX_VALUE
        for (target in touchTargets) {
            val center = projectPoint(target.x, target.y, target.z, viewWidth, viewHeight) ?: continue
            val edgeX = projectPoint(target.x + target.radius, target.y, target.z, viewWidth, viewHeight) ?: continue
            val edgeZ = projectPoint(target.x, target.y, target.z + target.radius, viewWidth, viewHeight) ?: continue
            val radiusX = kotlin.math.abs(edgeX.first - center.first).coerceAtLeast(22f) * 1.35f
            val radiusY = kotlin.math.abs(edgeZ.second - center.second).coerceAtLeast(22f) * 1.35f
            val dx = (touchX - center.first) / radiusX
            val dy = (touchY - center.second) / radiusY
            val score = dx * dx + dy * dy
            if (score <= 1f && score < bestScore) {
                bestScore = score
                bestKey = target.key
            }
        }
        return bestKey
    }

    private fun projectPoint(x: Float, y: Float, z: Float, w: Int, h: Int): Pair<Float, Float>? {
        val point = floatArrayOf(x, y, z, 1f)
        val clip = FloatArray(4)
        Matrix.multiplyMV(clip, 0, vp, 0, point, 0)
        if (clip[3] <= 0f) return null
        val ndcX = clip[0] / clip[3]
        val ndcY = clip[1] / clip[3]
        return Pair((ndcX + 1f) * .5f * w, (1f - ndcY) * .5f * h)
    }

    private val vertexShader = """
        uniform mat4 uMVP;
        attribute vec4 aPosition;
        void main() { gl_Position = uMVP * aPosition; }
    """.trimIndent()
    private val fragmentShader = """
        precision mediump float;
        uniform vec4 uColor;
        void main() { gl_FragColor = uColor; }
    """.trimIndent()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.035f, 0.045f, 0.065f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        program = GLES20.glCreateProgram().also {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexShader)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShader)
            GLES20.glAttachShader(it, vs)
            GLES20.glAttachShader(it, fs)
            GLES20.glLinkProgram(it)
        }
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP")
        colorHandle = GLES20.glGetUniformLocation(program, "uColor")
        animation.clear()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1)
        val halfH = 3.25f
        Matrix.orthoM(projection, 0, -halfH * aspect, halfH * aspect, -halfH, halfH, 1f, 30f)
        Matrix.setLookAtM(view, 0, 0f, 7.5f, 12f, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
    }

    fun strike(key: String) {
        animation[key] = 1f
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrame) / 1_000_000_000f).coerceIn(0f, .05f)
        lastFrame = now
        animation.keys.toList().forEach { key ->
            animation[key] = (animation[key] ?: 0f) * (1f - dt * 2.8f)
            if ((animation[key] ?: 0f) < .015f) animation.remove(key)
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        // Stage floor and soft-colored back wall.
        drawBox(0f, -2.55f, -1.1f, 10f, .12f, 3f, floatArrayOf(.075f, .09f, .12f, 1f))
        drawBox(0f, 0f, -2.8f, 20f, 12f, .12f, floatArrayOf(.045f, .06f, .085f, 1f))

        // Chrome stands behind the drums.
        stand(-3.0f, -1.45f, .2f)
        stand(-1.9f, -1.55f, .3f)
        stand(2.95f, -1.5f, .25f)
        stand(1.9f, -1.6f, .3f)
        stand(-.1f, -1.65f, .5f)

        // Cymbals: each plate is a shallow 3D disc on a tilting pivot.
        cymbal("crash", -3.0f, 1.42f, .95f, .92f)
        cymbal("ride", 3.0f, 1.42f, .95f, .92f)
        cymbal("hat_open", -3.75f, -.25f, .58f, .60f)
        cymbal("hat_closed", -1.95f, -.68f, .58f, .60f)
        cymbal("side_stick", 1.15f, -1.12f, .34f, .35f)

        // Rack toms and floor toms, with animated drumheads.
        drum("tom_high", -1.0f, .35f, .72f, .62f, .82f, .055f)
        drum("tom_mid", .85f, .35f, .72f, .62f, .82f, .055f)
        drum("tom_floor", 2.95f, -1.05f, .90f, .78f, 1.05f, .045f)
        drum("snare", -1.95f, -1.35f, .88f, .76f, .95f, .045f)
        drum("kick", .0f, -1.75f, 1.15f, .88f, 1.12f, .025f)
    }

    private fun cymbal(key: String, x: Float, z: Float, radius: Float, height: Float) {
        val power = animation[key] ?: 0f
        val wobble = sin((1f - power) * 25f) * power * 13f
        val y = height
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.rotateM(model, 0, wobble, 1f, 0f, 0f)
        Matrix.rotateM(model, 0, wobble * .55f, 0f, 0f, 1f)
        Matrix.scaleM(model, 0, radius, .055f, radius)
        drawDisc(model, floatArrayOf(.78f, .53f, .20f, 1f), .0f)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y + .07f, z)
        Matrix.scaleM(model, 0, .12f, .11f, .12f)
        drawSphere(model, floatArrayOf(.92f, .72f, .35f, 1f))
    }

    private fun drum(key: String, x: Float, z: Float, radius: Float, depth: Float,
                     headRadius: Float, topY: Float) {
        val pulse = animation[key] ?: 0f
        val baseY = topY
        // Shell with dark lacquer, metallic hoops and a light-catching side gradient.
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, baseY - depth * .5f, z)
        Matrix.scaleM(model, 0, radius, depth, radius)
        drawCylinder(model, floatArrayOf(.035f, .13f, .22f, 1f))
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, baseY, z)
        Matrix.scaleM(model, 0, radius * .98f, .035f, radius * .98f)
        drawDisc(model, floatArrayOf(.72f, .76f, .78f, 1f), 0f)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, baseY + .025f, z)
        Matrix.scaleM(model, 0, headRadius, .018f, headRadius)
        drawHead(model, pulse)
        // Chrome tuning lugs around the shell.
        for (i in 0 until 8) {
            val a = i * (PI.toFloat() / 4f)
            val lx = x + cos(a) * radius * 1.01f
            val lz = z + sin(a) * radius * 1.01f
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, lx, baseY - depth * .45f, lz)
            Matrix.scaleM(model, 0, .045f, depth * .48f, .045f)
            drawBoxModel(model, floatArrayOf(.68f, .72f, .76f, 1f))
        }
    }

    private fun stand(x: Float, z: Float, top: Float) {
        drawRod(x, -2.42f, z, x, top, z, .035f, floatArrayOf(.55f, .60f, .66f, 1f))
        drawRod(x, -2.40f, z, x - .48f, -2.48f, z + .10f, .025f, floatArrayOf(.40f, .45f, .50f, 1f))
        drawRod(x, -2.40f, z, x + .48f, -2.48f, z + .10f, .025f, floatArrayOf(.40f, .45f, .50f, 1f))
    }

    private fun drawRod(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float,
                        width: Float, color: FloatArray) {
        val verts = floatArrayOf(x1, y1, z1, x2, y2, z2)
        val buffer = floatBuffer(verts)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 0, buffer)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, vp, 0)
        GLES20.glUniform4fv(colorHandle, 1, color, 0)
        GLES20.glLineWidth(width * 35f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
    }

    private fun drawBox(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: FloatArray) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.scaleM(model, 0, sx, sy, sz)
        drawBoxModel(model, color)
    }

    private fun drawBoxModel(transform: FloatArray, color: FloatArray) {
        val v = floatArrayOf(
            -.5f,-.5f,-.5f, .5f,-.5f,-.5f, .5f,.5f,-.5f, -.5f,.5f,-.5f,
            -.5f,-.5f,.5f, .5f,-.5f,.5f, .5f,.5f,.5f, -.5f,.5f,.5f
        )
        val indices = intArrayOf(0,1,2,0,2,3, 4,6,5,4,7,6, 0,4,5,0,5,1,
            3,2,6,3,6,7, 1,5,6,1,6,2, 0,3,7,0,7,4)
        drawIndexed(v, indices, transform, color)
    }

    private fun drawCylinder(transform: FloatArray, color: FloatArray) {
        val vertices = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val segments = 36
        for (i in 0..segments) {
            val a = i * 2f * PI.toFloat() / segments
            val x = cos(a) * .5f
            val z = sin(a) * .5f
            vertices.addAll(listOf(x, -.5f, z, x, .5f, z))
        }
        for (i in 0 until segments) {
            val n = i * 2
            indices.addAll(listOf(n, n + 1, n + 3, n, n + 3, n + 2))
        }
        drawIndexed(vertices.toFloatArray(), indices.toIntArray(), transform, color)
    }

    private fun drawDisc(transform: FloatArray, color: FloatArray, unused: Float) {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val segments = 48
        verts.addAll(listOf(0f, 0f, 0f))
        for (i in 0..segments) {
            val a = i * 2f * PI.toFloat() / segments
            verts.addAll(listOf(cos(a) * .5f, 0f, sin(a) * .5f))
        }
        for (i in 1..segments) indices.addAll(listOf(0, i, i + 1))
        drawIndexed(verts.toFloatArray(), indices.toIntArray(), transform, color)
    }

    private fun drawHead(transform: FloatArray, pulse: Float) {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val segments = 48
        verts.addAll(listOf(0f, .10f * pulse, 0f))
        for (i in 0..segments) {
            val a = i * 2f * PI.toFloat() / segments
            val r = .5f
            val ripple = sin(a * 5f) * pulse * .018f
            verts.addAll(listOf(cos(a) * r, ripple, sin(a) * r))
        }
        for (i in 1..segments) indices.addAll(listOf(0, i, i + 1))
        drawIndexed(verts.toFloatArray(), indices.toIntArray(), transform,
            floatArrayOf(.82f, .84f, .83f, 1f))
    }

    private fun drawSphere(transform: FloatArray, color: FloatArray) {
        val verts = floatArrayOf(
            0f,.5f,0f, .5f,0f,0f, 0f,0f,.5f, -.5f,0f,0f,
            0f,0f,-.5f, 0f,-.5f,0f
        )
        val idx = intArrayOf(0,1,2,0,2,3,0,3,4,0,4,1,5,2,1,5,3,2,5,4,3,5,1,4)
        drawIndexed(verts, idx, transform, color)
    }

    private fun drawIndexed(vertices: FloatArray, indices: IntArray, transform: FloatArray, color: FloatArray) {
        val buffer = floatBuffer(vertices)
        val indexBuffer = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        indices.forEach { indexBuffer.put(it.toShort()) }
        indexBuffer.position(0)
        Matrix.multiplyMM(mvp, 0, vp, 0, transform, 0)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 0, buffer)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0)
        GLES20.glUniform4fv(colorHandle, 1, color, 0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indices.size, GLES20.GL_UNSIGNED_SHORT, indexBuffer)
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(values); position(0) }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        return shader
    }
}
