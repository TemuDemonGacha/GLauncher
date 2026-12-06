package com.aalezz.glauncher

import android.content.Context
import java.io.File

object GameValidator {
    data class Item(val req: Req, val ok: Boolean, val found: String?)

    /** Carpeta local donde se copian los archivos del juego (todo en minúsculas). */
    fun gameDir(ctx: Context, game: GameDef): File =
        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "games/${game.id}")

    fun validate(ctx: Context, game: GameDef): List<Item> {
        val root = gameDir(ctx, game)
        return game.required.map { req ->
            val hit = req.options.firstOrNull { exists(root, it) }
            Item(req, hit != null, hit)
        }
    }

    fun isComplete(items: List<Item>) = items.all { it.ok }

    // Admite un comodín (asterisco) en el nombre del archivo, p. ej. las rutas de texto .gxt.
    // OJO: no escribir barra + asterisco dentro de un comentario, Kotlin lo toma como comentario anidado.
    private fun exists(root: File, path: String): Boolean {
        val slash = path.lastIndexOf('/')
        val dir = if (slash >= 0) File(root, path.substring(0, slash)) else root
        val name = if (slash >= 0) path.substring(slash + 1) else path
        if (!dir.isDirectory) return false
        if (!name.contains('*')) return File(dir, name).isFile
        val suffix = name.substringAfter('*')
        val prefix = name.substringBefore('*')
        return dir.listFiles()?.any { it.isFile && it.name.startsWith(prefix) && it.name.endsWith(suffix) } == true
    }
}
