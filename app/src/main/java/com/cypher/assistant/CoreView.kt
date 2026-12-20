package com.cypher.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.min
import kotlin.math.sin

/** Animated arc-reactor style core that reflects what CYPHER is doing. */
class CoreView(context: Context) : View(context) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    @Volatile
    var state: State = State.IDLE

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val box = RectF()

    private var angle = 0f
    private var pulse = 0f
    private var lastFrame = 0L

    private fun colorFor(s: State): Int = when (s) {
        State.IDLE -> Color.parseColor("#00CFFF")
        State.LISTENING -> Color.parseColor("#00FF9C")
        State.THINKING -> Color.parseColor("#FFB020")
        State.SPEAKING -> Color.parseColor("#4DA3FF")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0.016f
        else ((now - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)
        lastFrame = now

        val current = state
        val speed = when (current) {
            State.IDLE -> 20f
            State.LISTENING -> 55f
            State.THINKING -> 200f
            State.SPEAKING -> 80f
        }
        val beat = when (current) {
            State.IDLE -> 1.2f
            State.LISTENING -> 3f
            State.THINKING -> 5f
            State.SPEAKING -> 4f
        }

        angle = (angle + speed * dt) % 360f
        pulse += dt * beat

        val color = colorFor(current)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f * 0.9f
        val stroke = resources.displayMetrics.density

        // outer thin ring
        ring.color = color
        ring.alpha = 70
        ring.strokeWidth = stroke * 1.5f
        canvas.drawCircle(cx, cy, r, ring)

        // rotating outer arcs
        ring.alpha = 230
        ring.strokeWidth = stroke * 4f
        ring.strokeCap = Paint.Cap.ROUND
        box.set(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f)
        for (i in 0 until 3) {
            canvas.drawArc(box, angle + i * 120f, 70f, false, ring)
        }

        // counter-rotating inner arcs
        ring.alpha = 150
        ring.strokeWidth = stroke * 2.5f
        box.set(cx - r * 0.62f, cy - r * 0.62f, cx + r * 0.62f, cy + r * 0.62f)
        for (i in 0 until 4) {
            canvas.drawArc(box, -angle * 1.6f + i * 90f, 40f, false, ring)
        }

        // pulsing core with soft glow
        val wave = 1f + 0.12f * sin(pulse * 2f * Math.PI.toFloat())
        fill.color = color
        fill.alpha = 45
        canvas.drawCircle(cx, cy, r * 0.42f * wave, fill)
        fill.alpha = 110
        canvas.drawCircle(cx, cy, r * 0.30f * wave, fill)
        fill.alpha = 255
        canvas.drawCircle(cx, cy, r * 0.16f * wave, fill)

        postInvalidateOnAnimation()
    }
}
