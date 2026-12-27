package br.com.streamhub

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import coil.load
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Telas "Agora na TV", "Jogos de Hoje" e "Canais Principais". */
object Telas {
    fun abrir(a: Activity, modo: Int) {
        if (Session.catalog != null) Tela(a, modo).show()
    }

    private class Sec(val titulo: String, val filtro: Regex)
    private fun rx(s: String) = Regex(s, RegexOption.IGNORE_CASE)

    private val esportes = Sec("⚽ Esportes", rx("esporte|sport|espn|premiere|combate"))
    private val noticias = Sec("📰 Notícias", rx("not[ií]cia|news|jornal"))
    private val filmes = Sec("🎬 Filmes e Séries", rx("filme|s[ée]rie|telecine|hbo|warner|\\btnt\\b|megapix|cine"))
    private val abertos = Sec("📺 Mais assistidos - TV Aberta", rx("globo(?!\\s*news)|record(?!\\s*news)|\\bsbt\\b|\\bband\\b(?!\\s*news)|redetv"))
    private val infantil = Sec("🧸 Infantil", rx("infantil|kids|cartoon|gloob|nick|disney"))
    private val jogo = rx("\\S\\s+(x|vs\\.?)\\s+\\S")

    private class Tela(val a: Activity, val modo: Int) : Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {
        private val corpo = LinearLayout(a)
        private val hora = SimpleDateFormat("HH:mm", Locale.US)
        private val jogos = LinkedHashMap<String, Pair<EpgNow, ArrayList<Item>>>()
        private var pintar = Runnable { }

        private fun d(v: Int) = Ui.dp(a, v.toFloat())
        private fun txt(s: String, sp: Float, bold: Boolean = false, cor: Int = Color.WHITE) =
            Ui.text(a, s, sp, bold, cor).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }

        init {
            val raiz = LinearLayout(a)
            raiz.orientation = LinearLayout.VERTICAL
            raiz.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF2226B0.toInt(), 0xFF0B0E55.toInt()))
            raiz.setPadding(d(24), d(14), d(24), d(8))
            val topo = LinearLayout(a)
            topo.gravity = Gravity.CENTER_VERTICAL
            topo.addView(ImageView(a).apply { setImageResource(R.drawable.logo_nav); adjustViewBounds = true }, LinearLayout.LayoutParams(Ui.WRAP, d(36)))
            val nomes = LinearLayout(a)
            nomes.orientation = LinearLayout.VERTICAL
            nomes.setPadding(d(14), 0, d(14), 0)
            nomes.addView(txt(listOf("AGORA NA TV", "⚽ JOGOS DE HOJE", "🌟 CANAIS PRINCIPAIS / FAMOSOS")[modo], 19f, true))
            nomes.addView(txt(listOf("O que está passando ao vivo agora em destaque",
                "Partidas e eventos esportivos • " + SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")).format(Date()),
                "Os canais mais assistidos, populares e de maior audiência")[modo], 11f, false, 0xFFC7CBFF.toInt()))
            topo.addView(nomes, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            raiz.addView(topo)

            val filtros: List<Pair<String, Sec?>> = when (modo) {
                0 -> listOf("⚡ Todos" to null, "⚽ Esportes" to esportes, "🎬 Filmes" to filmes, "📰 Notícias" to noticias)
                1 -> emptyList()
                else -> listOf("⭐ Em destaque" to null, "📺 TV Aberta" to abertos, "⚽ Esportes" to esportes, "🎬 Filmes & Séries" to filmes, "📰 Notícias" to noticias, "🧸 Infantil" to infantil)
            }
            val chips = LinearLayout(a)
            for ((nome, sec) in filtros) chips.addView(foco(txt(nome, 12f, true).apply { setPadding(d(14), d(7), d(14), d(7)) }, 20) { montar(sec) },
                LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = d(8); topMargin = d(8) })
            raiz.addView(HorizontalScrollView(a).apply { addView(chips) })

            corpo.orientation = LinearLayout.VERTICAL
            raiz.addView(ScrollView(a).apply { addView(corpo) }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
            raiz.addView(txt("Pressione [OK] para assistir  •  ▲ ▼ ◀ ▶ para navegar  •  [Voltar] Menu Principal", 11f).apply { gravity = Gravity.CENTER })
            setContentView(raiz)
            if (modo == 1) montarJogos() else montar(null)
        }

        private fun <T : View> foco(v: T, raio: Int, ok: () -> Unit): T {
            fun estilo(f: Boolean) { v.background = Ui.rect(a, 0x22FFFFFF, raio.toFloat(), if (f) 0xFF22D3EE.toInt() else 0x33FFFFFF) }
            estilo(false)
            v.isFocusable = true
            v.isClickable = true
            v.setOnFocusChangeListener { _, f -> estilo(f); v.scaleX = if (f) 1.04f else 1f; v.scaleY = v.scaleX }
            v.setOnClickListener { ok() }
            return v
        }

        private fun linha(titulo: String): LinearLayout {
            corpo.addView(txt(titulo.uppercase(), 13f, true).apply { setPadding(0, d(12), 0, d(6)) })
            val l = LinearLayout(a)
            l.setPadding(d(4), d(4), d(4), d(4))
            corpo.addView(HorizontalScrollView(a).apply { clipToPadding = false; addView(l) })
            return l
        }

        private fun cartao(l: LinearLayout, ok: () -> Unit): LinearLayout {
            val c = LinearLayout(a)
            c.orientation = LinearLayout.VERTICAL
            c.setPadding(d(10), d(8), d(10), d(8))
            l.addView(foco(c, 10, ok), LinearLayout.LayoutParams(d(190), Ui.WRAP).apply { rightMargin = d(10) })
            return c
        }

        private fun montar(so: Sec?) {
            corpo.removeAllViews()
            val canais = Session.catalog?.live ?: return
            val secs = if (so != null) listOf(so) else if (modo == 2) listOf(abertos, esportes, filmes, noticias) else listOf(esportes, noticias, filmes)
            for (s in secs) {
                val lista = canais.filter { s.filtro.containsMatchIn(it.title) || s.filtro.containsMatchIn(it.group) }.take(12)
                if (lista.isEmpty()) continue
                val l = linha(s.titulo)
                for (x in lista) {
                    val c = cartao(l) { tocar(x) }
                    c.addView(txt("${Session.liveNumber(x.key)}  ${x.title}", 11f, true))
                    c.addView(ImageView(a).apply { if (x.poster.isNotEmpty()) load(x.poster) }, LinearLayout.LayoutParams(Ui.MATCH, d(56)))
                    val prog = txt("Ao vivo", 12f, true)
                    val info = txt("", 10f, false, 0xFFC7CBFF.toInt())
                    val barra = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
                    c.addView(prog); c.addView(info); c.addView(barra, LinearLayout.LayoutParams(Ui.MATCH, d(6)))
                    guia(x) { lista2 ->
                        val agora = System.currentTimeMillis() / 1000
                        val p = lista2.firstOrNull { it.isNow(agora) } ?: return@guia
                        prog.text = p.title
                        info.text = "${horario(p)} • Ao vivo • ${p.progress(agora) / 10}%"
                        barra.progress = p.progress(agora)
                    }
                }
            }
            if (corpo.childCount == 0) corpo.addView(txt("Nenhum canal encontrado nesta categoria.", 14f))
        }

        private fun horario(p: EpgNow) = hora.format(Date(p.start * 1000)) + " - " + hora.format(Date(p.end * 1000))

        private fun guia(x: Item, fim: (List<EpgNow>) -> Unit) {
            val inf = Session.info ?: return
            if (inf.type != "xtream" && EpgCache.reserveUrl(a).isEmpty()) return
            val app = a.applicationContext
            EpgCache.exec.execute {
                val r = try {
                    val old = EpgCache.cached(app, inf, x, 4)
                    if (old == null || EpgCache.isStale(app, inf, x)) EpgCache.fetch(app, inf, x, 4) ?: old else old
                } catch (e: Exception) { null }
                if (r != null) Net.ui.post { if (isShowing) fim(r) }
            }
        }

        /** Os jogos vêm do guia: programas dos canais de esporte com "Time x Time" no título. */
        private fun montarJogos() {
            val canais = Session.catalog?.live?.filter { esportes.filtro.containsMatchIn(it.title) || esportes.filtro.containsMatchIn(it.group) }?.take(60) ?: return
            corpo.addView(txt("Procurando jogos no guia de programação…", 14f))
            pintar = Runnable {
                val focado = corpo.findFocus()?.tag
                corpo.removeAllViews()
                val agora = System.currentTimeMillis() / 1000
                val (vivo, depois) = jogos.entries.sortedBy { it.value.first.start }.partition { it.value.first.isNow(agora) }
                for ((titulo, itens) in listOf("🔥 Ao vivo agora" to vivo, "⏱ Hoje mais tarde / próximos jogos" to depois)) {
                    if (itens.isEmpty()) continue
                    val l = linha(titulo)
                    for ((nome, par) in itens) {
                        val (p, ch) = par
                        val c = cartao(l) { escolher(nome, ch) }
                        val card = c
                        card.tag = nome
                        c.addView(txt(p.title, 13f, true).apply { maxLines = 3 })
                        c.addView(txt(if (p.isNow(agora)) "● AO VIVO" else horario(p), 11f, true, if (p.isNow(agora)) 0xFFFF5A6E.toInt() else Color.WHITE))
                        c.addView(txt("🖵 " + ch.take(2).joinToString(" / ") { it.title }, 10f))
                        if (nome == focado) card.requestFocus()
                    }
                }
            }
            val hoje = SimpleDateFormat("yyyyMMdd", Locale.US)
            for (x in canais) guia(x) { lista ->
                val agora = System.currentTimeMillis() / 1000
                for (p in lista) {
                    if (p.end <= agora || !jogo.containsMatchIn(p.title) || hoje.format(Date(p.start * 1000)) != hoje.format(Date())) continue
                    val ch = jogos.getOrPut(normTitle(p.title)) { p to ArrayList() }.second
                    if (x !in ch) ch.add(x)
                }
                if (jogos.isNotEmpty()) { corpo.removeCallbacks(pintar); corpo.postDelayed(pintar, 600) }
            }
            corpo.postDelayed({ if (jogos.isEmpty()) (corpo.getChildAt(0) as? TextView)?.text = "Nenhum jogo encontrado no guia de hoje." }, 20000)
        }

        private fun escolher(nome: String, ch: List<Item>) {
            val titulo = jogos[nome]?.first?.title ?: ""
            Ui.glassMenu(a, "⚽ Escolher canal", "Selecione o canal para assistir $titulo", ch.map { x -> x.title to { tocar(x) } })
        }

        private fun tocar(x: Item) {
            ChannelBackup.pick(a, x)
            PlayerActivity.start(a, x.key, x.title, x.poster, x.url, K_LIVE, x.group, true)
        }
    }
}
