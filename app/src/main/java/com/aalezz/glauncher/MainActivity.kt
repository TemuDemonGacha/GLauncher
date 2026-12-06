package com.aalezz.glauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {

    private val REQ_TREE = 42
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var prefs: Prefs
    private lateinit var game: GameDef
    private lateinit var root: FrameLayout
    private lateinit var drawer: LinearLayout
    private lateinit var scrim: View

    private var copier: FolderCopier? = null
    private var copyingId: String? = null
    private var progressBar: ProgressBar? = null
    private var progressLabel: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        game = Games.byId(prefs.lastGame)
        root = FrameLayout(this)
        setContentView(root)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (copier == null) render()
    }

    // ---- utilidades de UI --------------------------------------------------------------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
        }

    private fun label(s: String, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private val textPrimary = Color.parseColor("#eef3ea")

    // ---- pantalla principal ------------------------------------------------------------------

    private fun render() {
        root.removeAllViews()
        root.setBackgroundColor(game.bg)
        window.statusBarColor = game.bg
        window.navigationBarColor = game.bg

        val items = GameValidator.validate(this, game)
        val okCount = items.count { it.ok }
        val complete = GameValidator.isComplete(items)
        val copyingThis = copier != null && copyingId == game.id

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(20))
        }

        // barra superior: hamburguesa + nombre + etiqueta de renderer
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val burger = TextView(this).apply {
            text = "☰"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(textPrimary)
            background = rounded(game.card, 10, game.line, 1)
            setOnClickListener { openDrawer() }
            contentDescription = "Abrir menú"
        }
        bar.addView(burger, LinearLayout.LayoutParams(dp(40), dp(40)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(label("GLauncher", 18f, textPrimary, true))
        titles.addView(label(game.title, 12f, game.muted))
        bar.addView(titles, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
        val vk = VulkanCheck.supportsVulkan11(this)
        bar.addView(label(if (vk) "Vulkan" else "OpenGL ES", 11f, if (vk) game.accent else game.muted, true).apply {
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = rounded(game.card, 6, game.line, 1)
        })
        col.addView(bar)

        col.addView(HeroView(this, game), LinearLayout.LayoutParams(-1, dp(120)).apply { topMargin = dp(14) })

        col.addView(label(game.title, 22f, textPrimary, true).apply { setPadding(0, dp(14), 0, 0) })
        col.addView(label("Versión de PC · $okCount de ${items.size} archivos verificados", 12f, game.muted)
            .apply { setPadding(0, dp(2), 0, dp(12)) })

        // lista de archivos
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(game.card, 12)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        items.forEach { it0 ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            row.addView(label(if (it0.ok) "✓" else "!", 15f, if (it0.ok) game.accent else Color.parseColor("#ffb347"), true),
                LinearLayout.LayoutParams(dp(22), -2))
            row.addView(label(it0.req.label, 13f, textPrimary), LinearLayout.LayoutParams(0, -2, 1f))
            val detail = if (it0.ok) (it0.found ?: "") else "falta ${it0.req.options.first()}"
            row.addView(label(detail, 11f, if (it0.ok) game.muted else Color.parseColor("#ffb347")))
            card.addView(row)
        }
        col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // progreso de copia
        if (copyingThis) {
            val pl = label("Preparando copia…", 12f, game.muted)
            val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
            progressLabel = pl
            progressBar = pb
            col.addView(pl)
            col.addView(pb, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(4); bottomMargin = dp(14) })
        } else {
            progressLabel = null
            progressBar = null
        }

        // botones
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val pickBtn = button(if (copyingThis) "Cancelar copia" else "Elegir carpeta", false) {
            if (copyingThis) copier?.cancelled?.set(true) else pickFolder()
        }
        val playBtn = button("Jugar", true) { play(items) }
        buttons.addView(pickBtn, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(8) })
        buttons.addView(playBtn, LinearLayout.LayoutParams(0, dp(46), 1f))
        col.addView(buttons)

        col.addView(label(
            if (complete) "Listo para jugar." else "Elige la carpeta de tu copia de PC de ${game.title}. Se copia a la memoria de la app.",
            11f, game.muted
        ).apply { setPadding(0, dp(12), 0, 0) })

        val scroll = ScrollView(this).apply { addView(col) }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        buildDrawer()
    }

    private fun button(text: String, filled: Boolean, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 14f
        gravity = Gravity.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        if (filled) {
            setTextColor(Color.parseColor("#0d120b"))
            background = rounded(game.accent, 10)
        } else {
            setTextColor(textPrimary)
            background = rounded(Color.TRANSPARENT, 10, game.line, 1)
        }
        setOnClickListener { onClick() }
    }

    // ---- menú hamburguesa --------------------------------------------------------------------

    private fun buildDrawer() {
        scrim = View(this).apply {
            setBackgroundColor(0x99000000.toInt())
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))

        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f130d"))
            setPadding(dp(14), dp(20), dp(14), dp(14))
        }
        val w = dp(260)
        root.addView(drawer, FrameLayout.LayoutParams(w, -1))
        drawer.translationX = -w.toFloat()

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(label("GLauncher", 18f, textPrimary, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(label("✕", 18f, textPrimary).apply { setOnClickListener { closeDrawer() } })
        drawer.addView(head)
        drawer.addView(label("v0.1 · arm64", 11f, Color.parseColor("#8fa086")).apply { setPadding(0, 0, 0, dp(14)) })

        drawer.addView(label("Juegos", 11f, Color.parseColor("#8fa086")).apply { setPadding(0, 0, 0, dp(6)) })
        Games.all.forEach { g ->
            val on = g.id == game.id
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(11), dp(8), dp(11))
                background = rounded(if (on) Color.parseColor("#1d2619") else Color.TRANSPARENT, 10)
                setOnClickListener {
                    if (copier != null) { toast("Espera a que termine la copia"); return@setOnClickListener }
                    game = g
                    prefs.lastGame = g.id
                    render()
                }
            }
            val dot = View(this).apply { background = rounded(g.accent, 6) }
            row.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(10) })
            row.addView(label(g.title, 14f, textPrimary, on), LinearLayout.LayoutParams(0, -2, 1f))
            if (on) row.addView(label("✓", 14f, textPrimary))
            drawer.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }

        drawer.addView(View(this).apply { setBackgroundColor(Color.parseColor("#2f3d2a")) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(10); bottomMargin = dp(10) })

        drawerItem("Ajustes") { closeDrawer(); showSettings() }
        drawerItem("Resolución") { closeDrawer(); showResolution() }
        drawerItem("Archivos del juego") { closeDrawer(); showFiles() }
        drawerItem("Acerca de") { closeDrawer(); showAbout() }
    }

    private fun drawerItem(text: String, onClick: () -> Unit) {
        drawer.addView(label(text, 14f, textPrimary).apply {
            setPadding(dp(8), dp(11), dp(8), dp(11))
            setOnClickListener { onClick() }
        })
    }

    private fun openDrawer() {
        scrim.visibility = View.VISIBLE
        scrim.alpha = 0f
        scrim.animate().alpha(1f).setDuration(180).start()
        drawer.animate().translationX(0f).setDuration(200).start()
    }

    private fun closeDrawer() {
        scrim.animate().alpha(0f).setDuration(180).withEndAction { scrim.visibility = View.GONE }.start()
        drawer.animate().translationX(-drawer.width.toFloat()).setDuration(200).start()
    }

    // ---- diálogos ----------------------------------------------------------------------------

    private fun showSettings() {
        val names = arrayOf("Controles táctiles", "Ocultar controles al usar mando", "Usar Vulkan si está disponible")
        val checked = booleanArrayOf(prefs.touchControls, prefs.autoHideTouch, prefs.preferVulkan)
        AlertDialog.Builder(this)
            .setTitle("Ajustes")
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Guardar") { _, _ ->
                prefs.touchControls = checked[0]
                prefs.autoHideTouch = checked[1]
                prefs.preferVulkan = checked[2]
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showResolution() {
        val options = floatArrayOf(0.5f, 0.75f, 1.0f)
        val names = arrayOf("50 % (más rápido)", "75 %", "100 % (nativa)")
        val current = options.indexOfFirst { it == prefs.resScale }.let { if (it < 0) 1 else it }
        AlertDialog.Builder(this)
            .setTitle("Resolución de render")
            .setSingleChoiceItems(names, current) { d, which ->
                prefs.resScale = options[which]
                d.dismiss()
            }
            .show()
    }

    private fun showFiles() {
        val dir = GameValidator.gameDir(this, game)
        AlertDialog.Builder(this)
            .setTitle("Archivos de ${game.title}")
            .setMessage("Ruta:\n${dir.absolutePath}\n\nAquí se guardan los archivos copiados de tu juego de PC. Puedes borrarlos para liberar espacio.")
            .setPositiveButton("Borrar copia") { _, _ ->
                Thread {
                    dir.deleteRecursively()
                    ui.post { toast("Copia borrada"); render() }
                }.start()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("GLauncher")
            .setMessage(
                "Launcher para jugar a tu propia copia de PC de GTA III, Vice City y San Andreas.\n\n" +
                        "No incluye ningún archivo del juego: tú eliges la carpeta de tu copia y la app " +
                        "la copia a su almacenamiento. Controles táctiles integrados y soporte de mando."
            )
            .setPositiveButton("Cerrar", null)
            .show()
    }

    // ---- selector de carpeta y copia ---------------------------------------------------------

    private fun pickFolder() {
        if (copier != null) { toast("Ya hay una copia en curso"); return }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, REQ_TREE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_TREE && resultCode == RESULT_OK) {
            data?.data?.let { startCopy(it) }
        }
    }

    private fun startCopy(tree: Uri) {
        val c = FolderCopier(this)
        copier = c
        copyingId = game.id
        val dest: File = GameValidator.gameDir(this, game)
        render()
        Thread {
            var last = 0L
            val ok = try {
                c.copy(tree, dest) { done, total, cur ->
                    val now = SystemClock.uptimeMillis()
                    if (now - last > 250) {
                        last = now
                        ui.post { updateProgress(done, total, cur) }
                    }
                }
            } catch (e: Exception) {
                ui.post { toast("Error al copiar: ${e.message}") }
                false
            }
            ui.post {
                copier = null
                copyingId = null
                toast(if (ok) "Archivos copiados" else "Copia detenida")
                render()
            }
        }.start()
    }

    private fun updateProgress(done: Long, total: Long, current: String) {
        val p = if (total > 0) (done * 1000 / total).toInt() else 0
        progressBar?.progress = p
        val mb = done / (1024 * 1024)
        val totalMb = total / (1024 * 1024)
        progressLabel?.text = "Copiando $mb de $totalMb MB · $current"
    }

    // ---- jugar -------------------------------------------------------------------------------

    private fun play(items: List<GameValidator.Item>) {
        if (copier != null) { toast("Espera a que termine la copia"); return }
        if (!GameValidator.isComplete(items)) {
            val missing = items.filter { !it.ok }.joinToString("\n") { "• ${it.req.options.first()}" }
            AlertDialog.Builder(this)
                .setTitle("Faltan archivos")
                .setMessage("Elige la carpeta de tu copia de PC. Falta:\n\n$missing")
                .setPositiveButton("Elegir carpeta") { _, _ -> pickFolder() }
                .setNegativeButton("Cerrar", null)
                .show()
            return
        }
        startActivity(Intent(this, GameActivity::class.java).putExtra("game", game.id))
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (this::drawer.isInitialized && drawer.translationX >= 0f) closeDrawer() else super.onBackPressed()
    }

    // ---- ilustración de cabecera (propia, sin arte de terceros) ------------------------------

    private class HeroView(ctx: Context, private val g: GameDef) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(c: Canvas) {
            val sx = width / 272f
            val sy = height / 120f
            fun rect(x: Float, y: Float, w: Float, h: Float, color: Int) {
                p.color = color
                c.drawRect(x * sx, y * sy, (x + w) * sx, (y + h) * sy, p)
            }
            p.color = g.card
            c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 12f * sx, 12f * sx, p)
            p.color = g.accent2
            c.drawCircle(200 * sx, 52 * sy, 26 * sy, p)
            val b = g.bg
            rect(0f, 84f, 272f, 36f, b)
            rect(14f, 56f, 26f, 64f, b)
            rect(46f, 40f, 22f, 80f, b)
            rect(74f, 64f, 30f, 56f, b)
            rect(112f, 48f, 20f, 72f, b)
            rect(138f, 70f, 34f, 50f, b)
            rect(224f, 60f, 28f, 60f, b)
            rect(0f, 100f, 272f, 3f, g.accent)
        }
    }
}
