package com.aalezz.glauncher

import android.app.Activity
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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.math.abs

class MainActivity : Activity() {

    /** Secciones de la app (sustituyen a los antiguos diálogos). */
    private enum class Section(val title: String) {
        HOME("Inicio"),
        SETTINGS("Ajustes"),
        RESOLUTION("Resolución"),
        FILES("Archivos del juego"),
        ABOUT("Acerca de"),
        CREDITS("Créditos")
    }

    private val REQ_TREE = 42
    private val REQ_GAME = 43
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

    private var section = Section.HOME
    /** Aviso mostrado en la pantalla de inicio (errores al jugar, archivos que faltan…). */
    private var notice: String? = null
    private var confirmDelete = false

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
        checkLastRun()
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
    private val warn = Color.parseColor("#ffb347")

    private fun go(target: Section) {
        section = target
        confirmDelete = false
        render()
    }

    /** Contenedor tipo tarjeta para las secciones. */
    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(game.card, 12)
        setPadding(dp(14), dp(8), dp(14), dp(8))
    }

    private fun header(col: LinearLayout, title: String, subtitle: String) {
        col.addView(label(title, 22f, textPrimary, true).apply { setPadding(0, dp(18), 0, 0) })
        col.addView(label(subtitle, 12f, game.muted).apply { setPadding(0, dp(2), 0, dp(14)) })
    }

    private fun paragraph(text: String) = label(text, 13f, textPrimary).apply {
        setPadding(0, dp(6), 0, dp(6))
        setLineSpacing(0f, 1.15f)
    }

    private fun fullWidth() = LinearLayout.LayoutParams(-1, -2)

    /** El renderer que se usará de verdad: Vulkan solo si el usuario lo eligió y el teléfono lo soporta. */
    private fun usingVulkan() = prefs.preferVulkan && VulkanCheck.supportsVulkan11(this)

    // ---- pantalla principal ------------------------------------------------------------------

    private fun render() {
        root.removeAllViews()
        root.setBackgroundColor(game.bg)
        window.statusBarColor = game.bg
        window.navigationBarColor = game.bg
        progressLabel = null
        progressBar = null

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
        titles.addView(label(if (section == Section.HOME) game.title else section.title, 12f, game.muted))
        bar.addView(titles, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
        val vkOn = usingVulkan()
        bar.addView(label(if (vkOn) "Vulkan" else "OpenGL ES", 11f, if (vkOn) game.accent else game.muted, true).apply {
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = rounded(game.card, 6, game.line, 1)
        })
        col.addView(bar)

        when (section) {
            Section.HOME -> homeContent(col)
            Section.SETTINGS -> settingsContent(col)
            Section.RESOLUTION -> resolutionContent(col)
            Section.FILES -> filesContent(col)
            Section.ABOUT -> aboutContent(col)
            Section.CREDITS -> creditsContent(col)
        }

        val scroll = ScrollView(this).apply { addView(col) }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        buildDrawer()
    }

    private fun homeContent(col: LinearLayout) {
        val items = GameValidator.validate(this, game)
        val okCount = items.count { it.ok }
        val complete = GameValidator.isComplete(items)
        val copyingThis = copier != null && copyingId == game.id

        // aviso (error al iniciar, archivos que faltan…)
        notice?.let { msg ->
            val n = label("$msg\n\n(toca para cerrar)", 12f, warn).apply {
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(game.card, 10, warn, 1)
                setOnClickListener {
                    notice = null
                    render()
                }
            }
            col.addView(n, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        }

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
            row.addView(label(if (it0.ok) "✓" else "!", 15f, if (it0.ok) game.accent else warn, true),
                LinearLayout.LayoutParams(dp(22), -2))
            row.addView(label(it0.req.label, 13f, textPrimary), LinearLayout.LayoutParams(0, -2, 1f))
            val detail = if (it0.ok) (it0.found ?: "") else "falta ${it0.req.options.first()}"
            row.addView(label(detail, 11f, if (it0.ok) game.muted else warn))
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

    // ---- sección: ajustes --------------------------------------------------------------------

    private fun switchRow(parent: LinearLayout, title: String, desc: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(title, 14f, textPrimary))
        texts.addView(label(desc, 11f, game.muted))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        val sw = Switch(this).apply {
            isChecked = value
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        row.addView(sw)
        parent.addView(row)
    }

    /** Fila seleccionable (estilo radio) para elegir una opción entre varias. */
    private fun optionRow(parent: LinearLayout, title: String, desc: String, on: Boolean, enabled: Boolean, onPick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(if (on) game.line else game.card, 10)
            alpha = if (enabled) 1f else 0.45f
            if (enabled) setOnClickListener { onPick() }
        }
        val dot = View(this).apply { background = rounded(if (on) game.accent else game.muted, 6) }
        row.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(12) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(title, 14f, textPrimary, on))
        texts.addView(label(desc, 11f, game.muted))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        if (on) row.addView(label("✓", 14f, game.accent, true))
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    private fun settingsContent(col: LinearLayout) {
        header(col, "Ajustes", "Se guardan al instante.")
        val p = panel()
        switchRow(p, "Controles táctiles", "Mostrar los controles en pantalla", prefs.touchControls) { prefs.touchControls = it }
        switchRow(p, "Ocultar al usar mando", "Los controles reaparecen al tocar la pantalla", prefs.autoHideTouch) { prefs.autoHideTouch = it }
        col.addView(p, fullWidth())

        // renderer gráfico: OpenGL ES 2 o Vulkan
        val vkSupported = VulkanCheck.supportsVulkan11(this)
        col.addView(label("Renderer gráfico", 12f, game.muted, true).apply { setPadding(0, dp(20), 0, dp(8)) })
        optionRow(col, "OpenGL ES 2", "Compatible con todos los teléfonos", !usingVulkan(), true) {
            prefs.preferVulkan = false
            render()
        }
        optionRow(
            col, "Vulkan",
            if (vkSupported) "Más rápido en teléfonos recientes" else "No disponible en este teléfono (necesita Vulkan 1.1)",
            usingVulkan(), vkSupported
        ) {
            prefs.preferVulkan = true
            render()
        }
    }

    // ---- sección: resolución -----------------------------------------------------------------

    private fun resolutionContent(col: LinearLayout) {
        header(col, "Resolución de render", "Menos resolución = más rendimiento.")
        val options = floatArrayOf(0.5f, 0.75f, 1.0f)
        val names = arrayOf("50 % (más rápido)", "75 %", "100 % (nativa)")
        options.forEachIndexed { i, v ->
            val on = abs(prefs.resScale - v) < 0.01f
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(14), dp(12), dp(14))
                background = rounded(if (on) game.line else game.card, 10)
                setOnClickListener {
                    prefs.resScale = v
                    render()
                }
            }
            val dot = View(this).apply { background = rounded(if (on) game.accent else game.muted, 6) }
            row.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(12) })
            row.addView(label(names[i], 14f, textPrimary, on), LinearLayout.LayoutParams(0, -2, 1f))
            if (on) row.addView(label("✓", 14f, game.accent, true))
            col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    // ---- sección: archivos -------------------------------------------------------------------

    private fun filesContent(col: LinearLayout) {
        val dir = GameValidator.gameDir(this, game)
        header(col, "Archivos de ${game.title}", "Copia local de tu juego de PC")
        val p = panel()
        p.addView(label("Ruta", 11f, game.muted).apply { setPadding(0, dp(8), 0, 0) })
        p.addView(label(dir.absolutePath, 12f, textPrimary).apply {
            setPadding(0, 0, 0, dp(8))
            setTextIsSelectable(true)
        })
        p.addView(label(if (dir.isDirectory) "Hay una copia guardada." else "Aún no hay copia.", 12f, game.muted)
            .apply { setPadding(0, 0, 0, dp(8)) })
        p.addView(paragraph("Aquí se guardan los archivos copiados de tu juego de PC. Puedes borrarlos para liberar espacio."))
        col.addView(p, fullWidth())

        val del = button(if (confirmDelete) "Toca otra vez para borrar" else "Borrar copia", confirmDelete) {
            if (copier != null) {
                toast("Espera a que termine la copia")
            } else if (!confirmDelete) {
                confirmDelete = true
                render()
            } else {
                confirmDelete = false
                Thread {
                    dir.deleteRecursively()
                    ui.post { toast("Copia borrada"); render() }
                }.start()
            }
        }
        col.addView(del, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(14) })
    }

    // ---- secciones: acerca de y créditos -----------------------------------------------------

    private fun aboutContent(col: LinearLayout) {
        header(col, "GLauncher", "Versión 0.1.0 · arm64")
        val p = panel()
        p.addView(paragraph("Launcher para jugar a tu propia copia de PC de GTA III, Vice City y San Andreas."))
        p.addView(paragraph("No incluye ningún archivo del juego: tú eliges la carpeta de tu copia y la app la copia a su almacenamiento."))
        p.addView(paragraph("Controles táctiles integrados y soporte de mando (Xbox, PlayStation y genéricos)."))
        col.addView(p, fullWidth())
    }

    private fun creditRow(parent: LinearLayout, role: String, name: String) {
        parent.addView(label(role, 11f, game.muted).apply { setPadding(0, dp(8), 0, 0) })
        parent.addView(label(name, 14f, textPrimary, true).apply { setPadding(0, 0, 0, dp(8)) })
    }

    private fun creditsContent(col: LinearLayout) {
        header(col, "Créditos", "Quién hizo qué")
        val p = panel()
        creditRow(p, "Proyecto", "TemuDemonGacha")
        creditRow(p, "Programación, icono y secciones", "Claude · Anthropic (asistente de IA)")
        creditRow(p, "Descompilación de San Andreas (PC)", "gtasa-pc-matching · Almamu y colaboradores")
        creditRow(p, "Ventana, entrada y audio del motor", "SDL2 · libsdl.org")
        creditRow(p, "Versión", "0.1.0")
        col.addView(p, fullWidth())
        col.addView(label(
            "GTA III, Vice City y San Andreas son marcas de Rockstar Games. GLauncher no está afiliado a Rockstar Games ni distribuye archivos de los juegos.",
            11f, game.muted
        ).apply { setPadding(0, dp(14), 0, 0) })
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
                    notice = null
                    go(Section.HOME)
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

        drawerItem("Inicio", Section.HOME)
        drawerItem("Ajustes", Section.SETTINGS)
        drawerItem("Resolución", Section.RESOLUTION)
        drawerItem("Archivos del juego", Section.FILES)
        drawerItem("Acerca de", Section.ABOUT)
        drawerItem("Créditos", Section.CREDITS)
    }

    private fun drawerItem(text: String, target: Section) {
        val on = section == target
        drawer.addView(label(text, 14f, textPrimary, on).apply {
            setPadding(dp(8), dp(11), dp(8), dp(11))
            background = rounded(if (on) Color.parseColor("#1d2619") else Color.TRANSPARENT, 10)
            setOnClickListener { go(target) }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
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
        if (requestCode == REQ_GAME) {
            // el motor no arrancó: se muestra el error como aviso en Inicio (onResume vuelve a pintar)
            notice = data?.getStringExtra("error")
            section = Section.HOME
        }
    }

    private fun startCopy(tree: Uri) {
        val c = FolderCopier(this)
        copier = c
        copyingId = game.id
        val dest: File = GameValidator.gameDir(this, game)
        section = Section.HOME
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

    /** La actividad del motor de San Andreas (SDL2). Solo existe si el build del port terminó bien. */
    private fun saActivityClass(): Class<*>? = try {
        Class.forName("com.aalezz.glauncher.SaActivity")
    } catch (e: ClassNotFoundException) {
        null
    }

    /** Carpeta de usuario del port: partidas guardadas, ajustes y el registro de la última ejecución. */
    private fun saUserDir() = File(getExternalFilesDir(null) ?: filesDir, "sa-user")

    /**
     * Si la última ejecución de San Andreas no terminó bien (el motor deja un marcador mientras corre y lo borra al
     * salir), enseña las últimas líneas de su registro como aviso.
     */
    private fun checkLastRun() {
        val dir = saUserDir()
        val marker = File(dir, "running.marker")
        if (!marker.exists()) return
        val tail = try {
            File(dir, "last-run.log").readLines().takeLast(18).joinToString("\n").takeLast(1800)
        } catch (e: Exception) {
            "(no hay registro)"
        }
        marker.delete()
        notice = "San Andreas se cerró de golpe. Últimas líneas del registro:\n\n$tail"
        section = Section.HOME
    }

    private fun play(items: List<GameValidator.Item>) {
        if (copier != null) { toast("Espera a que termine la copia"); return }
        if (!GameValidator.isComplete(items)) {
            val missing = items.filter { !it.ok }.joinToString("\n") { "• ${it.req.options.first()}" }
            notice = "Faltan archivos. Pulsa «Elegir carpeta» y selecciona tu copia de PC.\n\n$missing"
            render()
            return
        }
        notice = null

        if (game.id == "sa") {
            val sa = saActivityClass()
            if (sa == null) {
                notice = "Este APK no trae el motor de San Andreas: el build del port no terminó bien. " +
                    "Mira el registro del build (artefacto sa-android-out) para ver qué falló."
                render()
                return
            }
            startActivity(
                Intent(this, sa)
                    .putExtra("dataDir", GameValidator.gameDir(this, game).absolutePath)
                    .putExtra("userDir", saUserDir().absolutePath)
                    .putExtra("renderer", if (usingVulkan()) "vulkan" else "gles2")
            )
            return
        }

        @Suppress("DEPRECATION")
        startActivityForResult(Intent(this, GameActivity::class.java).putExtra("game", game.id), REQ_GAME)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            this::drawer.isInitialized && drawer.translationX >= 0f -> closeDrawer()
            section != Section.HOME -> go(Section.HOME)
            else -> super.onBackPressed()
        }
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
