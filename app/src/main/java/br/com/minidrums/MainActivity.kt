package br.com.minidrums

import android.app.Activity
import android.os.Bundle
import android.content.res.AssetFileDescriptor
import android.graphics.*
import android.media.AudioAttributes
import android.media.SoundPool
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.min

class MainActivity : Activity() {
    private lateinit var soundPool: SoundPool
    private val sounds = mutableMapOf<String, Int>()
    private val pending = mutableMapOf<String, Int>()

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
        val names = listOf("kick","snare","tom_high","tom_mid","tom_floor","hat_closed","hat_open","crash","ride","side_stick")
        names.forEach { key ->
            try {
                val afd: AssetFileDescriptor = assets.openFd("drums/$key.wav")
                val id = soundPool.load(afd, 1)
                pending[key] = id
                afd.close()
            } catch (_: Exception) { }
        }
        setContentView(DrumKitView(this) { key ->
            sounds[key]?.let { soundPool.play(it, 1f, 1f, 1, 0, 1f) }
        })
    }

    override fun onDestroy() {
        if (::soundPool.isInitialized) soundPool.release()
        super.onDestroy()
    }
}

private data class Pad(val key: String, val x: Float, val y: Float, val rx: Float, val ry: Float)

private class DrumKitView(context: android.content.Context, private val hit: (String) -> Unit) : View(context) {
    // Hit areas are aligned with the illustrated instruments, not visible buttons.
    private val pads = listOf(
        Pad("crash", .20f, .25f, .105f, .13f),
        Pad("ride", .82f, .25f, .105f, .13f),
        Pad("hat_open", .08f, .53f, .075f, .12f),
        Pad("hat_closed", .25f, .60f, .075f, .12f),
        Pad("tom_high", .43f, .43f, .095f, .12f),
        Pad("tom_mid", .62f, .43f, .095f, .12f),
        Pad("tom_floor", .83f, .65f, .105f, .14f),
        Pad("snare", .34f, .70f, .105f, .13f),
        Pad("kick", .55f, .77f, .145f, .18f),
        Pad("side_stick", .70f, .80f, .07f, .09f)
    )
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val active = mutableSetOf<Int>()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val unit = min(w, h)
        canvas.drawColor(Color.rgb(12, 16, 23))

        // Soft stage lighting and floor.
        p.shader = RadialGradient(w * .5f, h * .43f, unit * .82f,
            intArrayOf(Color.rgb(47, 62, 82), Color.rgb(20, 27, 39), Color.rgb(10, 13, 19)),
            floatArrayOf(0f, .58f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.color = Color.rgb(25, 31, 40)
        canvas.drawOval(w*.08f, h*.83f, w*.93f, h*1.08f, p)

        // Stands behind the kit.
        drawStand(canvas, w*.20f, h*.31f, w*.20f, h*.82f)
        drawStand(canvas, w*.82f, h*.31f, w*.82f, h*.83f)
        drawStand(canvas, w*.08f, h*.56f, w*.08f, h*.88f)
        drawStand(canvas, w*.25f, h*.62f, w*.25f, h*.90f)

        // Cymbals.
        drawCymbal(canvas, w*.20f, h*.25f, unit*.115f, unit*.052f, 0)
        drawCymbal(canvas, w*.82f, h*.25f, unit*.115f, unit*.052f, 1)
        drawCymbal(canvas, w*.08f, h*.53f, unit*.075f, unit*.035f, 2)
        drawCymbal(canvas, w*.25f, h*.60f, unit*.075f, unit*.035f, 3)

        // Rack toms and floor tom.
        drawDrum(canvas, w*.43f, h*.43f, unit*.090f, unit*.115f, true)
        drawDrum(canvas, w*.62f, h*.43f, unit*.090f, unit*.115f, true)
        drawDrum(canvas, w*.83f, h*.65f, unit*.105f, unit*.145f, true)

        // Snare and bass drum.
        drawDrum(canvas, w*.34f, h*.70f, unit*.105f, unit*.135f, false)
        drawDrum(canvas, w*.55f, h*.77f, unit*.145f, unit*.185f, false)
        drawStand(canvas, w*.70f, h*.80f, w*.70f, h*.91f)
        drawCymbal(canvas, w*.70f, h*.79f, unit*.060f, unit*.025f, 4)

        // Small highlights show which instrument was just touched.
        active.forEach { index ->
            val pad = pads[index]
            p.style = Paint.Style.STROKE
            p.strokeWidth = unit*.008f
            p.color = Color.argb(210, 115, 205, 255)
            canvas.drawOval((w*pad.x-unit*pad.rx*.9f), (h*pad.y-unit*pad.ry*.9f),
                (w*pad.x+unit*pad.rx*.9f), (h*pad.y+unit*pad.ry*.9f), p)
        }
        p.style = Paint.Style.FILL
        p.shader = null
    }

    private fun drawStand(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = min(width.toFloat(), height.toFloat())*.009f
        p.color = Color.rgb(105, 117, 132)
        c.drawLine(x1, y1, x2, y2, p)
        p.strokeWidth = min(width.toFloat(), height.toFloat())*.004f
        c.drawLine(x2, y2, x2-min(width.toFloat(),height.toFloat())*.055f, y2+min(width.toFloat(),height.toFloat())*.035f, p)
        c.drawLine(x2, y2, x2+min(width.toFloat(),height.toFloat())*.055f, y2+min(width.toFloat(),height.toFloat())*.035f, p)
        p.style = Paint.Style.FILL
    }

    private fun drawCymbal(c: Canvas, x: Float, y: Float, rx: Float, ry: Float, variant: Int) {
        p.shader = LinearGradient(x-rx, y-ry, x+rx, y+ry,
            intArrayOf(Color.rgb(112, 76, 29), Color.rgb(244, 199, 91), Color.rgb(164, 111, 39)), null,
            Shader.TileMode.CLAMP)
        c.drawOval(x-rx, y-ry, x+rx, y+ry, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = min(width.toFloat(),height.toFloat())*.003f
        p.color = Color.rgb(255, 222, 139)
        c.drawOval(x-rx*.88f, y-ry*.78f, x+rx*.88f, y+ry*.78f, p)
        p.style = Paint.Style.FILL
        p.color = Color.rgb(255, 224, 150)
        c.drawCircle(x, y, min(width.toFloat(),height.toFloat())*.012f, p)
        p.color = Color.rgb(65, 49, 31)
        c.drawCircle(x, y, min(width.toFloat(),height.toFloat())*.004f, p)
    }

    private fun drawDrum(c: Canvas, x: Float, y: Float, rx: Float, ry: Float, blue: Boolean) {
        val top = y-ry*.72f
        val bottom = y+ry*.72f
        val dark = if (blue) Color.rgb(8, 34, 62) else Color.rgb(27, 31, 39)
        val mid = if (blue) Color.rgb(24, 91, 145) else Color.rgb(66, 72, 81)
        val light = if (blue) Color.rgb(67, 151, 207) else Color.rgb(133, 143, 154)

        p.shader = LinearGradient(x-rx, y, x+rx, y,
            intArrayOf(dark, mid, light, mid, dark), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(x-rx, top, x+rx, bottom, rx*.16f, rx*.16f, p)
        p.shader = null
        p.color = Color.rgb(155, 169, 181)
        c.drawOval(x-rx, top-ry*.22f, x+rx, top+ry*.22f, p)
        p.shader = LinearGradient(x-rx, top, x+rx, top,
            intArrayOf(Color.rgb(35, 43, 53), Color.rgb(211, 218, 222), Color.rgb(77, 87, 98)), null,
            Shader.TileMode.CLAMP)
        c.drawOval(x-rx*.91f, top-ry*.17f, x+rx*.91f, top+ry*.17f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = min(width.toFloat(),height.toFloat())*.006f
        p.color = Color.rgb(190, 203, 214)
        c.drawOval(x-rx, top-ry*.22f, x+rx, top+ry*.22f, p)
        c.drawLine(x-rx*.88f, bottom-ry*.10f, x-rx*.88f, bottom+ry*.10f, p)
        c.drawLine(x+rx*.88f, bottom-ry*.10f, x+rx*.88f, bottom+ry*.10f, p)
        p.style = Paint.Style.FILL
        if (blue) {
            p.color = Color.argb(90, 180, 225, 255)
            c.drawOval(x-rx*.60f, y-ry*.45f, x-rx*.18f, y+ry*.30f, p)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val x = event.getX(index)
                val y = event.getY(index)
                pads.forEachIndexed { i, pad ->
                    val dx = (x - width*pad.x) / (min(width.toFloat(),height.toFloat())*pad.rx)
                    val dy = (y - height*pad.y) / (min(width.toFloat(),height.toFloat())*pad.ry)
                    if (dx*dx + dy*dy <= 1f) {
                        active.add(i)
                        hit(pad.key)
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                active.clear()
                invalidate()
            }
        }
        return true
    }
}
