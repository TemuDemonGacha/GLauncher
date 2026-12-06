package com.aalezz.glauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

/**
 * Controles táctiles integrados: stick izquierdo flotante (mitad izquierda), cámara con arrastre
 * (mitad derecha), botones A/B/X/Y, L1/R1, L2/R2 (gatillos) y Start/Select.
 * Envía todo al motor como si fuera un mando.
 */
class TouchControlsView(ctx: Context, private val accent: Int) : View(ctx) {

    var shown = true
        set(v) { field = v; postInvalidate() }

    /** Se llama cuando el jugador toca la pantalla estando los controles ocultos. */
    var onRevealed: (() -> Unit)? = null

    private class Btn(val label: String, val id: Int, val axis: Int, val isPill: Boolean = false) {
        var cx = 0f; var cy = 0f; var r = 0f; var pointer = -1
    }

    private val buttons = listOf(
        Btn("A", NativeBridge.BTN_A, -1), Btn("B", NativeBridge.BTN_B, -1),
        Btn("X", NativeBridge.BTN_X, -1), Btn("Y", NativeBridge.BTN_Y, -1),
        Btn("L1", NativeBridge.BTN_L1, -1), Btn("R1", NativeBridge.BTN_R1, -1),
        Btn("L2", -1, NativeBridge.AXIS_LT), Btn("R2", -1, NativeBridge.AXIS_RT),
        Btn("SEL", NativeBridge.BTN_SELECT, -1, true), Btn("START", NativeBridge.BTN_START, -1, true)
    )

    private var unit = 1f
    private var lPtr = -1; private var lx0 = 0f; private var ly0 = 0f; private var lx = 0f; private var ly = 0f
    private var rPtr = -1; private var rx0 = 0f; private var ry0 = 0f; private var rx = 0f; private var ry = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = 0xFFFFFFFF.toInt() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        unit = min(w, h) / 10f
        val u = unit
        val cx = w - 3.4f * u
        val cy = h - 3.0f * u
        place("A", cx, cy + 1.35f * u, 0.9f * u)
        place("B", cx + 1.35f * u, cy, 0.9f * u)
        place("X", cx - 1.35f * u, cy, 0.9f * u)
        place("Y", cx, cy - 1.35f * u, 0.9f * u)
        place("L1", 1.9f * u, 1.1f * u, 0.75f * u)
        place("R1", w - 1.9f * u, 1.1f * u, 0.75f * u)
        place("L2", 1.9f * u, 2.8f * u, 0.75f * u)
        place("R2", w - 1.9f * u, 2.8f * u, 0.75f * u)
        place("SEL", w / 2f - 1.5f * u, 0.8f * u, 0.5f * u)
        place("START", w / 2f + 1.5f * u, 0.8f * u, 0.5f * u)
        text.textSize = 0.55f * u
    }

    private fun place(label: String, x: Float, y: Float, r: Float) {
        buttons.first { it.label == label }.apply { cx = x; cy = y; this.r = r }
    }

    // ---- entrada -----------------------------------------------------------------------------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!shown && e.actionMasked == MotionEvent.ACTION_DOWN) {
            shown = true
            onRevealed?.invoke()
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> down(e, e.actionIndex)
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) move(e, i)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        invalidate()
        return true
    }

    private fun down(e: MotionEvent, i: Int) {
        val id = e.getPointerId(i)
        val x = e.getX(i); val y = e.getY(i)
        val b = buttons.firstOrNull { it.pointer == -1 && hypot(x - it.cx, y - it.cy) <= it.r * 1.2f }
        if (b != null) {
            b.pointer = id
            if (b.id >= 0) NativeBridge.padButton(b.id, true) else NativeBridge.padAxis(b.axis, 1f)
            return
        }
        if (x < width * 0.45f) {
            if (lPtr == -1) { lPtr = id; lx0 = x; ly0 = y; lx = 0f; ly = 0f }
        } else if (rPtr == -1) {
            rPtr = id; rx0 = x; ry0 = y; rx = 0f; ry = 0f
        }
    }

    private fun move(e: MotionEvent, i: Int) {
        val id = e.getPointerId(i)
        val x = e.getX(i); val y = e.getY(i)
        if (id == lPtr) {
            val (nx, ny) = clamp((x - lx0) / (2.2f * unit), (y - ly0) / (2.2f * unit))
            lx = nx; ly = ny
            NativeBridge.padAxis(NativeBridge.AXIS_LX, lx)
            NativeBridge.padAxis(NativeBridge.AXIS_LY, ly)
        } else if (id == rPtr) {
            val (nx, ny) = clamp((x - rx0) / (1.6f * unit), (y - ry0) / (1.6f * unit))
            rx = nx; ry = ny
            NativeBridge.padAxis(NativeBridge.AXIS_RX, rx)
            NativeBridge.padAxis(NativeBridge.AXIS_RY, ry)
        }
    }

    private fun up(id: Int) {
        buttons.firstOrNull { it.pointer == id }?.let {
            it.pointer = -1
            if (it.id >= 0) NativeBridge.padButton(it.id, false) else NativeBridge.padAxis(it.axis, 0f)
        }
        if (id == lPtr) {
            lPtr = -1; lx = 0f; ly = 0f
            NativeBridge.padAxis(NativeBridge.AXIS_LX, 0f); NativeBridge.padAxis(NativeBridge.AXIS_LY, 0f)
        }
        if (id == rPtr) {
            rPtr = -1; rx = 0f; ry = 0f
            NativeBridge.padAxis(NativeBridge.AXIS_RX, 0f); NativeBridge.padAxis(NativeBridge.AXIS_RY, 0f)
        }
    }

    private fun releaseAll() {
        buttons.filter { it.pointer != -1 }.forEach { up(it.pointer) }
        if (lPtr != -1) up(lPtr)
        if (rPtr != -1) up(rPtr)
    }

    private fun clamp(x: Float, y: Float): Pair<Float, Float> {
        val m = hypot(x, y)
        return if (m > 1f) Pair(x / m, y / m) else Pair(x, y)
    }

    // ---- dibujo ------------------------------------------------------------------------------

    override fun onDraw(c: Canvas) {
        if (!shown) return
        val u = unit

        // stick izquierdo (flotante)
        val bx = if (lPtr != -1) lx0 else 3.0f * u
        val by = if (lPtr != -1) ly0 else height - 3.0f * u
        fill.color = 0x33000000; c.drawCircle(bx, by, 2.2f * u, fill)
        stroke.color = accent; stroke.alpha = 120; c.drawCircle(bx, by, 2.2f * u, stroke)
        fill.color = accent; fill.alpha = if (lPtr != -1) 200 else 110
        c.drawCircle(bx + lx * 2.2f * u, by + ly * 2.2f * u, 0.9f * u, fill)

        // zona de cámara (solo cuando se arrastra)
        if (rPtr != -1) {
            stroke.color = accent; stroke.alpha = 120; c.drawCircle(rx0, ry0, 1.6f * u, stroke)
            fill.color = accent; fill.alpha = 200
            c.drawCircle(rx0 + rx * 1.6f * u, ry0 + ry * 1.6f * u, 0.6f * u, fill)
        }

        for (b in buttons) {
            val pressed = b.pointer != -1
            fill.color = if (pressed) accent else 0x55000000
            fill.alpha = if (pressed) 220 else 110
            if (b.isPill) {
                c.drawRoundRect(b.cx - b.r * 1.6f, b.cy - b.r, b.cx + b.r * 1.6f, b.cy + b.r, b.r, b.r, fill)
            } else {
                c.drawCircle(b.cx, b.cy, b.r, fill)
            }
            stroke.color = accent; stroke.alpha = 150
            if (!b.isPill) c.drawCircle(b.cx, b.cy, b.r, stroke)
            val size = if (b.isPill) 0.32f * u else 0.55f * u
            text.textSize = size
            c.drawText(b.label, b.cx, b.cy + size / 3f, text)
        }
    }
}
