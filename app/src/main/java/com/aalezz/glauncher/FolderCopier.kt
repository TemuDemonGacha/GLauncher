package com.aalezz.glauncher

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Copia el árbol elegido con el selector de carpetas (SAF) a la carpeta privada de la app,
 * pasando todos los nombres a minúsculas (Android distingue mayúsculas y los juegos de PC no).
 * No copia ejecutables (.exe/.dll/.asi).
 */
class FolderCopier(private val ctx: Context) {
    val cancelled = AtomicBoolean(false)

    private class Entry(val doc: DocumentFile, val rel: String)

    fun copy(tree: Uri, dest: File, onProgress: (copied: Long, total: Long, current: String) -> Unit): Boolean {
        val root = DocumentFile.fromTreeUri(ctx, tree) ?: return false
        val entries = ArrayList<Entry>()
        scan(root, "", entries)

        val total = entries.sumOf { it.doc.length() }
        var done = 0L
        val buf = ByteArray(1 shl 20)

        for (e in entries) {
            if (cancelled.get()) return false
            val out = File(dest, e.rel)
            val len = e.doc.length()
            if (out.isFile && out.length() == len) {
                done += len
                onProgress(done, total, e.rel)
                continue
            }
            out.parentFile?.mkdirs()
            val input = ctx.contentResolver.openInputStream(e.doc.uri) ?: continue
            input.use { ins ->
                FileOutputStream(out).use { os ->
                    while (true) {
                        if (cancelled.get()) return false
                        val n = ins.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        done += n
                        onProgress(done, total, e.rel)
                    }
                }
            }
        }
        return true
    }

    private fun scan(dir: DocumentFile, prefix: String, out: MutableList<Entry>) {
        for (f in dir.listFiles()) {
            val name = (f.name ?: continue).lowercase()
            val rel = if (prefix.isEmpty()) name else "$prefix/$name"
            if (f.isDirectory) {
                scan(f, rel, out)
            } else if (!isSkipped(name)) {
                out.add(Entry(f, rel))
            }
        }
    }

    private fun isSkipped(name: String) =
        name.endsWith(".exe") || name.endsWith(".dll") || name.endsWith(".asi")
}
