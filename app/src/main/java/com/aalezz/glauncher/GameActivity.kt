package com.aalezz.glauncher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Pantalla de juego: superficie nativa + controles táctiles + soporte de mando. */
class GameActivity : Activity(), SurfaceHolder.Callback {

    private lateinit var game: GameDef
    private lateinit var prefs: Prefs
    private lateinit var touch: TouchControlsView
    private var resized = false
    private var started = false
    private var backAt = 0L

    private var hatX = 0
    private var hatY = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        game = Games.byId(intent.getStringExtra("game"))
        prefs = Prefs(this)

        val root = FrameLayout(this)
        val surface = SurfaceView(this)
        surface.holder.addCallback(this)
        touch = TouchControlsView(this, game.accent)
        touch.shown = prefs.touchControls && !(prefs.autoHideTouch && gamepadConnected())
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(touch, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        hideSystemBars()
    }

    // ---- superficie --------------------------------------------------------------------------

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
        val scale = prefs.resScale
        if (!resized && scale < 0.99f) {
            resized = true
            holder.setFixedSize((w * scale).roundToInt(), (h * scale).roundToInt())
            return
        }
        if (started) return
        started = true
        val useVulkan = prefs.preferVulkan && VulkanCheck.supportsVulkan11(this)
        val dir = GameValidator.gameDir(this, game).absolutePath
        val err = NativeBridge.start(game.engineLib, dir, holder.surface, useVulkan, scale)
        if (err != null) {
            // El motor no arrancó: se vuelve al launcher y el error se muestra como aviso allí.
            started = false
            setResult(RESULT_FIRST_USER, Intent().putExtra("error", "No se pudo iniciar ${game.title}\n$err"))
            finish()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (started) NativeBridge.stop()
        started = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
    }

    // ---- mando -------------------------------------------------------------------------------

    private fun gamepadConnected(): Boolean = InputDevice.getDeviceIds().any { id ->
        val src = InputDevice.getDevice(id)?.sources ?: 0
        (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun padUsed() {
        if (prefs.autoHideTouch && touch.shown) touch.shown = false
    }

    private fun keyToButton(code: Int): Int = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> NativeBridge.BTN_A
        KeyEvent.KEYCODE_BUTTON_B -> NativeBridge.BTN_B
        KeyEvent.KEYCODE_BUTTON_X -> NativeBridge.BTN_X
        KeyEvent.KEYCODE_BUTTON_Y -> NativeBridge.BTN_Y
        KeyEvent.KEYCODE_BUTTON_L1 -> NativeBridge.BTN_L1
        KeyEvent.KEYCODE_BUTTON_R1 -> NativeBridge.BTN_R1
        KeyEvent.KEYCODE_BUTTON_THUMBL -> NativeBridge.BTN_L3
        KeyEvent.KEYCODE_BUTTON_THUMBR -> NativeBridge.BTN_R3
        KeyEvent.KEYCODE_BUTTON_START -> NativeBridge.BTN_START
        KeyEvent.KEYCODE_BUTTON_SELECT -> NativeBridge.BTN_SELECT
        KeyEvent.KEYCODE_DPAD_UP -> NativeBridge.BTN_DUP
        KeyEvent.KEYCODE_DPAD_DOWN -> NativeBridge.BTN_DDOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> NativeBridge.BTN_DLEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> NativeBridge.BTN_DRIGHT
        else -> -1
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val fromPad = (e.source and (InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK or InputDevice.SOURCE_DPAD)) != 0
        val btn = keyToButton(e.keyCode)
        if (fromPad && btn >= 0) {
            padUsed()
            if (e.repeatCount == 0) NativeBridge.padButton(btn, e.action == KeyEvent.ACTION_DOWN)
            return true
        }
        // L2/R2 digitales (algunos mandos los reportan como botones)
        if (fromPad && (e.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || e.keyCode == KeyEvent.KEYCODE_BUTTON_R2)) {
            padUsed()
            val axis = if (e.keyCode == KeyEvent.KEYCODE_BUTTON_L2) NativeBridge.AXIS_LT else NativeBridge.AXIS_RT
            NativeBridge.padAxis(axis, if (e.action == KeyEvent.ACTION_DOWN) 1f else 0f)
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val isStick = (ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (isStick && ev.action == MotionEvent.ACTION_MOVE) {
            val lx = axis(ev, MotionEvent.AXIS_X)
            val ly = axis(ev, MotionEvent.AXIS_Y)
            val rx = stronger(axis(ev, MotionEvent.AXIS_Z), axis(ev, MotionEvent.AXIS_RX))
            val ry = stronger(axis(ev, MotionEvent.AXIS_RZ), axis(ev, MotionEvent.AXIS_RY))
            val lt = max(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rt = max(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS))
            if (lx != 0f || ly != 0f || rx != 0f || ry != 0f || lt > 0.1f || rt > 0.1f) padUsed()
            NativeBridge.padAxis(NativeBridge.AXIS_LX, lx)
            NativeBridge.padAxis(NativeBridge.AXIS_LY, ly)
            NativeBridge.padAxis(NativeBridge.AXIS_RX, rx)
            NativeBridge.padAxis(NativeBridge.AXIS_RY, ry)
            NativeBridge.padAxis(NativeBridge.AXIS_LT, lt)
            NativeBridge.padAxis(NativeBridge.AXIS_RT, rt)
            updateHat(ev.getAxisValue(MotionEvent.AXIS_HAT_X).roundToInt(), ev.getAxisValue(MotionEvent.AXIS_HAT_Y).roundToInt())
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun axis(ev: MotionEvent, axis: Int): Float {
        val v = ev.getAxisValue(axis)
        val flat = ev.device?.getMotionRange(axis, ev.source)?.flat ?: 0f
        return if (abs(v) <= max(flat, 0.12f)) 0f else v
    }

    private fun stronger(a: Float, b: Float) = if (abs(a) >= abs(b)) a else b

    /** La cruceta de muchos mandos llega como eje HAT; se convierte en botones. */
    private fun updateHat(x: Int, y: Int) {
        if (x != hatX) {
            if (hatX == -1) NativeBridge.padButton(NativeBridge.BTN_DLEFT, false)
            if (hatX == 1) NativeBridge.padButton(NativeBridge.BTN_DRIGHT, false)
            if (x == -1) NativeBridge.padButton(NativeBridge.BTN_DLEFT, true)
            if (x == 1) NativeBridge.padButton(NativeBridge.BTN_DRIGHT, true)
            hatX = x
        }
        if (y != hatY) {
            if (hatY == -1) NativeBridge.padButton(NativeBridge.BTN_DUP, false)
            if (hatY == 1) NativeBridge.padButton(NativeBridge.BTN_DDOWN, false)
            if (y == -1) NativeBridge.padButton(NativeBridge.BTN_DUP, true)
            if (y == 1) NativeBridge.padButton(NativeBridge.BTN_DDOWN, true)
            hatY = y
        }
    }

    /** Doble pulsación de atrás para salir (sin popup). */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val now = SystemClock.uptimeMillis()
        if (now - backAt < 2000) {
            finish()
        } else {
            backAt = now
            Toast.makeText(this, "Pulsa atrás otra vez para salir de ${game.title}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        if (started) NativeBridge.stop()
        started = false
        super.onDestroy()
    }
}
