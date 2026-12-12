package br.com.streamhub

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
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

class CatVH(val root: LinearLayout, val name: TextView) : RecyclerView.ViewHolder(root)

/** Linha da grade: célula do canal (logo) + Agora + A Seguir + Linha do tempo. Cada célula recebe foco do D-pad. */
class ChVH(
    val root: LinearLayout,
    val logoCell: FrameLayout,
    val logo: ImageView,
    val logoTxt: TextView,
    val nowCell: LinearLayout,
    val nowTitle: TextView,
    val nowSub: TextView,
    val bar: ProgressBar,
    val nextCell: LinearLayout,
    val nextTitle: TextView,
    val nextSub: TextView,
    val tlCell: LinearLayout,
    val tlTitle: TextView,
    val tlSub: TextView,
    val tlArrow: TextView
) : RecyclerView.ViewHolder(root) {
    @Volatile var key: String = ""
}

/**
 * TV Ao Vivo: marca e abas no topo, prévia centralizada, categorias à esquerda e grade de canais com
 * "Agora", "A Seguir" e "Linha do tempo" logo abaixo.
 */
class ChannelsActivity : Activity() {

    private val YELLOW = 0xFFFFD60A.toInt()

    private var groups: List<Pair<String, List<Item>>> = emptyList()
    private var catIdx = 0
    private var channels: List<Item> = emptyList()
    private var focusedIdx = 0
    private lateinit var catRv: RecyclerView
    private lateinit var chRv: RecyclerView
    private lateinit var clock: TextView
    private lateinit var previewView: PlayerView
    private lateinit var playerFrame: FrameLayout
    private lateinit var muteBtn: ImageView
    private lateinit var tabPill: View
    private lateinit var searchBtn: View
    private lateinit var searchBox: EditText
    private var player: ExoPlayer? = null
    private var muted = false   // abre com som
    private var previewKey = ""
    private var scheduledKey = ""
    private val nowMap = ConcurrentHashMap<String, List<EpgNow>>()
    private val pending: MutableSet<String> = Collections.synchronizedSet(HashSet<String>())
    private var query = ""
    private var searchRun: Runnable? = null
    private var chAdapter: ChAdapter? = null
    private var catAdapter: CatAdapter? = null
    private var focusRun: Runnable? = null
    private var catRun: Runnable? = null
    private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val clockRun = object : Runnable {
        override fun run() {
            clock.text = "Agora: " + fmt.format(Date())
            Net.ui.postDelayed(this, 20000)
        }
    }

    private fun focusRing(r: Float, fill: Int, stroke: Int = 0): StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), ProfileUi.shape(this@ChannelsActivity, 0x33FFFFFF, r, Color.WHITE, 2f))
        addState(intArrayOf(), ProfileUi.shape(this@ChannelsActivity, fill, r, stroke, 2f))
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        groups = Session.liveGroups()
        if (groups.isEmpty() || Session.info == null) { finish(); return }
        val dm = resources.displayMetrics
        val H = dm.heightPixels
        val W = dm.widthPixels
        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF050505.toInt())
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(this, 12f), 0, Ui.dp(this, 12f), Ui.dp(this, 8f))

        // ---------- barra do topo: só a marca à esquerda; "TV Ao Vivo" e "Procurar" no centro ----------
        val head = FrameLayout(this)
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.logo_nav)
        logo.scaleType = ImageView.ScaleType.FIT_START
        logo.adjustViewBounds = true
        logo.setPadding(Ui.dp(this, 8f), 0, 0, 0)
        head.addView(logo, FrameLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 44f), Gravity.START or Gravity.CENTER_VERTICAL))

        val center = LinearLayout(this)
        center.orientation = LinearLayout.HORIZONTAL
        center.gravity = Gravity.CENTER_VERTICAL
        val pill = LinearLayout(this)
        pill.orientation = LinearLayout.HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setPadding(Ui.dp(this, 18f), Ui.dp(this, 8f), Ui.dp(this, 22f), Ui.dp(this, 8f))
        pill.isFocusable = true
        pill.isClickable = true
        pill.background = focusRing(24f, 0xFF16130A.toInt(), YELLOW)
        pill.addView(ProfileUi.icon(this, R.drawable.si_tv, 18f, YELLOW))
        pill.addView(Ui.text(this, "TV Ao Vivo", 17f, true, YELLOW).apply { setPadding(Ui.dp(this@ChannelsActivity, 10f), 0, 0, 0) })
        tabPill = pill
        center.addView(pill)
        val sBtn = LinearLayout(this)
        sBtn.orientation = LinearLayout.HORIZONTAL
        sBtn.gravity = Gravity.CENTER_VERTICAL
        sBtn.setPadding(Ui.dp(this, 16f), Ui.dp(this, 8f), Ui.dp(this, 20f), Ui.dp(this, 8f))
        sBtn.isFocusable = true
        sBtn.isClickable = true
        sBtn.background = focusRing(24f, Color.TRANSPARENT)
        sBtn.addView(ProfileUi.icon(this, R.drawable.si_search, 18f, Color.WHITE))
        sBtn.addView(Ui.text(this, "Procurar", 17f, true, Color.WHITE).apply { setPadding(Ui.dp(this@ChannelsActivity, 10f), 0, 0, 0) })
        sBtn.setOnClickListener { openSearch() }
        searchBtn = sBtn
        center.addView(sBtn, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(this@ChannelsActivity, 28f) })
        searchBox = Ui.edit(this, "Buscar canal")
        searchBox.visibility = View.GONE
        searchBox.imeOptions = EditorInfo.IME_ACTION_SEARCH
        searchBox.setOnEditorActionListener { _, _, _ -> focusChannels(); true }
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
        center.addView(searchBox, LinearLayout.LayoutParams(Ui.dp(this, 280f), Ui.WRAP).apply { leftMargin = Ui.dp(this@ChannelsActivity, 28f) })
        head.addView(center, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))
        col.addView(head, LinearLayout.LayoutParams(Ui.MATCH, (H * 0.12f).toInt()))

        // ---------- prévia centralizada (16:9) + botão de som ----------
        val ph = (H * 0.54f).toInt()
        val pw = (ph * 16f / 9f).toInt().coerceAtMost(W - Ui.dp(this, 260f))
        val pArea = FrameLayout(this)
        playerFrame = FrameLayout(this)
        playerFrame.setBackgroundColor(Color.BLACK)
        playerFrame.isFocusable = true
        playerFrame.isClickable = true
        playerFrame.foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), ProfileUi.shape(this@ChannelsActivity, Color.TRANSPARENT, 2f, Color.WHITE, 3f))
            addState(intArrayOf(), ProfileUi.shape(this@ChannelsActivity, Color.TRANSPARENT, 2f))
        }
        previewView = PlayerView(this)
        previewView.useController = false
        previewView.isFocusable = false
        playerFrame.addView(previewView, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        // OK / ENTER / DPAD_CENTER no player: abre o canal atual em tela cheia
        playerFrame.setOnClickListener { channels.getOrNull(focusedIdx)?.let { openChannel(it) } }
        pArea.addView(playerFrame, FrameLayout.LayoutParams(pw, Ui.MATCH, Gravity.CENTER_HORIZONTAL))
        muteBtn = ImageView(this)
        muteBtn.scaleType = ImageView.ScaleType.CENTER_INSIDE
        muteBtn.setPadding(Ui.dp(this, 9f), Ui.dp(this, 9f), Ui.dp(this, 9f), Ui.dp(this, 9f))
        muteBtn.setColorFilter(Color.WHITE)
        muteBtn.isFocusable = true
        muteBtn.isClickable = true
        muteBtn.setOnClickListener { setMuted(!muted) }
        pArea.addView(muteBtn, FrameLayout.LayoutParams(Ui.dp(this, 40f), Ui.dp(this, 40f), Gravity.START or Gravity.BOTTOM).apply {
            leftMargin = Ui.dp(this@ChannelsActivity, 28f); bottomMargin = Ui.dp(this@ChannelsActivity, 18f)
        })
        paintMute()
        col.addView(pArea, LinearLayout.LayoutParams(Ui.MATCH, ph))

        // ---------- parte de baixo: categorias | grade de canais ----------
        val body = LinearLayout(this)
        body.orientation = LinearLayout.HORIZONTAL
        catRv = RecyclerView(this)
        catRv.layoutManager = LinearLayoutManager(this)
        catRv.itemAnimator = null
        catRv.setHasFixedSize(true)
        catRv.clipToPadding = false
        catRv.setPadding(0, Ui.dp(this, 4f), Ui.dp(this, 10f), Ui.dp(this, 4f))
        body.addView(catRv, LinearLayout.LayoutParams(maxOf(Ui.dp(this, 150f), (W * 0.17f).toInt()), Ui.MATCH))

        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        val hdr = LinearLayout(this)
        hdr.orientation = LinearLayout.HORIZONTAL
        hdr.setPadding(0, 0, 0, Ui.dp(this, 2f))
        hdr.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, LOGO_W) + Ui.dp(this, 5f), 1))
        clock = Ui.text(this, "Agora: " + fmt.format(Date()), 15f, true, 0xFFE6E8EE.toInt())
        hdr.addView(clock, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { leftMargin = Ui.dp(this@ChannelsActivity, 4f) })
        hdr.addView(Ui.text(this, "A Seguir", 15f, true, 0xFFE6E8EE.toInt()), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { leftMargin = Ui.dp(this@ChannelsActivity, 4f) })
        hdr.addView(Ui.text(this, "Linha do tempo", 15f, true, 0xFFE6E8EE.toInt()), LinearLayout.LayoutParams(0, Ui.WRAP, 0.7f).apply { leftMargin = Ui.dp(this@ChannelsActivity, 4f) })
        grid.addView(hdr, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        chRv = RecyclerView(this)
        chRv.layoutManager = LinearLayoutManager(this)
        chRv.itemAnimator = null
        chRv.setHasFixedSize(true)
        chRv.setItemViewCacheSize(8)
        chRv.clipToPadding = false
        chRv.setPadding(0, 0, 0, Ui.dp(this, 8f))
        grid.addView(chRv, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        body.addView(grid, LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
        col.addView(body, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        setContentView(root)

        catAdapter = CatAdapter()
        catRv.adapter = catAdapter
        selectCat(0)
        focusChannels()
        Net.ui.postDelayed(clockRun, 20000)
    }

    // ---------- som e busca ----------
    private fun paintMute() {
        muteBtn.setImageResource(if (muted) R.drawable.pf_mute else R.drawable.pf_vol)
        muteBtn.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), ProfileUi.shape(this@ChannelsActivity, if (muted) 0xFFD32F2F.toInt() else 0x66FFFFFF, 20f, Color.WHITE, 2f))
            addState(intArrayOf(), ProfileUi.shape(this@ChannelsActivity, if (muted) 0xFFD32F2F.toInt() else 0x44000000, 20f))
        }
    }

    private fun setMuted(m: Boolean) {
        muted = m
        player?.volume = if (m) 0f else 1f
        paintMute()
    }

    private fun openSearch() {
        searchBtn.visibility = View.GONE
        searchBox.visibility = View.VISIBLE
        searchBox.requestFocus()
    }

    private fun closeSearch() {
        searchRun?.let { Net.ui.removeCallbacks(it) }
        query = ""
        searchBox.setText("")
        searchBox.visibility = View.GONE
        searchBtn.visibility = View.VISIBLE
        applyChannels()
        searchBtn.requestFocus()
    }

    /** BACK: fecha a busca devolvendo o foco a "Procurar"; na raiz da aba segue o fluxo padrão do app. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (searchBox.visibility == View.VISIBLE) { closeSearch(); return }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    // ---------- foco ----------
    private fun focusChannels() {
        chRv.postDelayed({ focusChannelCell() }, 250)
    }

    private fun focusChannelCell() {
        val vh = (chRv.findViewHolderForAdapterPosition(focusedIdx) as? ChVH)
            ?: chRv.getChildAt(0)?.let { chRv.getChildViewHolder(it) as? ChVH }
        vh?.nowCell?.requestFocus()
    }

    /** Volta da grade para a categoria escolhida. */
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
        vh.root.background = ProfileUi.shape(this, if (sel) YELLOW else 0x00000000, 22f)
        vh.name.setTextColor(if (sel) 0xFF111111.toInt() else 0xFFE6E8EE.toInt())
    }

    // ---------- prévia ----------
    /** Mover o foco (D-pad) só guarda a seleção: nada é carregado nem aberto até o usuário apertar OK. */
    private fun channelFocused(i: Int) {
        focusedIdx = i
    }

    private fun startPreview(x: Item) {
        val p = player ?: return
        previewKey = x.key
        p.setMediaItem(MediaItem.fromUri(x.url))
        p.prepare()
        p.volume = if (muted) 0f else 1f
        p.playWhenReady = true
    }

    /** Só o OK (DPAD_CENTER / ENTER / clique) reproduz: se o canal ainda não está na prévia, toca nela; se já está, abre em tela cheia. */
    private fun onChannelOk(pos: Int) {
        val x = channels.getOrNull(pos) ?: return
        focusedIdx = pos
        if (previewKey == x.key) openChannel(x)
        else {
            focusRun?.let { Net.ui.removeCallbacks(it) }
            scheduledKey = ""
            startPreview(x)
        }
    }

    private fun openChannel(x: Item) {
        // libera a prévia antes: assim o decodificador de vídeo fica livre e o canal abre mais rápido
        focusRun?.let { Net.ui.removeCallbacks(it) }
        previewKey = ""
        scheduledKey = ""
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
            p.volume = if (muted) 0f else 1f
            previewView.player = p
            player = p
            previewKey = ""
            scheduledKey = ""
            // ao abrir (e ao voltar da tela cheia) já toca o canal da lista, com som
            Net.ui.postDelayed({
                if (!isFinishing && player === p && previewKey.isEmpty()) {
                    val x = channels.getOrNull(focusedIdx) ?: channels.firstOrNull()
                    if (x != null) startPreview(x)
                }
            }, 350)
        }
    }

    override fun onResume() {
        super.onResume()
        LicenseGuard.start(this) {
            focusRun?.let { r -> Net.ui.removeCallbacks(r) }
            previewView.player = null
            player?.release()
            player = null
            LicenseGuard.kick(this)
        }
    }

    override fun onPause() {
        super.onPause()
        LicenseGuard.stop(this)
    }

    override fun onStop() {
        super.onStop()
        focusRun?.let { Net.ui.removeCallbacks(it) }
        previewKey = ""
        scheduledKey = ""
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
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.dp(c, 42f)).apply {
                setMargins(0, Ui.dp(c, 3f), 0, Ui.dp(c, 3f))
            }
            root.setPadding(Ui.dp(c, 22f), 0, Ui.dp(c, 12f), 0)
            root.isFocusable = true
            root.isClickable = true
            root.foreground = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), ProfileUi.shape(c, Color.TRANSPARENT, 22f, Color.WHITE, 3f))
                addState(intArrayOf(), ProfileUi.shape(c, Color.TRANSPARENT, 22f))
            }
            val name = Ui.text(c, "", 16f, true, Color.WHITE)
            name.maxLines = 1
            name.ellipsize = TextUtils.TruncateAt.END
            root.addView(name, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            val vh = CatVH(root, name)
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
                    focusChannelCell()
                    true
                } else false
            }
            return vh
        }

        override fun onBindViewHolder(h: CatVH, i: Int) {
            h.name.text = groups[i].first
            paintCat(h, i == catIdx)
            h.root.setOnClickListener { selectCat(i); focusChannels() }
        }
    }

    // ---------- grade de canais ----------
    private fun cell(c: android.content.Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        l.gravity = Gravity.CENTER_VERTICAL
        l.setPadding(Ui.dp(c, 14f), Ui.dp(c, 6f), Ui.dp(c, 12f), Ui.dp(c, 6f))
        l.isFocusable = true
        l.isClickable = true
        l.background = focusRing(8f, 0xFF161618.toInt())
        return l
    }

    private fun titleView(c: android.content.Context): TextView =
        Ui.text(c, "", 15f, true, Color.WHITE).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    private fun subView(c: android.content.Context): TextView =
        Ui.text(c, "", 12f, false, 0xFFB4BAC6.toInt()).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    inner class ChAdapter : RecyclerView.Adapter<ChVH>() {
        override fun getItemCount() = channels.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChVH {
            val c = parent.context
            val root = LinearLayout(c)
            root.orientation = LinearLayout.HORIZONTAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.dp(c, 64f)).apply {
                setMargins(0, Ui.dp(c, 3f), 0, Ui.dp(c, 3f))
            }
            // célula do canal
            val logoCell = FrameLayout(c)
            logoCell.isFocusable = true
            logoCell.isClickable = true
            logoCell.background = focusRing(8f, 0xFF161618.toInt())
            val logo = ImageView(c)
            logo.scaleType = ImageView.ScaleType.FIT_CENTER
            logo.setPadding(Ui.dp(c, 8f), Ui.dp(c, 6f), Ui.dp(c, 8f), Ui.dp(c, 6f))
            logoCell.addView(logo, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            val logoTxt = Ui.text(c, "", 12f, true, Color.WHITE)
            logoTxt.gravity = Gravity.CENTER
            logoTxt.maxLines = 3
            logoTxt.ellipsize = TextUtils.TruncateAt.END
            logoTxt.setPadding(Ui.dp(c, 6f), 0, Ui.dp(c, 6f), 0)
            logoCell.addView(logoTxt, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            root.addView(logoCell, LinearLayout.LayoutParams(Ui.dp(c, LOGO_W), Ui.MATCH))

            // Agora
            val nowCell = cell(c)
            val nowTitle = titleView(c)
            val nowSub = subView(c)
            val bar = Ui.progressBar(c)
            val nowRow = LinearLayout(c)
            nowRow.orientation = LinearLayout.HORIZONTAL
            nowRow.gravity = Gravity.CENTER_VERTICAL
            nowRow.addView(nowSub)
            nowRow.addView(bar, LinearLayout.LayoutParams(0, Ui.dp(c, 4f), 1f).apply { leftMargin = Ui.dp(c, 12f) })
            nowCell.addView(nowTitle)
            nowCell.addView(nowRow, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(c, 3f) })
            root.addView(nowCell, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { leftMargin = Ui.dp(c, 5f) })

            // A Seguir
            val nextCell = cell(c)
            val nextTitle = titleView(c)
            val nextSub = subView(c)
            nextCell.addView(nextTitle)
            nextCell.addView(nextSub, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(c, 3f) })
            root.addView(nextCell, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { leftMargin = Ui.dp(c, 5f) })

            // Linha do tempo (com seta quando há mais horários)
            val tlCell = cell(c)
            val tlRow = LinearLayout(c)
            tlRow.orientation = LinearLayout.HORIZONTAL
            tlRow.gravity = Gravity.CENTER_VERTICAL
            val tlTitle = titleView(c)
            val tlArrow = Ui.text(c, "›", 22f, true, 0xFFB4BAC6.toInt())
            tlRow.addView(tlTitle, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            tlRow.addView(tlArrow)
            val tlSub = subView(c)
            tlCell.addView(tlRow, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            tlCell.addView(tlSub, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(c, 1f) })
            root.addView(tlCell, LinearLayout.LayoutParams(0, Ui.MATCH, 0.7f).apply { leftMargin = Ui.dp(c, 5f) })

            val vh = ChVH(root, logoCell, logo, logoTxt, nowCell, nowTitle, nowSub, bar, nextCell, nextTitle, nextSub, tlCell, tlTitle, tlSub, tlArrow)
            val cells: List<View> = listOf(logoCell, nowCell, nextCell, tlCell)
            for (cv in cells) {
                cv.setOnFocusChangeListener { _, f ->
                    if (f) {
                        val pos = vh.adapterPosition
                        if (pos != RecyclerView.NO_POSITION) channelFocused(pos)
                    }
                }
                cv.setOnClickListener {
                    val pos = vh.adapterPosition
                    if (pos != RecyclerView.NO_POSITION) onChannelOk(pos)
                }
            }
            logoCell.setOnKeyListener { _, code, ev ->
                if (ev.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT) { focusCategoryRow(); true } else false
            }
            tlCell.setOnKeyListener { _, code, ev ->
                ev.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT
            }
            return vh
        }

        override fun onBindViewHolder(h: ChVH, i: Int) {
            val x = channels[i]
            h.key = x.key
            if (x.poster.isNotEmpty()) {
                h.logoTxt.visibility = View.GONE
                h.logo.load(x.poster) { size(160, 120); crossfade(false) }
            } else {
                h.logo.setImageDrawable(null)
                h.logoTxt.visibility = View.VISIBLE
                h.logoTxt.text = x.title
            }
            applyNow(h, x)
        }
    }

    private fun span(p: EpgNow): String = fmt.format(Date(p.start * 1000)) + " - " + fmt.format(Date(p.end * 1000))

    /** Preenche Agora / A Seguir / Linha do tempo da linha; busca o guia quando ainda não tem. */
    private fun applyNow(h: ChVH, x: Item) {
        val e = nowMap[x.key]
        if (e == null) {
            fill(h, x, null, null, null)
            requestNow(h, x)
            return
        }
        val nowSec = System.currentTimeMillis() / 1000
        val idx = e.indexOfFirst { it.isNow(nowSec) }.let { if (it < 0) 0 else it }
        fill(h, x, e.getOrNull(idx), e.getOrNull(idx + 1), e.getOrNull(idx + 2))
    }

    private fun fill(h: ChVH, x: Item, cur: EpgNow?, nxt: EpgNow?, tl: EpgNow?) {
        val nowSec = System.currentTimeMillis() / 1000
        if (cur == null || cur.title.isEmpty()) {
            h.nowTitle.text = x.title
            h.nowSub.text = x.group
            h.bar.visibility = View.GONE
        } else {
            h.nowTitle.text = cur.title
            if (cur.start > 0 && cur.end > cur.start) {
                val min = ((cur.end - nowSec) / 60).coerceAtLeast(0)
                h.nowSub.text = "$min min restantes"
                h.bar.visibility = View.VISIBLE
                h.bar.progress = cur.progress(nowSec)
            } else {
                h.nowSub.text = ""
                h.bar.visibility = View.GONE
            }
        }
        fun put(t: TextView, s: TextView, p: EpgNow?) {
            if (p == null || p.title.isEmpty()) { t.text = "—"; s.text = "" }
            else { t.text = p.title; s.text = if (p.start > 0 && p.end > p.start) span(p) else "" }
        }
        put(h.nextTitle, h.nextSub, nxt)
        put(h.tlTitle, h.tlSub, tl)
        h.tlArrow.visibility = if (tl != null && tl.title.isNotEmpty()) View.VISIBLE else View.INVISIBLE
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
            val list = try { Loader.epgList(inf, x, 4) } catch (ex: Exception) { emptyList() }
            nowMap[x.key] = list
            pending.remove(x.key)
            Net.ui.post { if (!isFinishing && h.key == x.key) applyNow(h, x) }
        }
    }

    private companion object {
        const val LOGO_W = 104f
    }
}
