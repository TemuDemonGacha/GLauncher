package com.aalezz.glauncher

import android.graphics.Color

/** Un archivo (o alternativas) que debe existir dentro de la carpeta del juego. Rutas en minúsculas. */
data class Req(val label: String, val options: List<String>)

data class GameDef(
    val id: String,
    val title: String,
    /** Nombre de la librería nativa del motor, sin "lib" ni ".so". */
    val engineLib: String,
    val accent: Int,
    val accent2: Int,
    val bg: Int,
    val card: Int,
    val line: Int,
    val muted: Int,
    val required: List<Req>
)

object Games {
    private fun c(hex: String) = Color.parseColor(hex)

    val SA = GameDef(
        id = "sa", title = "San Andreas", engineLib = "glauncher_sa",
        accent = c("#5fae3c"), accent2 = c("#f08a24"),
        bg = c("#141a12"), card = c("#1e271b"), line = c("#2f3d2a"), muted = c("#a8b79f"),
        required = listOf(
            Req("models", listOf("models/gta3.img")),
            Req("models (int)", listOf("models/gta_int.img")),
            Req("data", listOf("data/gta.dat")),
            Req("handling", listOf("data/handling.cfg")),
            Req("anim", listOf("anim/ped.ifp")),
            Req("text", listOf("text/*.gxt")),
            Req("audio", listOf("audio/config/banklkup.dat"))
        )
    )

    val VC = GameDef(
        id = "vc", title = "Vice City", engineLib = "glauncher_vc",
        accent = c("#ff4fa3"), accent2 = c("#2de2e6"),
        bg = c("#170f1f"), card = c("#241830"), line = c("#3d2a52"), muted = c("#b9a3c9"),
        required = listOf(
            Req("models", listOf("models/gta3.img")),
            Req("data", listOf("data/gta_vc.dat")),
            Req("anim", listOf("anim/ped.ifp")),
            Req("text", listOf("text/*.gxt")),
            Req("audio", listOf("audio/sfx.raw", "audio/sfx.sdt"))
        )
    )

    val III = GameDef(
        id = "g3", title = "GTA III", engineLib = "glauncher_iii",
        accent = c("#8fb0c9"), accent2 = c("#e0b84a"),
        bg = c("#12161a"), card = c("#1b2229"), line = c("#2c3844"), muted = c("#9fb0bf"),
        required = listOf(
            Req("models", listOf("models/gta3.img")),
            Req("data", listOf("data/gta3.dat")),
            Req("anim", listOf("anim/ped.ifp")),
            Req("text", listOf("text/*.gxt")),
            Req("audio", listOf("audio/sfx.raw", "audio/sfx.sdt"))
        )
    )

    val all = listOf(SA, VC, III)

    fun byId(id: String?): GameDef = all.firstOrNull { it.id == id } ?: SA
}
