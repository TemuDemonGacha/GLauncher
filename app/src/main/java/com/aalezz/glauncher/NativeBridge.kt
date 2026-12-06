package com.aalezz.glauncher

import android.view.Surface

/** Puente JNI hacia el motor del juego (una .so por juego, ver README). */
object NativeBridge {
    init {
        System.loadLibrary("glauncher_bridge")
    }

    // Botones del mando virtual (ids que recibe el motor)
    const val BTN_A = 0
    const val BTN_B = 1
    const val BTN_X = 2
    const val BTN_Y = 3
    const val BTN_L1 = 4
    const val BTN_R1 = 5
    const val BTN_L3 = 6
    const val BTN_R3 = 7
    const val BTN_START = 8
    const val BTN_SELECT = 9
    const val BTN_DUP = 10
    const val BTN_DDOWN = 11
    const val BTN_DLEFT = 12
    const val BTN_DRIGHT = 13

    // Ejes
    const val AXIS_LX = 0
    const val AXIS_LY = 1
    const val AXIS_RX = 2
    const val AXIS_RY = 3
    const val AXIS_LT = 4
    const val AXIS_RT = 5

    /** Devuelve null si arrancó bien, o un mensaje de error. */
    external fun start(engineLib: String, dataPath: String, surface: Surface, useVulkan: Boolean, resScale: Float): String?
    external fun stop()
    external fun padButton(id: Int, down: Boolean)
    external fun padAxis(axis: Int, value: Float)
}
