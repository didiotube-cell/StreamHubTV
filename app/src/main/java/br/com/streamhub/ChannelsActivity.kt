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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CatVH(val root: FrameLayout, val logo: ImageView, val name: TextView) : RecyclerView.ViewHolder(root)

class ChVH(val root: LinearLayout, val logo: ImageView, val name: TextView, val sub: TextView) : RecyclerView.ViewHolder(root)

/** Grade de canais: categorias à esquerda, canais no meio, prévia e programação à direita. */
class ChannelsActivity : Activity() {

    private var groups: List<Pair<String, List<Item>>> = emptyList()
    private var catIdx = 0
    private var channels: List<Item> = emptyList()
    private var focusedIdx = 0
    private lateinit var catRv: RecyclerView
    private lateinit var chRv: RecyclerView
    private lateinit var searchEd: EditText
    private lateinit var clock: TextView
    private lateinit var epgHead: TextView
    private lateinit var epgBox: LinearLayout
    private lateinit var previewView: PlayerView
    private var player: ExoPlayer? = null
    private val subs = HashMap<String, String>()
    private var catAdapter: CatAdapter? = null
    private var chAdapter: ChAdapter? = null
    private var focusRun: Runnable? = null
    private var catRun: Runnable? = null
    private var searchRun: Runnable? = null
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
        root.setBackgroundColor(0xFF121217.toInt())
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(this, 28f), Ui.dp(this, 14f), Ui.dp(this, 28f), Ui.dp(this, 12f))

        // cabeçalho com botão Todos Canais e Busca exclusiva de canais
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL

        val allBtn = Ui.pill(this, "Todos Canais") {
            searchEd.setText("")
            selectCat(0)
            catRv.scrollToPosition(0)
            focusChannels()
        }
        head.addView(allBtn, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))

        searchEd = Ui.edit(this, "Buscar canal...")
        searchEd.setPadding(Ui.dp(this, 14f), Ui.dp(this, 8f), Ui.dp(this, 14f), Ui.dp(this, 8f))
        head.addView(searchEd, LinearLayout.LayoutParams(Ui.dp(this, 280f), Ui.WRAP).apply {
            leftMargin = Ui.dp(this@ChannelsActivity, 14f)
        })

        val ttl = Ui.text(this, "Grade de Canais", 18f, false, 0xFFB8BEC8.toInt())
        ttl.gravity = Gravity.CENTER
        head.addView(ttl, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))

        clock = Ui.text(this, fmt.format(Date()), 28f, false, Color.WHITE)
        head.addView(clock, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        col.addView(head, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 54f)))

        searchEd.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchRun?.let { Net.ui.removeCallbacks(it) }
                val q = s.toString().trim().lowercase()
                val r = Runnable {
                    if (q.isEmpty()) {
                        channels = groups[catIdx].second
                    } else {
                        val allLive = Session.catalog?.live ?: emptyList()
                        channels = allLive.filter { it.title.lowercase().contains(q) || it.group.lowercase().contains(q) }
                    }
                    chAdapter?.notifyDataSetChanged()
                    chRv.scrollToPosition(0)
                }
                searchRun = r
                Net.ui.postDelayed(r, 200)
            }
        })

        // corpo
        val body = LinearLayout(this)
        body.orientation = LinearLayout.HORIZONTAL

        catRv = RecyclerView(this)
        catRv.layoutManager = LinearLayoutManager(this)
        catRv.itemAnimator = null
        catRv.setItemViewCacheSize(16)
        body.addView(catRv, LinearLayout.LayoutParams(Ui.dp(this, 230f), Ui.MATCH))

        chRv = RecyclerView(this)
        chRv.layoutManager = LinearLayoutManager(this)
        chRv.itemAnimator = null
        chRv.setItemViewCacheSize(16)
        body.addView(chRv, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply {
            setMargins(Ui.dp(this@ChannelsActivity, 14f), 0, Ui.dp(this@ChannelsActivity, 14f), 0)
        })

        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        val pv = FrameLayout(this)
        pv.setBackgroundColor(Color.BLACK)
        previewView = PlayerView(this)
        previewView.useController = false
        previewView.isFocusable = false
        pv.addView(previewView, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        right.addView(pv, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 168f)))
        epgHead = Ui.text(this, "Programação de Hoje", 15f, true, 0xFFB8BEC8.toInt())
        epgHead.setPadding(0, Ui.dp(this, 10f), 0, Ui.dp(this, 6f))
        right.addView(epgHead)
        val sc = ScrollView(this)
        epgBox = LinearLayout(this)
        epgBox.orientation = LinearLayout.VERTICAL
        sc.addView(epgBox)
        sc.isFocusable = false
        right.addView(sc, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        body.addView(right, LinearLayout.LayoutParams(Ui.dp(this, 300f), Ui.MATCH))
        col.addView(body, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f).apply { topMargin = Ui.dp(this@ChannelsActivity, 8f) })
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        setContentView(root)

        catAdapter = CatAdapter()
        catRv.adapter = catAdapter
        chAdapter = ChAdapter()
        chRv.adapter = chAdapter

        selectCat(0)
        focusChannels()
        Net.ui.postDelayed(clockRun, 20000)
    }

    private fun focusChannels() {
        chRv.postDelayed({ chRv.getChildAt(0)?.requestFocus() }, 150)
    }

    private fun selectCat(i: Int) {
        if (i !in groups.indices) return
        val old = catIdx
        catIdx = i
        if (searchEd.text.isNotEmpty()) searchEd.setText("")
        channels = groups[i].second
        chAdapter?.notifyDataSetChanged()
        chRv.scrollToPosition(0)
        // Atualiza apenas o visual das duas categorias envolvidas sem perder o foco
        val oldVh = catRv.findViewHolderForAdapterPosition(old) as? CatVH
        oldVh?.root?.background = Ui.rect(this, 0xFF1E1E26.toInt(), 8f, 0)
        val newVh = catRv.findViewHolderForAdapterPosition(i) as? CatVH
        newVh?.root?.background = Ui.rect(this, 0xFF1E1E26.toInt(), 8f, 0xFF3B82F6.toInt())
    }

    // ---------- prévia e programação ----------
    private fun channelFocused(i: Int) {
        focusedIdx = i
        focusRun?.let { Net.ui.removeCallbacks(it) }
        val x = channels.getOrNull(i) ?: return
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
        Net.ui.postDelayed(r, 450)
    }

    private fun loadEpg(x: Item) {
        epgHead.text = "Programação de Hoje (" + x.title + ")"
        epgBox.removeAllViews()
        val inf = Session.info ?: return
        if (inf.type != "xtream") {
            epgBox.addView(Ui.text(this, "Esta lista não traz guia de programação.", 14f, false, Ui.DIM))
            return
        }
        epgBox.addView(Ui.text(this, "Carregando…", 14f, false, Ui.DIM))
        Net.bg.execute {
            try {
                val e = Loader.epg(inf, x, 8)
                Net.ui.post { if (channels.getOrNull(focusedIdx)?.key == x.key) showEpg(e, x) }
            } catch (ex: Exception) {
                Net.ui.post { if (channels.getOrNull(focusedIdx)?.key == x.key) showEpg(emptyList(), x) }
            }
        }
    }

    private fun showEpg(e: List<String>, x: Item) {
        epgBox.removeAllViews()
        if (e.isEmpty()) {
            epgBox.addView(Ui.text(this, "Sem programação disponível.", 14f, false, Ui.DIM))
            return
        }
        for ((i, l) in e.withIndex()) {
            val tv = Ui.text(this, l, if (i == 0) 16f else 14f, i == 0, if (i == 0) Color.WHITE else 0xFFCCCCCC.toInt())
            tv.setPadding(0, Ui.dp(this, 6f), 0, Ui.dp(this, 6f))
            epgBox.addView(tv)
        }
        subs[x.key] = e[0].substringAfter("  ", e[0])
        val vh = chRv.findViewHolderForAdapterPosition(focusedIdx) as? ChVH
        vh?.sub?.text = subs[x.key]
    }

    private fun openChannel(x: Item) {
        // Para imediatamente a prévia para liberar conexão e abrir o canal instantaneamente
        focusRun?.let { Net.ui.removeCallbacks(it) }
        try { player?.stop() } catch (e: Exception) { }
        PlayerActivity.start(this, x.key, x.title, x.poster, x.url, K_LIVE, groups[catIdx].first)
    }

    // ---------- ciclo de vida ----------
    override fun onStart() {
        super.onStart()
        if (player == null) {
            val http = DefaultHttpDataSource.Factory().setUserAgent(UA).setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(8000).setReadTimeoutMs(12000)
            // Buffer mínimo para prévia carregar super rápido
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(1500, 5000, 500, 1000)
                .build()
            val p = ExoPlayer.Builder(this)
                .setMediaSourceFactory(DefaultMediaSourceFactory(http))
                .setLoadControl(loadControl)
                .build()
            p.volume = 0f
            previewView.player = p
            player = p
            channels.getOrNull(focusedIdx)?.let { channelFocused(focusedIdx) }
        }
    }

    override fun onStop() {
        super.onStop()
        focusRun?.let { Net.ui.removeCallbacks(it) }
        catRun?.let { Net.ui.removeCallbacks(it) }
        previewView.player = null
        player?.release()
        player = null
    }

    override fun onDestroy() {
        super.onDestroy()
        Net.ui.removeCallbacks(clockRun)
    }

    // ---------- categorias ----------
    inner class CatAdapter : RecyclerView.Adapter<CatVH>() {
        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = position.toLong()
        override fun getItemCount() = groups.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CatVH {
            val c = parent.context
            val root = FrameLayout(c)
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.dp(c, 82f)).apply {
                setMargins(0, Ui.dp(c, 4f), 0, Ui.dp(c, 4f))
            }
            root.isFocusable = true
            root.isClickable = true
            root.foreground = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, Color.TRANSPARENT, 8f, Color.WHITE))
                addState(intArrayOf(), Ui.rect(c, Color.TRANSPARENT, 8f))
            }
            val logo = ImageView(c)
            logo.scaleType = ImageView.ScaleType.FIT_CENTER
            logo.setPadding(Ui.dp(c, 10f), Ui.dp(c, 8f), Ui.dp(c, 10f), Ui.dp(c, 26f))
            root.addView(logo, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            val name = Ui.text(c, "", 12f, true, Color.WHITE)
            name.maxLines = 1
            name.setBackgroundColor(0x99000000.toInt())
            name.setPadding(Ui.dp(c, 8f), Ui.dp(c, 4f), Ui.dp(c, 8f), Ui.dp(c, 4f))
            root.addView(name, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
            val vh = CatVH(root, logo, name)
            root.setOnFocusChangeListener { _, f ->
                if (f) {
                    val pos = vh.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION && pos != catIdx) {
                        catRun?.let { Net.ui.removeCallbacks(it) }
                        val r = Runnable { selectCat(pos) }
                        catRun = r
                        // Delay maior para permitir segurar para baixo/cima e navegar rápido até o fim sem travar
                        Net.ui.postDelayed(r, 380)
                    }
                }
            }
            root.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    val pos = vh.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION && pos != catIdx) {
                        catRun?.let { Net.ui.removeCallbacks(it) }
                        selectCat(pos)
                    }
                    focusChannels()
                    true
                } else false
            }
            return vh
        }

        override fun onBindViewHolder(h: CatVH, i: Int) {
            val g = groups[i]
            h.name.text = g.first + "  (" + g.second.size + ")"
            val first = g.second.firstOrNull { it.poster.isNotEmpty() }
            if (first != null) h.logo.load(first.poster) { crossfade(false); allowHardware(false) }
            else h.logo.setImageDrawable(null)
            h.root.background = Ui.rect(h.root.context, 0xFF1E1E26.toInt(), 8f, if (i == catIdx) 0xFF3B82F6.toInt() else 0)
            h.root.setOnClickListener {
                catRun?.let { Net.ui.removeCallbacks(it) }
                selectCat(i)
                focusChannels()
            }
        }
    }

    // ---------- canais ----------
    inner class ChAdapter : RecyclerView.Adapter<ChVH>() {
        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = channels.getOrNull(position)?.key?.hashCode()?.toLong() ?: position.toLong()
        override fun getItemCount() = channels.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChVH {
            val c = parent.context
            val root = LinearLayout(c)
            root.orientation = LinearLayout.HORIZONTAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.dp(c, 64f)).apply {
                setMargins(0, Ui.dp(c, 3f), 0, Ui.dp(c, 3f))
            }
            root.setPadding(Ui.dp(c, 12f), 0, Ui.dp(c, 12f), 0)
            root.isFocusable = true
            root.isClickable = true
            root.background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, 0x663B82F6, 8f, 0xFF5B9BFF.toInt()))
                addState(intArrayOf(), Ui.rect(c, 0xFF1E1E26.toInt(), 8f))
            }
            val logo = ImageView(c)
            logo.scaleType = ImageView.ScaleType.FIT_CENTER
            logo.setPadding(Ui.dp(c, 6f), Ui.dp(c, 6f), Ui.dp(c, 6f), Ui.dp(c, 6f))
            logo.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x33FFFFFF) }
            root.addView(logo, LinearLayout.LayoutParams(Ui.dp(c, 46f), Ui.dp(c, 46f)))
            val tcol = LinearLayout(c)
            tcol.orientation = LinearLayout.VERTICAL
            tcol.setPadding(Ui.dp(c, 14f), 0, 0, 0)
            val name = Ui.text(c, "", 19f, true, Color.WHITE)
            name.maxLines = 1
            val sub = Ui.text(c, "", 14f, false, 0xFFB0B8C8.toInt())
            sub.maxLines = 1
            tcol.addView(name)
            tcol.addView(sub)
            root.addView(tcol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            val vh = ChVH(root, logo, name, sub)
            root.setOnFocusChangeListener { _, f ->
                if (f) {
                    val pos = vh.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) channelFocused(pos)
                }
            }
            return vh
        }

        override fun onBindViewHolder(h: ChVH, i: Int) {
            val x = channels[i]
            h.name.text = x.title
            h.sub.text = subs[x.key] ?: x.group
            if (x.poster.isNotEmpty()) h.logo.load(x.poster) { crossfade(false); allowHardware(false) } else h.logo.setImageDrawable(null)
            h.root.setOnClickListener { openChannel(x) }
        }
    }
}
