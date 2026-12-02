package com.personal.ordenacapturas

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: MoverPrefs
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private val dp get() = resources.displayMetrics.density

    private val cBg = 0xFFF3F4F6.toInt()
    private val cCard = 0xFFFFFFFF.toInt()
    private val cText = 0xFF111827.toInt()
    private val cSub = 0xFF6B7280.toInt()
    private val cDivider = 0xFFE5E7EB.toInt()
    private val cAccent = 0xFF2563EB.toInt()
    private val cTrackOff = 0xFFD1D5DB.toInt()
    private val cOk = 0xFF16A34A.toInt()
    private val cWarn = 0xFFD97706.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = MoverPrefs(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), 0, px(16), px(28))
        }
        scroll = ScrollView(this).apply {
            setBackgroundColor(cBg)
            isFillViewport = true
            clipToPadding = false
            addView(content)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setOnApplyWindowInsetsListener { v, insets ->
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    v.setPadding(0, bars.top, 0, bars.bottom)
                    insets
                }
            } else {
                @Suppress("DEPRECATION")
                fitsSystemWindows = true
            }
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        ScreenshotJobService.schedule(this)
        render()
    }

    private fun render() {
        val y = scroll.scrollY
        content.removeAllViews()

        content.addView(text("OrdenaCapturas", 28f, cText, bold = true).apply {
            setPadding(px(8), px(24), px(8), px(2))
        })
        content.addView(text("Saca tus capturas de DCIM automáticamente", 14f, cSub).apply {
            setPadding(px(8), 0, px(8), px(18))
        })

        val hasPerm = MoverEngine.hasStoragePermission(this)
        val active = hasPerm && prefs.autoEnabled && ScreenshotJobService.isScheduled(this)

        content.addView(card(listOf(heroRow(
            ok = active,
            title = when {
                !hasPerm -> "Falta permiso de archivos"
                active -> "Vigilancia automática activa"
                else -> "Modo automático pausado"
            },
            summary = when {
                !hasPerm -> "Concédele acceso a archivos para poder mover capturas fuera de DCIM."
                active -> "Las capturas nuevas en DCIM/Screenshots se moverán a Pictures/Screenshots sin gastar batería."
                else -> "Activa el interruptor de abajo para mover capturas automáticamente."
            }
        ))))

        if (!hasPerm) {
            section("Paso obligatorio")
            content.addView(card(listOf(
                row("Permitir acceso a archivos", "Toca aquí para conceder el permiso en Ajustes", highlight = true) {
                    requestStoragePermission()
                }
            )))
        }

        section("Automatización")
        content.addView(card(listOf(
            switchRow(
                "Mover capturas automáticamente",
                "De DCIM/Screenshots → Pictures/Screenshots",
                prefs.autoEnabled
            ) {
                prefs.autoEnabled = it
                ScreenshotJobService.schedule(this)
                render()
            },
            switchRow(
                "Mover también grabaciones",
                "De DCIM/ScreenRecorder → Movies/ScreenRecordings",
                prefs.moveRecordings
            ) {
                prefs.moveRecordings = it
                ScreenshotJobService.schedule(this)
                render()
            }
        )))

        val pending = MoverEngine.countPending(this)
        section("Limpieza y estado")
        content.addView(card(listOf(
            row(
                "Mover archivos existentes ahora",
                if (!hasPerm) "Concede primero el permiso de archivos"
                else if (pending == 0) "No hay capturas pendientes en DCIM"
                else "$pending archivo(s) esperando en DCIM — toca para mover",
                highlight = pending > 0
            ) {
                runManualMove()
            },
            row(
                "Historial",
                "Total movidos: ${prefs.totalMoved}  ·  ${prefs.lastRun}"
            ) {
                Toast.makeText(this, "Total movidos: ${prefs.totalMoved}", Toast.LENGTH_SHORT).show()
            }
        )))

        section("Importante en Realme y Redmi")
        content.addView(card(listOf(
            row(
                "Evitar que el sistema cierre la vigilancia",
                "Abre Ajustes de la app → activa 'Inicio automático' y pon Batería en 'Sin restricciones'"
            ) {
                openAppSettings()
            }
        )))

        content.addView(text(
            "No usa servicios permanentes en segundo plano. Android despierta la app solo unos segundos cuando detecta una captura nueva.",
            12f, cSub
        ).apply {
            gravity = Gravity.CENTER
            setPadding(px(20), px(20), px(20), px(8))
        })

        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun runManualMove() {
        if (!MoverEngine.hasStoragePermission(this)) {
            requestStoragePermission()
            return
        }
        Toast.makeText(this, "Moviendo archivos...", Toast.LENGTH_SHORT).show()
        Thread {
            val moved = MoverEngine.movePending(applicationContext, forceImmediate = true)
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (moved > 0) "Listo: se movieron $moved archivo(s)" else "No había archivos por mover",
                    Toast.LENGTH_SHORT
                ).show()
                render()
            }
        }.start()
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE),
                100
            )
        }
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun section(title: String) {
        content.addView(text(title, 13f, cSub, bold = true).apply {
            setPadding(px(12), px(20), px(12), px(8))
        })
    }

    private fun card(rows: List<View>): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = px(20).toFloat()
                setColor(cCard)
            }
            clipToOutline = true
        }
        rows.forEachIndexed { i, r ->
            if (i > 0) card.addView(View(this).apply {
                setBackgroundColor(cDivider)
            }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, (0.5f * dp).toInt())).apply {
                marginStart = px(18); marginEnd = px(18)
            })
            card.addView(r)
        }
        return card
    }

    private fun heroRow(ok: Boolean, title: String, summary: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(18), px(18), px(18), px(18))
        }
        val color = if (ok) cOk else cWarn
        row.addView(TextView(this).apply {
            text = if (ok) "✓" else "!"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(color)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor((color and 0x00FFFFFF) or 0x22000000)
            }
        }, LinearLayout.LayoutParams(px(44), px(44)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14), 0, 0, 0)
        }
        col.addView(text(title, 17f, cText, bold = true))
        col.addView(text(summary, 13f, cSub).apply { setPadding(0, px(3), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        return row
    }

    private fun baseRow(onClick: (() -> Unit)?): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = px(62)
        setPadding(px(18), px(14), px(16), px(14))
        if (onClick != null) {
            background = RippleDrawable(ColorStateList.valueOf(cDivider), null, ColorDrawable(0xFFFFFFFF.toInt()))
            setOnClickListener { onClick() }
        }
    }

    private fun row(title: String, summary: String, highlight: Boolean = false, onClick: () -> Unit): View {
        val r = baseRow(onClick)
        r.addView(titleSummary(title, summary, highlight), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        r.addView(text("›", 22f, cSub).apply {
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            setPadding(px(10), 0, 0, px(2))
        })
        return r
    }

    private fun switchRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val sw = Switch(this).apply {
            isChecked = checked
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = ColorStateList(states, intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()))
            trackTintList = ColorStateList(states, intArrayOf(cAccent, cTrackOff))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        val r = baseRow { sw.toggle() }
        r.addView(titleSummary(title, summary), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        r.addView(sw)
        return r
    }

    private fun titleSummary(title: String, summary: String, highlight: Boolean = false) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(text(title, 16f, cText))
        addView(text(summary, 13f, if (highlight) cAccent else cSub).apply { setPadding(0, px(3), 0, 0) })
    }

    private fun text(s: String, size: Float, c: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(c)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun px(v: Int) = (v * dp).toInt()
}
