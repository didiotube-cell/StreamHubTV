package br.com.streamhub

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import coil.load

object Ui {
    const val BG = 0xFF141414.toInt()
    const val ACC = 0xFFE31B23.toInt()
    const val DIM = 0xFFA0A0B0.toInt()
    const val CARD = 0xFF222226.toInt()
    const val LEFT = 76f   // largura da barra lateral (dp)

    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun dp(c: Context, v: Float): Int = (v * c.resources.displayMetrics.density).toInt()

    fun rect(c: Context, color: Int, radius: Float, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(c, radius).toFloat()
            if (stroke != 0) setStroke(dp(c, 3f), stroke)
        }

    fun text(c: Context, s: String, sp: Float, bold: Boolean, color: Int): TextView = TextView(c).apply {
        text = s
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    fun btn(c: Context, label: String, onClick: () -> Unit): TextView = TextView(c).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(c, 16f), dp(c, 10f), dp(c, 16f), dp(c, 10f))
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rect(c, ACC, 10f))
            addState(intArrayOf(android.R.attr.state_pressed), rect(c, ACC, 10f))
            addState(intArrayOf(), rect(c, 0x33FFFFFF, 10f))
        }
        setOnClickListener { onClick() }
    }

    fun edit(c: Context, hint: String): EditText = EditText(c).apply {
        this.hint = hint
        setHintTextColor(0xFF70707C.toInt())
        setTextColor(Color.WHITE)
        textSize = 16f
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        setPadding(dp(c, 14f), dp(c, 12f), dp(c, 14f), dp(c, 12f))
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rect(c, 0x33FFFFFF, 10f, ACC))
            addState(intArrayOf(), rect(c, 0x22FFFFFF, 10f))
        }
    }

    /** Botão grande do destaque (Assistir / Mais informações). */
    fun heroBtn(c: Context, label: String, primary: Boolean, onClick: () -> Unit): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 17f
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        t.setPadding(dp(c, 26f), dp(c, 12f), dp(c, 26f), dp(c, 12f))
        t.isFocusable = true
        t.isClickable = true
        fun style(f: Boolean) {
            val white = f || primary
            t.background = rect(c, if (white) 0xFFFFFFFF.toInt() else 0x99555555.toInt(), 6f, if (f) ACC else 0)
            t.setTextColor(if (white) Color.BLACK else Color.WHITE)
        }
        style(false)
        t.setOnFocusChangeListener { v, f ->
            style(f)
            v.animate().scaleX(if (f) 1.05f else 1f).scaleY(if (f) 1.05f else 1f).setDuration(120).start()
        }
        t.setOnClickListener { onClick() }
        return t
    }

    /** Aba do menu superior. */
    fun navTab(c: Context, label: String, onClick: () -> Unit): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 17f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(0xFFB3B3B3.toInt())
        t.gravity = Gravity.CENTER
        t.setPadding(dp(c, 14f), dp(c, 8f), dp(c, 14f), dp(c, 8f))
        t.isFocusable = true
        t.isClickable = true
        t.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rect(c, 0x40FFFFFF, 8f))
            addState(intArrayOf(), rect(c, 0x00000000, 8f))
        }
        t.setOnClickListener { onClick() }
        return t
    }

    /** Botão redondo só com ícone (barra lateral e tela do filme). */
    fun iconBtn(c: Context, res: Int, idle: Int, onClick: () -> Unit): ImageView {
        val iv = ImageView(c)
        iv.setImageResource(res)
        val p = dp(c, 11f)
        iv.setPadding(p, p, p, p)
        iv.setColorFilter(Color.WHITE)
        iv.isFocusable = true
        iv.isClickable = true
        iv.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) })
            addState(intArrayOf(), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(idle) })
        }
        iv.setOnFocusChangeListener { v, f ->
            (v as ImageView).setColorFilter(if (f) Color.BLACK else Color.WHITE)
            v.animate().scaleX(if (f) 1.08f else 1f).scaleY(if (f) 1.08f else 1f).setDuration(100).start()
        }
        iv.setOnClickListener { onClick() }
        return iv
    }

    private fun pillShape(c: Context, fill: Int, stroke: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(c, 30f).toFloat()
        if (stroke != 0) setStroke(dp(c, 2f), stroke)
    }

    fun pillSel(c: Context, t: TextView, sel: Boolean) {
        t.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), pillShape(c, Color.WHITE, 0))
            addState(intArrayOf(), pillShape(c, Color.TRANSPARENT, if (sel) Color.WHITE else 0))
        }
    }

    /** Aba em forma de pílula (Episódios, Você também pode gostar, Extras). */
    fun pill(c: Context, label: String, onClick: () -> Unit): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 16f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(c, 18f), dp(c, 9f), dp(c, 18f), dp(c, 9f))
        t.isFocusable = true
        t.isClickable = true
        pillSel(c, t, false)
        t.setOnFocusChangeListener { v, f -> (v as TextView).setTextColor(if (f) Color.BLACK else Color.WHITE) }
        t.setOnClickListener { onClick() }
        return t
    }

    class AvatarDef(val label: String, val color: Int, val dark: Boolean = false)

    val AVATARS = listOf(
        AvatarDef("XT", 0xFF1E88E5.toInt()), AvatarDef("P2P", 0xFF8E24AA.toInt()),
        AvatarDef("M3U", 0xFF43A047.toInt()), AvatarDef("TV", 0xFFE53935.toInt()),
        AvatarDef("★", 0xFFFB8C00.toInt()), AvatarDef("♥", 0xFFD81B60.toInt()),
        AvatarDef("▶", 0xFF00ACC1.toInt()), AvatarDef("☺", 0xFFFDD835.toInt(), true)
    )

    /** Ícone quadrado de perfil (letras/símbolo sobre uma cor). */
    fun avatar(c: Context, idx: Int, sizeDp: Float): TextView {
        val a = AVATARS[idx.coerceIn(0, AVATARS.size - 1)]
        val t = TextView(c)
        t.text = a.label
        t.gravity = Gravity.CENTER
        t.typeface = Typeface.DEFAULT_BOLD
        t.textSize = sizeDp * 0.27f
        t.setTextColor(if (a.dark) Color.BLACK else Color.WHITE)
        t.background = rect(c, a.color, 10f)
        return t
    }

    /** Ícone de perfil com suporte a imagem por URL ou ícone padrão. */
    fun avatarBox(c: Context, idx: Int, avatarUrl: String, sizeDp: Float): FrameLayout {
        val box = FrameLayout(c)
        val a = AVATARS[idx.coerceIn(0, AVATARS.size - 1)]
        box.background = rect(c, a.color, 12f)
        val tv = avatar(c, idx, sizeDp)
        box.addView(tv, FrameLayout.LayoutParams(MATCH, MATCH))
        if (avatarUrl.trim().isNotEmpty()) {
            val iv = ImageView(c)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.clipToOutline = true
            iv.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(c, 12f).toFloat())
                }
            }
            iv.load(avatarUrl.trim()) {
                crossfade(false)
                listener(
                    onSuccess = { _, _ -> tv.visibility = View.GONE },
                    onError = { _, _ -> tv.visibility = View.VISIBLE }
                )
            }
            box.addView(iv, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        return box
    }

    /** Barra de progresso vermelha (episódios e "Continuar assistindo"). */
    fun progressBar(c: Context): ProgressBar {
        val pb = ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal)
        pb.max = 1000
        val bgD = GradientDrawable().apply { setColor(0x80FFFFFF.toInt()) }
        val fgD = ClipDrawable(GradientDrawable().apply { setColor(ACC) }, Gravity.START, ClipDrawable.HORIZONTAL)
        val ld = LayerDrawable(arrayOf<Drawable>(bgD, fgD))
        ld.setId(0, android.R.id.background)
        ld.setId(1, android.R.id.progress)
        pb.progressDrawable = ld
        return pb
    }

    /** Cada tipo de título ganha uma fonte diferente (ação, terror, comédia, drama...). */
    fun titleStyle(tv: TextView, group: String, title: String, kind: Int) {
        val g = group.lowercase()
        var tf: Typeface
        var upper = false
        var spacing = 0f
        when {
            g.contains("terror") || g.contains("horror") || g.contains("suspense") -> {
                tf = Typeface.create("serif", Typeface.BOLD); upper = true; spacing = 0.08f
            }
            g.contains("ação") || g.contains("acao") || g.contains("action") || g.contains("aventura") || g.contains("crime") -> {
                tf = Typeface.create("sans-serif-condensed", Typeface.BOLD); upper = true; spacing = 0.02f
            }
            g.contains("comédia") || g.contains("comedia") || g.contains("comedy") || g.contains("infantil") ||
                g.contains("anima") || g.contains("desenho") || g.contains("kids") -> {
                tf = Typeface.create("casual", Typeface.BOLD)
            }
            g.contains("romance") || g.contains("drama") || g.contains("novela") -> {
                tf = Typeface.create("serif", Typeface.BOLD_ITALIC)
            }
            g.contains("ficção") || g.contains("ficcao") || g.contains("sci") || g.contains("fantasia") -> {
                tf = Typeface.create("monospace", Typeface.BOLD); upper = true; spacing = 0.1f
            }
            g.contains("document") -> {
                tf = Typeface.create("sans-serif-light", Typeface.NORMAL); upper = true; spacing = 0.1f
            }
            g.contains("esporte") || g.contains("sport") -> {
                tf = Typeface.create("sans-serif-black", Typeface.NORMAL); upper = true
            }
            else -> {
                val h = (title.hashCode() and 0x7fffffff) % 4
                tf = when (h) {
                    0 -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
                    1 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
                    2 -> Typeface.create("serif", Typeface.BOLD)
                    else -> Typeface.DEFAULT_BOLD
                }
                upper = kind == K_SERIES || h < 2
            }
        }
        tv.typeface = tf
        tv.letterSpacing = spacing
        tv.text = if (upper) title.uppercase() else title
    }

    fun fmtTime(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, sec) else String.format("%d:%02d", m, sec)
    }
}

/** Barra lateral de ícones (Buscar, Início, Canais, Filmes, Séries, Minha lista, Configurações). */
class Sidebar(
    private val c: Context,
    private var sel: Int,
    onPick: (Int) -> Unit,
    onFocusPick: ((Int) -> Unit)?,
    onSettings: () -> Unit
) {
    val view = LinearLayout(c)
    private val icons = arrayOfNulls<ImageView>(7)

    init {
        view.orientation = LinearLayout.VERTICAL
        view.gravity = Gravity.CENTER
        val res = intArrayOf(R.drawable.si_home, R.drawable.si_tv, R.drawable.si_movie, R.drawable.si_series,
            R.drawable.si_list, R.drawable.si_search, R.drawable.si_settings)
        // Ordem visual: Buscar (5), Início (0), Canais (1), Filmes (2), Séries (3), Minha lista (4), Configurações (6)
        for (i in intArrayOf(5, 0, 1, 2, 3, 4, 6)) {
            val iv = Ui.iconBtn(c, res[i], 0) { if (i == 6) onSettings() else onPick(i) }
            iv.setOnFocusChangeListener { v, f ->
                (v as ImageView).setColorFilter(if (f) Color.BLACK else if (i == sel) Color.WHITE else 0xFF8C8C8C.toInt())
                v.animate().scaleX(if (f) 1.08f else 1f).scaleY(if (f) 1.08f else 1f).setDuration(100).start()
                if (f && i != 6) onFocusPick?.invoke(i)
            }
            icons[i] = iv
            val lp = LinearLayout.LayoutParams(Ui.dp(c, 46f), Ui.dp(c, 46f))
            lp.topMargin = Ui.dp(c, 9f)
            lp.bottomMargin = Ui.dp(c, 9f)
            view.addView(iv, lp)
            tint(i, false)
        }
    }

    private fun tint(i: Int, focused: Boolean) {
        icons[i]?.setColorFilter(if (focused) Color.BLACK else if (i == sel) Color.WHITE else 0xFF8C8C8C.toInt())
    }

    fun select(i: Int) {
        sel = i
        for (k in 0 until 7) tint(k, icons[k]?.isFocused == true)
    }
}
