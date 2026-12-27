package br.com.streamhub

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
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
    private val esportes = Sec("⚽ Esportes e Premium", rx("esporte|sport|espn|premiere|combate"))
    private val noticias = Sec("📰 Notícias 24h", rx("not[ií]cia|news"))
    private val filmes = Sec("🎬 Filmes e Entretenimento", rx("telecine|\\bhbo|warner|\\btnt\\b|megapix|universal|filme"))
    private val abertos = Sec("📺 Mais assistidos - TV Aberta", rx("globo(?!\\s*news)|record(?!\\s*news)|\\bsbt\\b|\\bband\\b(?!\\s*(news|sport))|redetv"))
    private val infantil = Sec("🧸 Infantil", rx("infantil|kids|cartoon|gloob|nick|disney"))
    private val jogo = rx("\\S\\s+(x|vs\\.?)\\s+\\S")
    private val preferidos = listOf("globo sp", "globo rj", "globo", "record sp", "record", "sbt", "band", "redetv").map { rx("^(br:?\\s*)?$it") }

    private const val CIANO = 0xFF22D3EE.toInt()
    private const val VERMELHO = 0xFFF43F5E.toInt()
    private const val SUAVE = 0xFFC7CBFF.toInt()

    private class Tela(val a: Activity, val modo: Int) : Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {
        private val corpo = LinearLayout(a)
        private val hora = SimpleDateFormat("HH:mm", Locale.US)
        private val jogos = LinkedHashMap<String, Pair<EpgNow, ArrayList<Item>>>()
        private var pintar = Runnable { }

        private fun d(v: Int) = Ui.dp(a, v.toFloat())
        private fun txt(s: String, sp: Float, bold: Boolean = false, cor: Int = Color.WHITE) =
            Ui.text(a, s, sp, bold, cor).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        private fun caixa(vertical: Boolean = true) = LinearLayout(a).apply { orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
        private fun selo(s: String, cor: Int) = txt(s, 9f, true).apply { setPadding(d(7), d(2), d(7), d(2)); background = Ui.rect(a, cor, 6f) }
        private fun logo(url: String) = ImageView(a).apply { scaleType = ImageView.ScaleType.FIT_CENTER; if (url.isNotEmpty()) load(url) { decoderFactory(coil.decode.SvgDecoder.Factory()) } }
        private fun lp(w: Int, h: Int, g: Int) = FrameLayout.LayoutParams(w, h, g).apply { setMargins(d(6), d(6), d(6), d(6)) }

        init {
            val raiz = caixa()
            raiz.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2428B8.toInt(), 0xFF151878.toInt(), 0xFF090B40.toInt()))
            raiz.setPadding(d(20), d(14), d(20), d(6))
            val topo = caixa(false)
            topo.gravity = Gravity.CENTER_VERTICAL
            topo.addView(ImageView(a).apply { setImageResource(R.drawable.logo_nav); adjustViewBounds = true }, LinearLayout.LayoutParams(Ui.WRAP, d(34)))
            val nomes = caixa()
            nomes.setPadding(d(12), 0, d(12), 0)
            nomes.addView(txt(listOf("AGORA NA TV", "⚽ JOGOS DE HOJE", "🌟 CANAIS PRINCIPAIS")[modo], 18f, true))
            nomes.addView(txt(listOf("O que está passando ao vivo agora",
                "Eventos esportivos • " + SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")).format(Date()),
                "Os canais mais assistidos")[modo], 10f, false, SUAVE))
            topo.addView(nomes)

            val filtros: List<Pair<String, Sec?>> = when (modo) {
                0 -> listOf("⚡ Todos" to null, "⚽ Esportes" to esportes, "🎬 Filmes" to filmes, "📰 Notícias" to noticias)
                1 -> emptyList()
                else -> listOf("⭐ Destaque" to null, "📺 TV Aberta" to abertos, "⚽ Esportes" to esportes, "🎬 Filmes" to filmes, "📰 Notícias" to noticias, "🧸 Infantil" to infantil)
            }
            val chips = caixa(false)
            chips.gravity = Gravity.END
            for ((nome, sec) in filtros) chips.addView(foco(txt(nome, 11f, true).apply { setPadding(d(11), d(7), d(11), d(7)) }, 20, null) { montar(sec) },
                LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = d(6) })
            topo.addView(HorizontalScrollView(a).apply { isFillViewport = true; addView(chips) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            raiz.addView(topo)

            corpo.orientation = LinearLayout.VERTICAL
            raiz.addView(ScrollView(a).apply { addView(corpo) }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
            raiz.addView(txt("Pressione [OK] para assistir  •  ▲ ▼ ◀ ▶ para navegar  •  [Voltar] Canais", 10f).apply { gravity = Gravity.CENTER })
            setContentView(raiz)
            if (modo == 1) montarJogos() else montar(null)
        }

        /** Escudo real do time; enquanto não chega (ou se não for achado), ficam as iniciais. */
        private fun escudo(nome: String, url: String): FrameLayout {
            val f = FrameLayout(a)
            if (url.isEmpty()) f.addView(txt(nome.take(2).uppercase(), 15f, true).apply { gravity = Gravity.CENTER; background = Ui.rect(a, 0x33FFFFFF, 22f) }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            else f.addView(logo(url), FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            return f
        }

        private fun limpar(t: String) = t.replace(rx("\\s*-\\s*ao vivo\\s*$"), "")
        private fun times(t: String) = limpar(t).substringAfter(":").trim().split(rx("\\s+(x|vs\\.?)\\s+"), 2)

        private fun confronto(nomes: List<String>, j: Jogo? = null): LinearLayout {
            val m = if (j == null) Placar.achar(nomes[0], nomes[1]) else null
            val meio = j?.placar ?: if (m != null && m.comecou) "${m.a.gols} x ${m.b.gols}" else "VS"
            val l = caixa(false)
            l.gravity = Gravity.CENTER_VERTICAL
            for ((i, n) in nomes.withIndex()) {
                if (i == 1) l.addView(txt(meio, 17f, true).apply { setPadding(d(4), 0, d(4), 0) })
                val t = caixa()
                t.gravity = Gravity.CENTER
                val url = if (i == 0) j?.escCasa ?: m?.a?.escudo else j?.escFora ?: m?.b?.escudo
                t.addView(escudo(n, url ?: ""), LinearLayout.LayoutParams(d(42), d(42)))
                t.addView(txt(n, 9f, true).apply { gravity = Gravity.CENTER })
                l.addView(t, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            }
            return l
        }

        private fun <T : View> foco(v: T, raio: Int, noFoco: (() -> Unit)?, ok: () -> Unit): T {
            fun estilo(f: Boolean) {
                v.background = Ui.rect(a, if (f) 0x40FFFFFF else 0x1FFFFFFF, raio.toFloat(), 0x33FFFFFF)
                // borda desenhada por dentro do cartão: não é cortada nas pontas
                v.foreground = if (f) GradientDrawable().apply { cornerRadius = d(raio).toFloat(); setStroke(d(3), CIANO) } else null
            }
            estilo(false)
            v.isFocusable = true
            v.isClickable = true
            v.setOnFocusChangeListener { _, f -> estilo(f); if (f) noFoco?.invoke() }
            v.setOnClickListener { ok() }
            return v
        }

        private fun linha(titulo: String): LinearLayout {
            corpo.addView(txt(titulo.uppercase(), 12f, true).apply { setPadding(0, d(10), 0, d(5)) })
            val l = caixa(false)
            corpo.addView(HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(l) })
            return l
        }

        private fun cartao(l: LinearLayout, w: Int, h: Int, area: FrameLayout, ok: () -> Unit) {
            area.clipToOutline = true
            l.addView(foco(area, 12, null, ok), LinearLayout.LayoutParams(d(w), d(h)).apply { rightMargin = d(10) })
        }

        private fun montar(so: Sec?) {
            corpo.removeAllViews()
            val canais = Session.catalog?.live ?: return
            val secs = if (so != null) listOf(so) else if (modo == 2) listOf(abertos, esportes, filmes, noticias) else listOf(esportes, noticias, filmes)
            for ((n, s) in secs.withIndex()) {
                var lista = canais.filter { !it.title.startsWith("24H", true) && (s.filtro.containsMatchIn(it.title) || s.filtro.containsMatchIn(it.group)) }
                val destaque = modo == 0 && n == 0
                if (s === abertos) lista = lista.sortedBy { x -> preferidos.indexOfFirst { it.containsMatchIn(x.title) }.let { if (it < 0) 99 else it } }
                if (destaque && so == null) lista = canais.filter { abertos.filtro.containsMatchIn(it.title) }
                    .sortedBy { x -> preferidos.indexOfFirst { it.containsMatchIn(x.title) }.let { if (it < 0) 99 else it } }.take(3) + lista
                if (lista.isEmpty()) continue
                val grande = destaque || modo == 2
                val l = linha(if (destaque && so == null) "⚽ Destaques ao vivo" else s.titulo)
                for (x in lista.take(12)) {
                    val area = FrameLayout(a)
                    val info = caixa()
                    val nome = txt("${Session.liveNumber(x.key)}  ${x.title}", 10f, true)
                    val prog = txt("Ao vivo", 12f, true)
                    val tempo = txt("", 9f, false, SUAVE)
                    val barra = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(CIANO) }
                    info.addView(nome); info.addView(prog); info.addView(barra, LinearLayout.LayoutParams(Ui.MATCH, d(6))); info.addView(tempo)
                    var foto: ImageView? = null
                    var marca: ImageView? = null
                    if (grande) {
                        val img = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                        foto = img
                        area.addView(img, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                        val lg = logo(x.poster)
                        marca = lg
                        area.addView(lg, FrameLayout.LayoutParams(Ui.MATCH, d(70), Gravity.TOP).apply { topMargin = d(12) })
                        info.setPadding(d(9), d(3), d(9), d(5))
                        info.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x66000000, 0xCC05072A.toInt()))
                        area.addView(info, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
                        area.addView(selo("AO VIVO", VERMELHO), lp(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.END))
                        if (modo == 2 && x.variants.size > 1) tempo.tag = x.variants.map { it.label }.distinct().take(3).joinToString(" | ")
                        tempo.text = tempo.tag as? String ?: ""
                        cartao(l, 220, 150, area) { tocar(x) }
                    } else {
                        val h = caixa(false)
                        h.gravity = Gravity.CENTER_VERTICAL
                        h.setPadding(d(9), 0, d(9), 0)
                        h.addView(logo(x.poster), LinearLayout.LayoutParams(d(48), d(40)))
                        info.setPadding(d(8), 0, 0, 0)
                        h.addView(info, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                        area.addView(h, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                        cartao(l, 230, 76, area) { tocar(x) }
                    }
                    guia(x) { lista2 ->
                        val agora = System.currentTimeMillis() / 1000
                        val p = lista2.firstOrNull { it.isNow(agora) } ?: return@guia
                        prog.text = p.title
                        tempo.text = "${horario(p)} • ${(p.end - agora) / 60} min restantes"
                        barra.progress = p.progress(agora)
                        val img = foto ?: return@guia
                        if (jogo.containsMatchIn(p.title)) Placar.carregar {
                            val nomes = times(p.title)
                            if (nomes.size == 2 && isShowing) {
                                marca?.visibility = View.GONE
                                area.addView(confronto(nomes), FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP).apply { topMargin = d(16) })
                            }
                        } else if (!esportes.filtro.containsMatchIn(x.title) && !noticias.filtro.containsMatchIn(x.title) && !rx("jornal|not[ií]cia").containsMatchIn(p.title)) {
                            val tipo = if (filmes.filtro.containsMatchIn(x.title)) K_MOVIE else K_SERIES
                            Tmdb.basic(a, Tmdb.clean(p.title).first.ifEmpty { p.title }, tipo, 1) { r ->
                                if (isShowing && r.backdrop.isNotEmpty()) {
                                    img.load(Img.tmdbBack(r.backdrop, "w780"))
                                    marca?.visibility = View.GONE
                                }
                            }
                        }
                    }
                }
            }
            if (corpo.childCount == 0) corpo.addView(txt("Nenhum canal encontrado.", 14f))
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

        private class Cartao(val liga: String, val nomes: List<String>, val api: Jogo?, val fase: Int, val inicio: Long, val quando: String, val canais: List<Item>)

        /** Futebol vem do football-data.org; os canais (e os outros esportes) vêm do guia de programação. */
        private fun montarJogos() {
            val canais = Session.catalog?.live?.filter { esportes.filtro.containsMatchIn(it.title) || esportes.filtro.containsMatchIn(it.group) }?.take(60) ?: return
            corpo.addView(txt("Carregando os jogos de hoje…", 14f))
            var aviso = ""
            pintar = Runnable {
                val focado = corpo.findFocus()?.tag
                corpo.removeAllViews()
                if (aviso.isNotEmpty()) corpo.addView(txt(aviso, 11f, false, SUAVE))
                val agora = System.currentTimeMillis() / 1000
                val usados = HashSet<String>()
                val todos = ArrayList<Cartao>()
                for (j in FutebolApi.jogos) {
                    val ch = ArrayList<Item>()
                    for ((chave, par) in jogos) {
                        val n = times(par.first.title)
                        if (n.size == 2 && FutebolApi.achar(n[0], n[1]) === j) { usados.add(chave); ch.addAll(par.second) }
                    }
                    val h = hora.format(Date(j.inicio * 1000))
                    todos.add(Cartao(j.liga, listOf(j.casa, j.fora), j, j.fase, j.inicio,
                        when (j.fase) { 0 -> "● AO VIVO"; 1 -> "$h • Hoje"; else -> "Encerrado" }, ch.distinct()))
                }
                for ((chave, par) in jogos) {
                    val (p, ch) = par
                    if (chave in usados || p.end <= agora) continue
                    val limpo = limpar(p.title)
                    val vivo = p.isNow(agora)
                    todos.add(Cartao(if (":" in limpo) limpo.substringBefore(":") else "Esporte", times(p.title), null,
                        if (vivo) 0 else 1, p.start, if (vivo) "● AO VIVO  •  ${horario(p)}" else horario(p), ch))
                }
                for ((fase, titulo) in listOf("🔥 Ao vivo agora", "⏱ Hoje mais tarde / próximos jogos", "✅ Encerrados / resultados").withIndex()) {
                    val itens = todos.filter { it.fase == fase && it.nomes.size == 2 }.sortedBy { it.inicio }
                    if (itens.isEmpty()) continue
                    val l = linha(titulo)
                    for (k in itens) {
                        val area = FrameLayout(a)
                        val c = caixa()
                        c.setPadding(d(10), d(7), d(10), d(7))
                        c.addView(txt(k.liga.uppercase(), 10f, true, SUAVE))
                        c.addView(confronto(k.nomes, k.api), LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
                        c.addView(txt(k.quando, 10f, true, if (k.fase == 0) VERMELHO else Color.WHITE))
                        c.addView(txt(if (k.canais.isEmpty()) "Escolher canal" else k.canais.take(2).joinToString(" / ") { it.title }, 9f, false, SUAVE))
                        area.addView(c, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                        area.tag = k.nomes.joinToString()
                        cartao(l, 230, 150, area) {
                            if (k.fase != 2) escolher(k.nomes.joinToString(" x "), k.canais.ifEmpty { canais.take(20) }, k.canais.isNotEmpty())
                        }
                        if (area.tag == focado) area.requestFocus()
                    }
                }
                if (todos.isEmpty()) corpo.addView(txt("Nenhum jogo encontrado hoje.", 14f))
            }
            fun repintar() { corpo.removeCallbacks(pintar); corpo.postDelayed(pintar, 500) }
            FutebolApi.carregar { erro ->
                if (erro) aviso = "Não foi possível consultar o football-data.org agora."
                repintar()
            }
            val dia = SimpleDateFormat("yyyyMMdd", Locale.US)
            for (x in canais) guia(x) { lista ->
                val agora = System.currentTimeMillis() / 1000
                var novo = false
                for (p in lista) {
                    if (p.end <= agora || p.title.startsWith("VT") || !jogo.containsMatchIn(p.title) || dia.format(Date(p.start * 1000)) != dia.format(Date())) continue
                    val ch = jogos.getOrPut(normTitle(p.title)) { p to ArrayList() }.second
                    if (x !in ch) { ch.add(x); novo = true }
                }
                if (novo) Placar.carregar { repintar() }
            }
        }

        private fun escolher(titulo: String, ch: List<Item>, doGuia: Boolean) {
            val dlg = Dialog(a)
            dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val box = caixa()
            box.setPadding(d(16), d(14), d(16), d(14))
            box.background = Ui.rect(a, 0xF2262B7A.toInt(), 16f, 0x55FFFFFF)
            box.addView(txt("⚽ ESCOLHER CANAL", 17f, true))
            box.addView(txt(titulo, 11f, false, SUAVE).apply { setPadding(0, 0, 0, d(6)) })
            val lista = caixa()
            for ((i, x) in ch.withIndex()) {
                val h = caixa(false)
                h.gravity = Gravity.CENTER_VERTICAL
                h.setPadding(d(12), d(8), d(12), d(8))
                val t = caixa()
                t.addView(txt(x.title, 13f, true))
                t.addView(txt(if (!doGuia) "Canal não confirmado pelo guia" else if (i == 0) "Principal" else "Alternativo", 9f, true, VERMELHO))
                h.addView(t, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                h.addView(logo(x.poster), LinearLayout.LayoutParams(d(60), d(34)))
                lista.addView(foco(h, 10, null) { dlg.dismiss(); tocar(x) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = d(6) })
            }
            box.addView(ScrollView(a).apply { addView(lista) }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
            box.addView(foco(txt("Voltar / Cancelar", 12f, true).apply { gravity = Gravity.CENTER; setPadding(0, d(9), 0, d(9)) }, 10, null) { dlg.dismiss() },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = d(10) })
            dlg.setContentView(box)
            dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dlg.show()
            dlg.window?.setLayout(d(400), d(360))
        }

        private fun tocar(x: Item) {
            ChannelBackup.pick(a, x)
            PlayerActivity.start(a, x.key, x.title, x.poster, x.url, K_LIVE, x.group)
        }
    }
}
