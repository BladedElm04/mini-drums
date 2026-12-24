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
    private lateinit var kitView: DrumKitView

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
        kitView = DrumKitView(this) { key ->
            sounds[key]?.let { soundPool.play(it, 1f, 1f, 1, 0, 1f) }
        }
        setContentView(kitView)
    }

    override fun onDestroy() {
        if (::soundPool.isInitialized) soundPool.release()
        super.onDestroy()
    }
}

private data class Pad(val key: String, val label: String, val x: Float, val y: Float, val r: Float, val cymbal: Boolean = false)

private class DrumKitView(context: android.content.Context, val hit: (String) -> Unit) : View(context) {
    private val pads = listOf(
        Pad("crash","CRASH",.16f,.20f,.105f,true),
        Pad("ride","RIDE",.84f,.20f,.105f,true),
        Pad("hat_open","OPEN HAT",.08f,.54f,.085f,true),
        Pad("hat_closed","HI-HAT",.22f,.69f,.085f,true),
        Pad("tom_high","TOM 1",.39f,.37f,.095f),
        Pad("tom_mid","TOM 2",.61f,.37f,.095f),
        Pad("tom_floor","FLOOR TOM",.82f,.60f,.115f),
        Pad("snare","SNARE",.34f,.72f,.12f),
        Pad("kick","KICK",.55f,.79f,.14f),
        Pad("side_stick","SIDE STICK",.70f,.82f,.075f)
    )
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val active = mutableSetOf<Int>()

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.rgb(17,20,25))
        val scale = min(width.toFloat(), height.toFloat())
        paint.color = Color.rgb(230,233,238); paint.textSize = scale * .035f
        paint.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        c.drawText("MINI DRUMS", width/2f, height*.075f, paint)
        paint.color = Color.rgb(125,135,148); paint.textSize = scale*.018f
        c.drawText("TOQUE NOS INSTRUMENTOS  •  MULTITOQUE  •  OFFLINE", width/2f, height*.11f, paint)

        pads.forEachIndexed { i, p ->
            val cx = width*p.x; val cy = height*p.y; val radius = scale*p.r
            paint.style = Paint.Style.FILL
            paint.color = if (i in active) Color.rgb(90,105,120) else if (p.cymbal) Color.rgb(168,132,54) else Color.rgb(62,72,84)
            c.drawCircle(cx,cy,radius,paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = scale*.012f
            paint.color = if (p.cymbal) Color.rgb(230,190,95) else Color.rgb(145,158,174)
            c.drawCircle(cx,cy,radius*.91f,paint)
            paint.strokeWidth = scale*.003f
            c.drawCircle(cx,cy,radius*.72f,paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(245,246,248)
            paint.textSize = scale * if (p.label.length > 8) .022f else .027f
            paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
            c.drawText(p.label,cx,cy+paint.textSize*.35f,paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val x = event.getX(index); val y = event.getY(index)
                val padIndex = pads.indices.minByOrNull { i ->
                    val dx = x - width*pads[i].x; val dy = y - height*pads[i].y
                    dx*dx + dy*dy
                } ?: -1
                if (padIndex >= 0) {
                    val p = pads[padIndex]
                    val dx=x-width*p.x; val dy=y-height*p.y
                    if (dx*dx+dy*dy <= (min(width.toFloat(),height.toFloat())*p.r*1.18f).let { it*it }) {
                        active.add(padIndex); hit(p.key); invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                active.clear(); invalidate()
            }
        }
        return true
    }
}
