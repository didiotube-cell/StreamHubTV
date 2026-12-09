package br.com.streamhub

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class CatVH(val root: LinearLayout, val name: TextView, val count: TextView) : RecyclerView.ViewHolder(root)

class ChVH(
    val root: LinearLayout,
    val logo: ImageView,
    val num: TextView,
    val name: TextView,
    val prog: TextView,
    val barRow: LinearLayout,
    val bar: ProgressBar,
    val tStart: TextView,
    val tEnd: TextView
) : RecyclerView.ViewHolder(root) {
    @Volatile var key: String = ""
}

/**
 * Canais ao vivo no estilo de TV por assinatura: categorias da sua lista à esquerda, canais com número,
 * programa de agora e barra de progresso no meio, e a prévia do canal à direita.
 */
class ChannelsActivity : Activity() {

    private var groups: List<Pair<String, List<Item>>> = emptyList()
    private var catIdx = 0
    private var channels: List<Item> = emptyList()
    private var focusedIdx = 0
    private lateinit var catRv: RecyclerView
    private lateinit var chRv: RecyclerView
    private lateinit var clock: TextView
    private lateinit var epgHead: TextView
    private lateinit var epgBox: LinearLayout
    private lateinit var previewTitle: TextView
    private lateinit var previewView: PlayerView
    private var player: ExoPlayer? = null
    private val nowMap = ConcurrentHashMap<String, List<EpgNow>>()
    private val pending: MutableSet<String> = Collections.synchronizedSet(HashSet<String>())
    private var query = ""
    private var searchRun: Runnable? = null
    private lateinit var searchBox: android.widget.EditText
    private var catAdapter: CatAdapter? = null
    private var chAdapter: ChAdapter? = null
    private var focusRun: Runnable? = null
    private var catRun: Runnable? = null
    private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val clockRun = object : Runnable {
        override fun run() {
            clock.text = fmt.format(Date())
            Net.ui.postDelayed(this, 20000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        groups = Session.liveGroups()
        if (groups.isEmpty() || Session.info == null) { finish(); return }
        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF0B0B10.toInt())
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(this, 28f), Ui.dp(this, 12f), Ui.dp(this, 28f), Ui.dp(this, 10f))

        // cabeçalho: logo + AGORA, busca e relógio
        val head = FrameLayout(this)
        val left = LinearLayout(this)
        left.orientation = LinearLayout.HORIZONTAL
        left.gravity = Gravity.CENTER_VERTICAL
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.logo_nav)
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        logo.adjustViewBounds = true
        left.addView(logo, LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 40f)))
        val agora = Ui.text(this, "AGORA", 22f, true, Color.WHITE)
        agora.setPadding(Ui.dp(this, 16f), 0, 0, 0)
        left.addView(agora)
        head.addView(left, FrameLayout.LayoutParams(Ui.WRAP, Ui.MATCH, Gravity.START or Gravity.CENTER_VERTICAL))
        searchBox = Ui.edit(this, "Buscar canal")
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim()
                if (q == query) return
                query = q
                searchRun?.let { Net.ui.removeCallbacks(it) }
                val r = Runnable { applyChannels() }
                searchRun = r
                Net.ui.postDelayed(r, 350)
            }
        })
        head.addView(searchBox, FrameLayout.LayoutParams(Ui.dp(this, 300f), Ui.WRAP, Gravity.CENTER))
        clock = Ui.text(this, fmt.format(Date()), 28f, false, Color.WHITE)
        head.addView(clock, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.END or Gravity.CENTER_VERTICAL))
        col.addView(head, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 56f)))

        // corpo: categorias | canais | prévia
        val body = LinearLayout(this)
        body.orientation = LinearLayout.HORIZONTAL
        catRv = RecyclerView(this)
        catRv.layoutManager = LinearLayoutManager(this)
        catRv.itemAnimator = null
        catRv.setHasFixedSize(true)
        catRv.clipToPadding = false
        catRv.setPadding(0, Ui.dp(this, 4f), Ui.dp(this, 10f), Ui.dp(this, 20f))
        body.addView(catRv, LinearLayout.LayoutParams(Ui.dp(this, 236f), Ui.MATCH))
        chRv = RecyclerView(this)
        chRv.layoutManager = LinearLayoutManager(this)
        chRv.itemAnimator = null
        chRv.setHasFixedSize(true)
        chRv.setItemViewCacheSize(8)
        chRv.clipToPadding = false
        chRv.setPadding(Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 20f))
        body.addView(chRv, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply {
            setMargins(Ui.dp(this@ChannelsActivity, 10f), 0, Ui.dp(this@ChannelsActivity, 16f), 0)
        })

        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        val pv = FrameLayout(this)
        pv.setBackgroundColor(Color.BLACK)
        previewView = PlayerView(this)
        previewView.useController = false
        previewView.isFocusable = false
        pv.addView(previewView, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        right.addView(pv, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 192f)))
        previewTitle = Ui.text(this, "", 18f, true, Color.WHITE)
        previewTitle.maxLines = 1
        previewTitle.setPadding(0, Ui.dp(this, 10f), 0, 0)
        right.addView(previewTitle)
        epgHead = Ui.text(this, "Programação de hoje", 14f, true, 0xFFB8BEC8.toInt())
        epgHead.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 4f))
        right.addView(epgHead)
        val sc = ScrollView(this)
        epgBox = LinearLayout(this)
        epgBox.orientation = LinearLayout.VERTICAL
        sc.addView(epgBox)
        sc.isFocusable = false
        right.addView(sc, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        body.addView(right, LinearLayout.LayoutParams(Ui.dp(this, 340f), Ui.MATCH))
        col.addView(body, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f).apply { topMargin = Ui.dp(this@ChannelsActivity, 6f) })
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        setContentView(root)

        catAdapter = CatAdapter()
        catRv.adapter = catAdapter
        selectCat(0)
        focusChannels()
        Net.ui.postDelayed(clockRun, 20000)
    }

    private fun focusChannels() {
        chRv.postDelayed({ chRv.getChildAt(0)?.requestFocus() }, 250)
    }

    /** Vai da lista de categorias para o canal que está selecionado. */
    private fun focusChannelRow() {
        val v = chRv.findViewHolderForAdapterPosition(focusedIdx)?.itemView ?: chRv.getChildAt(0)
        v?.requestFocus()
    }

    /** Volta da lista de canais para a categoria escolhida. */
    private fun focusCategoryRow() {
        val v = catRv.findViewHolderForAdapterPosition(catIdx)?.itemView
        if (v != null) v.requestFocus()
        else {
            catRv.scrollToPosition(catIdx)
            catRv.post { catRv.findViewHolderForAdapterPosition(catIdx)?.itemView?.requestFocus() }
        }
    }

    private fun selectCat(i: Int) {
        catIdx = i
        if (query.isNotEmpty()) { query = ""; searchBox.setText("") }
        applyChannels()
        refreshCats()
    }

    private fun applyChannels() {
        channels = if (query.length < 2) groups[catIdx].second
        else (Session.catalog?.live ?: emptyList()).filter { it.title.contains(query, true) }.take(300)
        focusedIdx = 0
        chAdapter = ChAdapter()
        chRv.adapter = chAdapter
    }

    /** Marca a categoria escolhida sem recriar as linhas (o foco não se perde). */
    private fun refreshCats() {
        for (k in 0 until catRv.childCount) {
            val vh = catRv.getChildViewHolder(catRv.getChildAt(k)) as? CatVH ?: continue
            paintCat(vh, vh.adapterPosition == catIdx)
        }
    }

    private fun paintCat(vh: CatVH, sel: Boolean) {
        vh.root.background = Ui.rect(this, if (sel) 0x663B82F6 else 0x00000000, 10f)
        vh.name.setTextColor(if (sel) Color.WHITE else 0xFFC8CEDA.toInt())
    }

    // ---------- prévia e programação ----------
    private fun channelFocused(i: Int) {
        focusedIdx = i
        focusRun?.let { Net.ui.removeCallbacks(it) }
        val x = channels.getOrNull(i) ?: return
        val n = Session.liveNumber(x.key)
        previewTitle.text = (if (n > 0) "$n   " else "") + x.title
        val r = Runnable {
            loadEpg(x)
            val p = player
            if (p != null) {
                p.setMediaItem(MediaItem.fromUri(x.url))
                p.prepare()
                p.volume = 0f
                p.playWhenReady = true
            }
        }
        focusRun = r
        Net.ui.postDelayed(r, 600)
    }

    private fun loadEpg(x: Item) {
        epgHead.text = "Programação de hoje"
        epgBox.removeAllViews()
        val inf = Session.info ?: return
        if (inf.type != "xtream") {
            epgBox.addView(Ui.text(this, "Esta lista não traz guia de programação.", 14f, false, Ui.DIM))
            return
        }
        epgBox.addView(Ui.text(this, "Carregando…", 14f, false, Ui.DIM))
        Net.extra.execute {
            try {
                val e = Loader.epg(inf, x, 8)
                Net.ui.post { if (channels.getOrNull(focusedIdx)?.key == x.key) showEpg(e) }
            } catch (ex: Exception) {
                Net.ui.post { if (channels.getOrNull(focusedIdx)?.key == x.key) showEpg(emptyList()) }
            }
        }
    }

    private fun showEpg(e: List<String>) {
        epgBox.removeAllViews()
        if (e.isEmpty()) {
            epgBox.addView(Ui.text(this, "Sem programação disponível.", 14f, false, Ui.DIM))
            return
        }
        for ((i, l) in e.withIndex()) {
            val tv = Ui.text(this, l, if (i == 0) 16f else 14f, i == 0, if (i == 0) Color.WHITE else 0xFFCCCCCC.toInt())
            tv.setPadding(0, Ui.dp(this, 5f), 0, Ui.dp(this, 5f))
            epgBox.addView(tv)
        }
    }

    private fun openChannel(x: Item) {
        // libera a prévia antes: assim o decodificador de vídeo fica livre e o canal abre mais rápido
        focusRun?.let { Net.ui.removeCallbacks(it) }
        previewView.player = null
        player?.release()
        player = null
        PlayerActivity.start(this, x.key, x.title, x.poster, x.url, K_LIVE, groups[catIdx].first)
    }

    // ---------- ciclo de vida ----------
    override fun onStart() {
        super.onStart()
        if (player == null) {
            val http = DefaultHttpDataSource.Factory().setUserAgent(UA).setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10000).setReadTimeoutMs(15000)
            val p = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
            p.volume = 0f
            previewView.player = p
            player = p
            channels.getOrNull(focusedIdx)?.let { channelFocused(focusedIdx) }
        }
    }

    override fun onStop() {
        super.onStop()
        focusRun?.let { Net.ui.removeCallbacks(it) }
        previewView.player = null
        player?.release()
        player = null
    }

    override fun onDestroy() {
        super.onDestroy()
        Net.ui.removeCallbacks(clockRun)
    }

    // ---------- categorias (à esquerda) ----------
    inner class CatAdapter : RecyclerView.Adapter<CatVH>() {
        override fun getItemCount() = groups.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CatVH {
            val c = parent.context
            val root = LinearLayout(c)
            root.orientation = LinearLayout.HORIZONTAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.dp(c, 50f)).apply {
                setMargins(0, Ui.dp(c, 2f), 0, Ui.dp(c, 2f))
            }
            root.setPadding(Ui.dp(c, 14f), 0, Ui.dp(c, 12f), 0)
            root.isFocusable = true
            root.isClickable = true
            root.foreground = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, Color.TRANSPARENT, 10f, Color.WHITE))
                addState(intArrayOf(), Ui.rect(c, Color.TRANSPARENT, 10f))
            }
            val name = Ui.text(c, "", 16f, true, Color.WHITE)
            name.maxLines = 1
            name.ellipsize = android.text.TextUtils.TruncateAt.END
            root.addView(name, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            val count = Ui.text(c, "", 12f, false, 0xFF8E96A6.toInt())
            count.setPadding(Ui.dp(c, 8f), 0, 0, 0)
            root.addView(count)
            val vh = CatVH(root, name, count)
            root.setOnFocusChangeListener { _, f ->
                if (f) {
                    val pos = vh.adapterPosition
                    if (pos != RecyclerView.NO_POSITION && pos != catIdx) {
                        catRun?.let { Net.ui.removeCallbacks(it) }
                        val r = Runnable { selectCat(pos) }
                        catRun = r
                        Net.ui.postDelayed(r, 250)
                    }
                }
            }
            root.setOnKeyListener { _, code, ev ->
                if (ev.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    focusChannelRow()
                    true
                } else false
            }
            return vh
        }

        override fun onBindViewHolder(h: CatVH, i: Int) {
            val g = groups[i]
            h.name.text = g.first
            h.count.text = g.second.size.toString()
            paintCat(h, i == catIdx)
            h.root.setOnClickListener { selectCat(i); focusChannels() }
        }
    }

    // ---------- canais (no meio) ----------
    inner class ChAdapter : RecyclerView.Adapter<ChVH>() {
        override fun getItemCount() = channels.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChVH {
            val c = parent.context
            val root = LinearLayout(c)
            root.orientation = LinearLayout.HORIZONTAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.dp(c, 82f)).apply {
                setMargins(0, Ui.dp(c, 3f), 0, Ui.dp(c, 3f))
            }
            root.setPadding(Ui.dp(c, 12f), 0, Ui.dp(c, 14f), 0)
            root.isFocusable = true
            root.isClickable = true
            root.background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, 0x33FFFFFF, 12f, Color.WHITE))
                addState(intArrayOf(), Ui.rect(c, 0x14FFFFFF, 12f))
            }
            val logo = ImageView(c)
            logo.scaleType = ImageView.ScaleType.FIT_CENTER
            logo.setPadding(Ui.dp(c, 6f), Ui.dp(c, 6f), Ui.dp(c, 6f), Ui.dp(c, 6f))
            logo.background = GradientDrawable().apply { shape = GradientDrawable.RECTANGLE; cornerRadius = Ui.dp(c, 8f).toFloat(); setColor(0x22FFFFFF) }
            root.addView(logo, LinearLayout.LayoutParams(Ui.dp(c, 62f), Ui.dp(c, 62f)))
            val num = Ui.text(c, "", 17f, true, 0xFFB8BEC8.toInt())
            num.gravity = Gravity.CENTER
            root.addView(num, LinearLayout.LayoutParams(Ui.dp(c, 56f), Ui.WRAP))
            val tcol = LinearLayout(c)
            tcol.orientation = LinearLayout.VERTICAL
            val name = Ui.text(c, "", 18f, true, Color.WHITE)
            name.maxLines = 1
            name.ellipsize = android.text.TextUtils.TruncateAt.END
            val prog = Ui.text(c, "", 14f, false, 0xFFC8CEDA.toInt())
            prog.maxLines = 1
            prog.ellipsize = android.text.TextUtils.TruncateAt.END
            val barRow = LinearLayout(c)
            barRow.orientation = LinearLayout.HORIZONTAL
            barRow.gravity = Gravity.CENTER_VERTICAL
            val tStart = Ui.text(c, "", 12f, false, 0xFF9AA2B2.toInt())
            val bar = Ui.progressBar(c)
            val tEnd = Ui.text(c, "", 12f, false, 0xFF9AA2B2.toInt())
            barRow.addView(tStart)
            barRow.addView(bar, LinearLayout.LayoutParams(0, Ui.dp(c, 4f), 1f).apply {
                setMargins(Ui.dp(c, 8f), 0, Ui.dp(c, 8f), 0)
            })
            barRow.addView(tEnd)
            tcol.addView(name)
            tcol.addView(prog)
            tcol.addView(barRow, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(c, 3f) })
            root.addView(tcol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            val vh = ChVH(root, logo, num, name, prog, barRow, bar, tStart, tEnd)
            root.setOnFocusChangeListener { _, f ->
                if (f) {
                    val pos = vh.adapterPosition
                    if (pos != RecyclerView.NO_POSITION) channelFocused(pos)
                }
            }
            root.setOnKeyListener { _, code, ev ->
                if (ev.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    focusCategoryRow()
                    true
                } else if (ev.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    true
                } else false
            }
            return vh
        }

        override fun onBindViewHolder(h: ChVH, i: Int) {
            val x = channels[i]
            h.key = x.key
            h.name.text = x.title
            val n = Session.liveNumber(x.key)
            h.num.text = if (n > 0) n.toString() else ""
            if (x.poster.isNotEmpty()) h.logo.load(x.poster) { size(120, 120); crossfade(false) } else h.logo.setImageDrawable(null)
            applyNow(h, x)
            h.root.setOnClickListener { openChannel(x) }
        }
    }

    /** Mostra o programa de agora (com barra de progresso) na linha do canal; busca o guia quando ainda não tem. */
    private fun applyNow(h: ChVH, x: Item) {
        val e = nowMap[x.key]
        if (e == null) {
            h.prog.text = x.group
            h.barRow.visibility = View.GONE
            requestNow(h, x)
            return
        }
        val nowSec = System.currentTimeMillis() / 1000
        val cur = e.firstOrNull { it.isNow(nowSec) } ?: e.firstOrNull()
        if (cur == null || cur.title.isEmpty()) {
            h.prog.text = x.group
            h.barRow.visibility = View.GONE
            return
        }
        h.prog.text = cur.title
        if (cur.start > 0 && cur.end > cur.start) {
            h.barRow.visibility = View.VISIBLE
            h.bar.progress = cur.progress(nowSec)
            h.tStart.text = fmt.format(Date(cur.start * 1000))
            h.tEnd.text = fmt.format(Date(cur.end * 1000))
        } else h.barRow.visibility = View.GONE
    }

    private fun requestNow(h: ChVH, x: Item) {
        val inf = Session.info ?: return
        if (inf.type != "xtream") {
            nowMap[x.key] = emptyList()
            return
        }
        if (!pending.add(x.key)) return
        Net.extra.execute {
            if (h.key != x.key) {
                pending.remove(x.key)
                return@execute
            }
            val list = try { Loader.epgList(inf, x, 2) } catch (ex: Exception) { emptyList() }
            nowMap[x.key] = list
            pending.remove(x.key)
            Net.ui.post { if (!isFinishing && h.key == x.key) applyNow(h, x) }
        }
    }
}
