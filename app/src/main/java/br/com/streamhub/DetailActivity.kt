package br.com.streamhub

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load

class DetailActivity : Activity() {

    private var item: Item? = null
    private var info: ListInfo? = null
    private lateinit var bg: ImageView
    private lateinit var trailerBox: FrameLayout
    private var web: WebView? = null
    private var trailerId = ""
    private var trailerStarted = false
    private lateinit var plotTv: TextView
    private lateinit var moreTv: TextView
    private lateinit var genreTv: TextView
    private lateinit var chips: LinearLayout
    private lateinit var playBtn: TextView
    private lateinit var heart: ImageView
    private lateinit var tabsRow: LinearLayout
    private lateinit var lower: LinearLayout
    private val pills = ArrayList<TextView>()
    private var tabNames = ArrayList<String>()
    private var curTab = 0
    private var curSeason = -1
    private var sd: SeriesData? = null
    private var fullPlot = ""
    private var seasonsChipAdded = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val inf = Session.info
        val x = Session.catalog?.byKey?.get(intent.getStringExtra("key") ?: "")
        if (x == null || inf == null) { finish(); return }
        item = x
        info = inf
        val dm = resources.displayMetrics

        val root = FrameLayout(this)
        root.setBackgroundColor(Ui.BG)
        bg = ImageView(this)
        bg.scaleType = ImageView.ScaleType.CENTER_CROP
        loadBg(Loader.hdUrl(x.backdrop, true).ifEmpty { Loader.hdUrl(x.poster, true) })
        root.addView(bg, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        trailerBox = FrameLayout(this)
        trailerBox.alpha = 0f
        trailerBox.isFocusable = false
        trailerBox.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        root.addView(trailerBox, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val left = View(this)
        left.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xF2141414.toInt(), 0xAA141414.toInt(), 0x00141414))
        root.addView(left, FrameLayout.LayoutParams((dm.widthPixels * 0.75f).toInt(), Ui.MATCH, Gravity.START))
        val bottom = View(this)
        bottom.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00141414, 0xFF141414.toInt()))
        root.addView(bottom, FrameLayout.LayoutParams(Ui.MATCH, (dm.heightPixels * 0.5f).toInt(), Gravity.BOTTOM))

        val sc = ScrollView(this)
        sc.isVerticalScrollBarEnabled = false
        sc.clipChildren = false
        sc.isFocusable = false
        sc.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.clipChildren = false
        col.setPadding(Ui.dp(this, Ui.LEFT + 20f), (dm.heightPixels * 0.14f).toInt(), Ui.dp(this, 24f), Ui.dp(this, 40f))
        sc.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        root.addView(sc, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val title = Ui.text(this, x.title, 36f, true, Color.WHITE)
        title.maxLines = 2
        Ui.titleStyle(title, x.group, x.title, x.kind)
        box.addView(title)

        chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.gravity = Gravity.CENTER_VERTICAL
        chips.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 8f))
        if (x.rating.isNotEmpty() && x.rating != "0" && x.rating != "null") addChip(x.rating, true)
        addChip(when (x.kind) { K_LIVE -> "Canal ao vivo"; K_MOVIE -> "Filme"; else -> "Série" }, false)
        box.addView(chips)

        plotTv = Ui.text(this, x.plot, 15f, false, 0xFFE5E5E5.toInt())
        plotTv.maxLines = 3
        box.addView(plotTv)
        moreTv = Ui.text(this, "Mais", 14f, true, Color.WHITE)
        moreTv.setPadding(0, Ui.dp(this, 4f), 0, Ui.dp(this, 4f))
        moreTv.isFocusable = true
        moreTv.isClickable = true
        moreTv.setOnFocusChangeListener { v, f -> (v as TextView).setTextColor(if (f) Ui.ACC else Color.WHITE) }
        moreTv.setOnClickListener {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(x.title).setMessage(fullPlot.ifEmpty { plotTv.text.toString() })
                .setPositiveButton("Fechar", null).show()
        }
        moreTv.visibility = View.GONE
        box.addView(moreTv)
        genreTv = Ui.text(this, x.group, 14f, false, Ui.DIM)
        genreTv.setPadding(0, Ui.dp(this, 4f), 0, Ui.dp(this, 10f))
        box.addView(genreTv)

        val btns = LinearLayout(this)
        btns.orientation = LinearLayout.HORIZONTAL
        btns.gravity = Gravity.CENTER_VERTICAL
        btns.clipChildren = false
        playBtn = Ui.heroBtn(this, "▶  Assistir", true) { playMain() }
        playBtn.id = View.generateViewId()
        if (!x.direct) playBtn.text = "Carregando…"
        btns.addView(playBtn)
        val ck = Ui.iconBtn(this, R.drawable.si_check, 0x33FFFFFF) { markWatched() }
        btns.addView(ck, iconLp())
        heart = Ui.iconBtn(this, R.drawable.si_heart, 0x33FFFFFF) { toggleFav() }
        heart.setOnFocusChangeListener { v, f ->
            val fav = Store.isFav(this, x.key)
            (v as ImageView).setColorFilter(if (f) Color.BLACK else if (fav) Ui.ACC else Color.WHITE)
        }
        btns.addView(heart, iconLp())
        btns.addView(Ui.iconBtn(this, R.drawable.si_trailer, 0x33FFFFFF) { openTrailer() }, iconLp())
        box.addView(btns)
        col.addView(box, LinearLayout.LayoutParams((dm.widthPixels * 0.56f).toInt(), Ui.WRAP))

        // abas
        tabNames = ArrayList()
        if (x.kind == K_SERIES && !x.direct) tabNames.add("Episódios")
        tabNames.add("Você também pode gostar")
        if (x.kind != K_LIVE) tabNames.add("Extras")
        tabsRow = LinearLayout(this)
        tabsRow.id = View.generateViewId()
        tabsRow.orientation = LinearLayout.HORIZONTAL
        tabsRow.setPadding(0, Ui.dp(this, 22f), 0, Ui.dp(this, 10f))
        for ((i, n) in tabNames.withIndex()) {
            val p = Ui.pill(this, n) { showTab(i) }
            p.id = View.generateViewId()
            p.nextFocusUpId = playBtn.id
            p.setOnFocusChangeListener { v, f ->
                (v as TextView).setTextColor(if (f) Color.BLACK else Color.WHITE)
                if (f && curTab != i) showTab(i)
            }
            pills.add(p)
            tabsRow.addView(p, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(this@DetailActivity, 10f) })
        }
        col.addView(tabsRow)
        lower = LinearLayout(this)
        lower.orientation = LinearLayout.VERTICAL
        lower.clipChildren = false
        col.addView(lower, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val sb = Sidebar(this, -1, { i -> Session.pendingTab = i; finish() }, null, { Session.pendingTab = -2; finish() })
        sb.view.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xCC000000.toInt(), 0x00000000))
        root.addView(sb.view, FrameLayout.LayoutParams(Ui.dp(this, Ui.LEFT), Ui.MATCH, Gravity.START))
        setContentView(root)

        showTab(0)
        refreshButtons()
        plotChanged()
        playBtn.post { playBtn.requestFocus() }
        loadExtras(x, inf)
    }

    private fun iconLp() = LinearLayout.LayoutParams(Ui.dp(this, 48f), Ui.dp(this, 48f)).apply { leftMargin = Ui.dp(this@DetailActivity, 12f) }

    private fun addChip(t: String, boxed: Boolean) {
        val tv = Ui.text(this, t, 13f, true, Color.WHITE)
        if (boxed) {
            tv.setPadding(Ui.dp(this, 7f), Ui.dp(this, 2f), Ui.dp(this, 7f), Ui.dp(this, 2f))
            tv.background = Ui.rect(this, Color.TRANSPARENT, 3f, 0xFFB3B3B3.toInt())
        }
        chips.addView(tv, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(this@DetailActivity, 12f) })
    }

    private fun loadBg(url: String) {
        val hd = Loader.hdUrl(url, true)
        if (hd.isNotEmpty()) {
            bg.load(hd) {
                crossfade(true)
                allowHardware(false)
            }
        }
    }

    private fun plotChanged() {
        moreTv.visibility = if (plotTv.text.length > 140) View.VISIBLE else View.GONE
    }

    // ---------- dados extras ----------
    private fun loadExtras(x: Item, inf: ListInfo) {
        if (inf.type != "xtream") return
        Net.bg.execute {
            try {
                when {
                    x.kind == K_MOVIE -> {
                        val e = Loader.vodInfo(inf, x)
                        Net.ui.post { applyExtra(e) }
                    }
                    x.kind == K_LIVE -> {
                        val e = Loader.epg(inf, x)
                        Net.ui.post {
                            if (e.isNotEmpty()) {
                                plotTv.text = "Agora:  " + e[0] + (if (e.size > 1) "

Depois:  " + e.drop(1).joinToString("
") else "")
                                plotTv.maxLines = 6
                                plotChanged()
                            }
                        }
                    }
                    !x.direct -> {
                        val s = Loader.seriesInfo(inf, x)
                        Net.ui.post { applySeries(s) }
                    }
                }
            } catch (e: Exception) {
                if (!x.direct) Net.ui.post { playBtn.text = "Indisponível" }
            }
        }
    }

    private fun applyExtra(e: Extra) {
        if (e.plot.isNotEmpty()) { fullPlot = e.plot; plotTv.text = e.plot; plotChanged() }
        if (e.backdrop.isNotEmpty()) loadBg(e.backdrop)
        if (e.meta.isNotEmpty()) genreTv.text = e.meta
        trailerId = e.trailer
        maybeTrailer()
        if (tabNames.getOrNull(curTab) == "Extras") showTab(curTab)
    }

    private fun applySeries(s: SeriesData) {
        sd = s
        if (s.plot.isNotEmpty()) { fullPlot = s.plot; plotTv.text = s.plot; plotChanged() }
        if (s.backdrop.isNotEmpty()) loadBg(s.backdrop)
        if (s.seasons.isNotEmpty() && !seasonsChipAdded) {
            seasonsChipAdded = true
            addChip(s.seasons.size.toString() + (if (s.seasons.size == 1) " temporada" else " temporadas"), false)
        }
        trailerId = s.trailer
        val ep = nextEp(s)
        if (ep != null) {
            val cont = Store.getPos(this, ep.key) > 10_000
            playBtn.text = "▶  " + (if (cont) "Continuar" else "Assistir") + " T" + ep.season + " Ep. " + ep.num
        } else playBtn.text = "Sem episódios"
        maybeTrailer()
        if (tabNames.getOrNull(curTab) == "Episódios" || tabNames.getOrNull(curTab) == "Extras") showTab(curTab)
    }

    private fun nextEp(s: SeriesData): Episode? {
        // Garante ordem crescente por número de temporada e número de episódio
        val all = s.seasons.toSortedMap().values.flatten()
        if (all.isEmpty()) return null
        for (h in Store.history(this)) {
            val e = all.firstOrNull { it.key == h.key }
            if (e != null) return e
        }
        return all[0]
    }

    // ---------- ações ----------
    private fun playMain() {
        val x = item ?: return
        if (x.direct) {
            PlayerActivity.start(this, x.key, x.title, x.poster, x.url, x.kind)
        } else {
            val s = sd ?: return
            val e = nextEp(s) ?: return
            playEpisode(e)
        }
    }

    private fun playEpisode(e: Episode) {
        val x = item ?: return
        // Ordena todas as temporadas em sequência exata: T1 E1, T1 E2... T2 E1...
        Session.queue = sd?.seasons?.toSortedMap()?.values?.flatten() ?: emptyList()
        Session.queueTitle = x.title
        Session.queuePoster = x.poster
        PlayerActivity.start(this, e.key, x.title + " – T" + e.season + " E" + e.num, e.poster.ifEmpty { x.poster }, e.url, K_SERIES)
    }

    private fun toggleFav() {
        val x = item ?: return
        Store.toggleFav(this, x.key)
        refreshButtons()
    }

    private fun markWatched() {
        val x = item ?: return
        Store.removeHist(this, x.key)
        sd?.seasons?.values?.flatten()?.forEach { Store.removeHist(this, it.key) }
        Session.dirty = true
        Toast.makeText(this, "Marcado como assistido", Toast.LENGTH_SHORT).show()
        refreshButtons()
    }

    private fun refreshButtons() {
        val x = item ?: return
        heart.setColorFilter(if (heart.isFocused) Color.BLACK else if (Store.isFav(this, x.key)) Ui.ACC else Color.WHITE)
        if (x.direct) {
            val pos = Store.getPos(this, x.key)
            playBtn.text = if (x.kind != K_LIVE && pos > 10_000) "▶  Continuar (" + Ui.fmtTime(pos) + ")" else "▶  Assistir"
        } else {
            val s = sd
            if (s != null) applySeriesLabel(s)
        }
    }

    private fun applySeriesLabel(s: SeriesData) {
        val ep = nextEp(s) ?: return
        val cont = Store.getPos(this, ep.key) > 10_000
        playBtn.text = "▶  " + (if (cont) "Continuar" else "Assistir") + " T" + ep.season + " Ep. " + ep.num
    }

    private fun openTrailer() {
        if (trailerId.isEmpty()) {
            Toast.makeText(this, "Este título não tem trailer na lista.", Toast.LENGTH_LONG).show()
            return
        }
        stopTrailer()
        TrailerActivity.start(this, trailerId, item?.title ?: "")
    }

    // ---------- abas ----------
    private fun showTab(i: Int) {
        val x = item ?: return
        curTab = i
        for ((k, p) in pills.withIndex()) Ui.pillSel(this, p, k == i)
        lower.removeAllViews()
        when (tabNames.getOrNull(i)) {
            "Episódios" -> showEpisodes()
            "Extras" -> {
                if (trailerId.isNotEmpty()) {
                    lower.addView(Ui.btn(this, "▶  Assistir trailer em tela cheia") { openTrailer() },
                        LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.dp(this@DetailActivity, 8f) })
                } else {
                    val why = if (info?.type == "xtream") "Este título não tem trailer na lista." else "Listas M3U não trazem trailer."
                    lower.addView(Ui.text(this, why, 15f, false, Ui.DIM))
                }
            }
            else -> {
                val cat = Session.catalog ?: return
                var sim = cat.all(x.kind).filter { it.group == x.group && it.key != x.key }.take(40)
                if (sim.isEmpty()) sim = cat.all(x.kind).filter { it.key != x.key }.take(40)
                lower.addView(cardsRow(sim.map { Card(it.title, it.poster, it.kind, it, backdrop = it.backdrop) }, x.kind == K_LIVE) { c ->
                    val d = c.data
                    if (d is Item) startActivity(Intent(this, DetailActivity::class.java).putExtra("key", d.key))
                })
            }
        }
    }

    private fun cardsRow(cards: List<Card>, wide: Boolean, big: Boolean = false, upTargetId: Int = View.NO_ID, click: (Card) -> Unit): View {
        val rv = RecyclerView(this)
        rv.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rv.clipChildren = false
        rv.clipToPadding = false
        rv.itemAnimator = null
        rv.isFocusable = false
        rv.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (upTargetId != View.NO_ID) {
            rv.nextFocusUpId = upTargetId
        }
        rv.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 8f))
        rv.adapter = CardAdapter(cards, wide, click, null, big)
        rv.layoutParams = LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, if (big) 150f else if (wide) 130f else 210f))
        return rv
    }

    private fun showEpisodes() {
        val s = sd
        if (s == null) {
            lower.addView(Ui.text(this, "Carregando episódios…", 15f, false, Ui.DIM))
            return
        }
        if (s.seasons.isEmpty()) {
            lower.addView(Ui.text(this, "Nenhum episódio encontrado.", 15f, false, Ui.DIM))
            return
        }
        val sortedSeasons = s.seasons.toSortedMap()
        if (curSeason !in sortedSeasons.keys) curSeason = sortedSeasons.keys.first()
        val hs = HorizontalScrollView(this)
        hs.id = View.generateViewId()
        hs.isHorizontalScrollBarEnabled = false
        hs.isFocusable = false
        val srow = LinearLayout(this)
        srow.orientation = LinearLayout.HORIZONTAL
        hs.addView(srow)
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        val seasonPills = ArrayList<TextView>()

        fun fill() {
            holder.removeAllViews()
            val eps = sortedSeasons[curSeason] ?: emptyList()
            val hist = Store.history(this).associateBy { it.key }
            val cards = eps.map {
                val h = hist[it.key]
                val pr = if (h != null && h.dur > 0) (h.pos.toFloat() / h.dur.toFloat()).coerceIn(0f, 1f) else 0f
                val fallbackImg = Loader.hdUrl(s.backdrop, true).ifEmpty { Loader.hdUrl(item?.backdrop ?: "", true) }.ifEmpty { item?.poster ?: "" }
                Card("E" + it.num + " · " + it.title, it.poster.ifEmpty { fallbackImg },
                    K_SERIES, it, progress = pr, watched = Store.isWatched(this, it.key), backdrop = fallbackImg)
            }
            val firstSeasonPillId = seasonPills.firstOrNull()?.id ?: tabsRow.id
            holder.addView(cardsRow(cards, true, true, firstSeasonPillId) { c -> (c.data as? Episode)?.let { playEpisode(it) } })
            for ((k, p) in seasonPills.withIndex()) Ui.pillSel(this, p, sortedSeasons.keys.elementAt(k) == curSeason)
        }

        val epTabPillId = pills.firstOrNull()?.id ?: playBtn.id
        for (n in sortedSeasons.keys) {
            val p = Ui.pill(this, "Temporada $n") { curSeason = n; fill() }
            p.id = View.generateViewId()
            p.nextFocusUpId = epTabPillId
            seasonPills.add(p)
            srow.addView(p, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(this@DetailActivity, 8f) })
        }
        lower.addView(hs)
        lower.addView(holder)
        fill()
    }

    // ---------- trailer instantâneo no fundo ----------
    private fun maybeTrailer() {
        if (Store.trailerMode(this) == 0 || trailerId.isEmpty() || trailerStarted) return
        trailerStarted = true
        // Inicia instantaneamente assim que os dados do título chegam
        startTrailer()
    }

    inner class Bridge {
        @JavascriptInterface
        fun ok() {
            Net.ui.post { trailerBox.animate().alpha(1f).setDuration(350).start() }
        }

        @JavascriptInterface
        fun fail() {
            Net.ui.post { stopTrailer() }
        }
    }

    private fun startTrailer() {
        if (isFinishing) return
        try {
            val w = WebView(this)
            w.setBackgroundColor(Color.BLACK)
            w.isFocusable = false
            w.isFocusableInTouchMode = false
            val st = w.settings
            st.javaScriptEnabled = true
            st.domStorageEnabled = true
            st.mediaPlaybackRequiresUserGesture = false
            w.addJavascriptInterface(Bridge(), "Android")
            val html = TrailerHtml.build(trailerId, Store.trailerMode(this) == 2)
            trailerBox.addView(w, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            w.loadDataWithBaseURL(TrailerHtml.BASE, html, "text/html", "utf-8", null)
            web = w
        } catch (e: Exception) {
            web = null
        }
    }

    private fun stopTrailer() {
        trailerBox.alpha = 0f
        trailerBox.removeAllViews()
        try { web?.destroy() } catch (e: Exception) { }
        web = null
    }

    override fun onPause() {
        super.onPause()
        try { web?.onPause() } catch (e: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        try { web?.onResume() } catch (e: Exception) { }
        if (item != null) {
            refreshButtons()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTrailer()
    }
}
