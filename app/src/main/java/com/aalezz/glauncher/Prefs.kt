package com.aalezz.glauncher

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("glauncher", Context.MODE_PRIVATE)

    var lastGame: String
        get() = sp.getString("lastGame", "sa") ?: "sa"
        set(v) = sp.edit().putString("lastGame", v).apply()

    /** Mostrar controles táctiles al tocar la pantalla. */
    var touchControls: Boolean
        get() = sp.getBoolean("touchControls", true)
        set(v) = sp.edit().putBoolean("touchControls", v).apply()

    /** Ocultar los controles táctiles en cuanto se use un mando. */
    var autoHideTouch: Boolean
        get() = sp.getBoolean("autoHideTouch", true)
        set(v) = sp.edit().putBoolean("autoHideTouch", v).apply()

    var preferVulkan: Boolean
        get() = sp.getBoolean("preferVulkan", true)
        set(v) = sp.edit().putBoolean("preferVulkan", v).apply()

    /** 0.5, 0.75 o 1.0 */
    var resScale: Float
        get() = sp.getFloat("resScale", 0.75f)
        set(v) = sp.edit().putFloat("resScale", v).apply()
}
