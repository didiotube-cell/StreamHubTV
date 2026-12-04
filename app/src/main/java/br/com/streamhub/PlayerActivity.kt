package br.com.streamhub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale

/** Lista simples de textos focáveis (categorias e canais dentro do player). */
class TextRowAdapter(
    private var items: List<String>,
    private val onClick: (Int) -> Unit,
    private val onFocus: ((Int) -> Unit)?
) : RecyclerView.Adapter<TextRowAdapter.VH>() {

    class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

    var sel = -1

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = position.toLong()

    fun setItems(l: List<String>, s: Int) {
        items = l
        sel = s
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val c = parent.context
        val tv = TextView(c)
        tv.textSize = 16f
        tv.maxLines = 1
        tv.setPadding(Ui.dp(c, 14f), Ui.dp(c, 10f), Ui.dp(c, 14f), Ui.dp(c, 10f))
        tv.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(0, Ui.dp(c, 2f), 0, Ui.dp(c, 2f)) }
        tv.isFocusable = true
        tv.isClickable = true
        tv.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, Ui.ACC, 8f))
            addState(intArrayOf(), Ui.rect(c, 0x22FFFFFF, 8f))
        }
        val vh = VH(tv)
        tv.setOnFocusChangeListener { _, f ->
            if (f) {
                val p = vh.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onFocus?.invoke(p)
            }
        }
        return vh
    }

    override fun onBindViewHolder(h: VH, i: Int) {
        h.tv.text = (if (i == sel) "▶ " else "") + items[i]
        h.tv.setTextColor(if (i == sel) 0xFFFFD54F.toInt() else Color.WHITE)
        h.tv.setOnClickListener { onClick(i) }
    }
}

class PlayerActivity : Activity() {

    companion object {
        fun start(c: Context, key: String, title: String, poster: String, url: String, kind: Int, grp: String = "") {
            c.startActivity(Intent(c, PlayerActivity::class.java)
                .putExtra("key", key).putExtra("title", title).putExtra("poster", poster)
                .putExtra("url", url).putExtra("kind", kind).putExtra("grp", grp))
        }
    }

    private var player: ExoPlayer? = null
    private lateinit var view: PlayerView
    private lateinit var err: TextView
    private lateinit var controls: LinearLayout
    private lateinit var titleTv: TextView
    private lateinit var curTv: TextView
    private lateinit var durTv: TextView
    private lateinit var seekBar: ProgressBar
    private lateinit var seekHint: TextView
    private lateinit var chanBanner: TextView
    private lateinit var optionsPanel: ScrollView
    private lateinit var optionsBox: LinearLayout
    private lateinit var chanPanel: LinearLayout
    private lateinit var catList: RecyclerView
    private lateinit var chList: RecyclerView
    private lateinit var nextBtn: TextView
    private lateinit var catAd: TextRowAdapter
    private lateinit var chAd: TextRowAdapter

    private var key = ""
    private var title = ""
    private var poster = ""
    private var url = ""
    private var grp = ""
    private var kind = K_MOVIE
    private val cands = ArrayList<MediaItem>()
    private var idx = 0
    private var aspect = 0
    private var panelGroup = 0
    private var tick = 0
    private var nextDismissed = false
    private var countdown = -1
    private var isAdvancing = false
    private var bufferingTicks = 0
    private var retryCount = 0
    private var catFocusRun: Runnable? = null
    private val ui = Net.ui

    private val ticker = object : Runnable {
        override fun run() {
            val p = player
            if (p != null) {
                if (controls.visibility == View.VISIBLE) updateControls(p)
                tick++
                if (tick % 10 == 0) save()
                checkNext(p)

                // Monitor Anti-Travamento para canais ao vivo
                if (kind == K_LIVE && Store.antiFreeze(this@PlayerActivity)) {
                    if (p.playbackState == Player.STATE_BUFFERING) {
                        bufferingTicks++
                        // Se ficar mais de 4.5s travado no buffering (9 ticks de 500ms), reconecta automático
                        if (bufferingTicks >= 9) {
                            bufferingTicks = 0
                            reconnectLiveStream()
                        }
                    } else if (p.playbackState == Player.STATE_READY && p.isPlaying) {
                        bufferingTicks = 0
                        retryCount = 0
                    }
                }
            }
            ui.postDelayed(this, 500)
        }
    }
    private val hideControls = Runnable { controls.visibility = View.GONE }
    private val hideHint = Runnable { seekHint.visibility = View.GONE }
    private val hideBanner = Runnable { chanBanner.visibility = View.GONE }
    private val countRun = object : Runnable {
        override fun run() {
            if (countdown < 0) return
            if (countdown == 0) { countdown = -1; playNext(); return }
            val e = nextEpisode()
            val cur = currentEpisode()
            val label = if (e != null && cur != null && e.season > cur.season) {
                "▶  Pular para Temporada " + e.season + " em " + countdown + "s"
            } else {
                "▶  Próximo episódio em " + countdown + "s" + (if (e != null) "  (T" + e.season + " E" + e.num + ")" else "")
            }
            nextBtn.text = label
            countdown--
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        key = intent.getStringExtra("key") ?: ""
        title = intent.getStringExtra("title") ?: ""
        poster = intent.getStringExtra("poster") ?: ""
        url = intent.getStringExtra("url") ?: ""
        grp = intent.getStringExtra("grp") ?: ""
        kind = intent.getIntExtra("kind", K_MOVIE)
        buildCands()

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        view = PlayerView(this)
        view.useController = false
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
        root.addView(view, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // barra de controle (só aparece ao mexer no controle remoto)
        controls = LinearLayout(this)
        controls.orientation = LinearLayout.VERTICAL
        controls.setPadding(Ui.dp(this, 48f), Ui.dp(this, 36f), Ui.dp(this, 48f), Ui.dp(this, 22f))
        controls.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xDD000000.toInt()))
        titleTv = Ui.text(this, title, 18f, true, Color.WHITE)
        titleTv.maxLines = 1
        controls.addView(titleTv)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 4f))
        curTv = Ui.text(this, "0:00", 14f, true, Color.WHITE)
        row.addView(curTv)
        seekBar = Ui.progressBar(this)
        row.addView(seekBar, LinearLayout.LayoutParams(0, Ui.dp(this, 5f), 1f).apply {
            setMargins(Ui.dp(this@PlayerActivity, 12f), 0, Ui.dp(this@PlayerActivity, 12f), 0)
        })
        durTv = Ui.text(this, "--", 14f, true, Color.WHITE)
        row.addView(durTv)
        controls.addView(row)
        controls.addView(Ui.text(this, "◀ ▶ voltam/avançam 10s     OK pausa     ▲ opções (qualidade, legendas, áudio, anti-travamento)", 12f, false, 0xFFB3B3B3.toInt()))
        controls.visibility = View.GONE
        root.addView(controls, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))

        seekHint = Ui.text(this, "", 26f, true, Color.WHITE)
        seekHint.background = Ui.rect(this, 0xAA000000.toInt(), 12f)
        seekHint.setPadding(Ui.dp(this, 22f), Ui.dp(this, 10f), Ui.dp(this, 22f), Ui.dp(this, 10f))
        seekHint.visibility = View.GONE
        root.addView(seekHint, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))

        chanBanner = Ui.text(this, "", 22f, true, Color.WHITE)
        chanBanner.background = Ui.rect(this, 0xAA000000.toInt(), 10f)
        chanBanner.setPadding(Ui.dp(this, 18f), Ui.dp(this, 8f), Ui.dp(this, 18f), Ui.dp(this, 8f))
        chanBanner.visibility = View.GONE
        root.addView(chanBanner, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.START).apply {
            setMargins(Ui.dp(this@PlayerActivity, 36f), Ui.dp(this@PlayerActivity, 28f), 0, 0)
        })

        // painel de opções
        optionsPanel = ScrollView(this)
        optionsPanel.setBackgroundColor(0xEE101014.toInt())
        optionsBox = LinearLayout(this)
        optionsBox.orientation = LinearLayout.VERTICAL
        optionsBox.setPadding(Ui.dp(this, 20f), Ui.dp(this, 24f), Ui.dp(this, 20f), Ui.dp(this, 24f))
        optionsPanel.addView(optionsBox)
        optionsPanel.visibility = View.GONE
        root.addView(optionsPanel, FrameLayout.LayoutParams(Ui.dp(this, 380f), Ui.MATCH, Gravity.END))

        // lista de canais com categorias (OK no canal ao vivo)
        chanPanel = LinearLayout(this)
        chanPanel.orientation = LinearLayout.HORIZONTAL
        chanPanel.setBackgroundColor(0xEE101014.toInt())
        chanPanel.setPadding(Ui.dp(this, 16f), Ui.dp(this, 20f), Ui.dp(this, 16f), Ui.dp(this, 20f))
        catAd = TextRowAdapter(emptyList(), {
            catFocusRun?.let { ui.removeCallbacks(it) }
            chList.getChildAt(0)?.requestFocus()
        }, { p ->
            if (p != panelGroup) {
                catFocusRun?.let { ui.removeCallbacks(it) }
                val r = Runnable {
                    panelGroup = p
                    catAd.sel = p
                    fillChannels(p)
                }
                catFocusRun = r
                ui.postDelayed(r, 320)
            }
        })
        chAd = TextRowAdapter(emptyList(), { i -> chooseChannel(i) }, null)
        catList = RecyclerView(this)
        catList.layoutManager = LinearLayoutManager(this)
        catList.adapter = catAd
        catList.itemAnimator = null
        chList = RecyclerView(this)
        chList.layoutManager = LinearLayoutManager(this)
        chList.adapter = chAd
        chList.itemAnimator = null
        chanPanel.addView(catList, LinearLayout.LayoutParams(Ui.dp(this, 190f), Ui.MATCH))
        chanPanel.addView(chList, LinearLayout.LayoutParams(Ui.dp(this, 300f), Ui.MATCH).apply { leftMargin = Ui.dp(this@PlayerActivity, 10f) })
        chanPanel.visibility = View.GONE
        root.addView(chanPanel, FrameLayout.LayoutParams(Ui.dp(this, 540f), Ui.MATCH, Gravity.START))

        nextBtn = Ui.heroBtn(this, "▶  Próximo episódio", true) { playNext() }
        nextBtn.visibility = View.GONE
        root.addView(nextBtn, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, Ui.dp(this@PlayerActivity, 40f), Ui.dp(this@PlayerActivity, 90f))
        })

        err = Ui.text(this, "", 16f, false, Color.WHITE)
        err.gravity = Gravity.CENTER
        err.setBackgroundColor(0xAA000000.toInt())
        err.setPadding(Ui.dp(this, 20f), Ui.dp(this, 14f), Ui.dp(this, 20f), Ui.dp(this, 14f))
        err.visibility = View.GONE
        root.addView(err, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))
        setContentView(root)
    }

    private fun buildCands() {
        cands.clear()
        idx = 0
        cands.add(MediaItem.fromUri(url))
        if (url.contains("/live/") && url.endsWith(".m3u8")) cands.add(MediaItem.fromUri(url.removeSuffix(".m3u8") + ".ts"))
        if (kind == K_LIVE) cands.add(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
    }

    override fun onStart() {
        super.onStart()
        initPlayer()
    }

    override fun onStop() {
        super.onStop()
        save()
        release()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        }
    }

    // ---------- player ----------
    private fun initPlayer() {
        if (player != null) return
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(15000)

        // Buffer otimizado para abrir canais, filmes e séries muito mais rápido
        val loadControl = if (kind == K_LIVE && Store.antiFreeze(this)) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(12000, 45000, 700, 2000)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 50000, 600, 1500)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }

        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setLoadControl(loadControl)
            .build()

        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (idx + 1 < cands.size) {
                    idx++
                    startCand(p, C.TIME_UNSET)
                } else if (kind == K_LIVE && Store.antiFreeze(this@PlayerActivity) && retryCount < 4) {
                    retryCount++
                    idx = 0
                    flashHint("Reconectando sinal ($retryCount/4)...")
                    ui.postDelayed({
                        if (player != null) startCand(p, C.TIME_UNSET)
                    }, 1200)
                } else {
                    err.text = "Não foi possível reproduzir.
" + (error.message ?: "")
                    err.visibility = View.VISIBLE
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    err.visibility = View.GONE
                    bufferingTicks = 0
                    retryCount = 0
                }
                if (state == Player.STATE_ENDED && kind != K_LIVE) {
                    save()
                    val nx = nextEpisode()
                    if (nx != null && !nextDismissed) showNext(nx, true) else finish()
                }
            }
        })
        view.player = p
        view.resizeMode = modes[aspect]
        player = p
        idx = 0
        val pos = if (kind != K_LIVE) Store.getPos(this, key) else 0L
        startCand(p, if (pos > 10_000) pos else C.TIME_UNSET)
        ui.postDelayed(ticker, 500)
        if (kind == K_LIVE) showBanner()
    }

    private fun reconnectLiveStream() {
        val p = player ?: return
        if (cands.isEmpty()) return
        idx = (idx + 1) % cands.size
        flashHint("Anti-travamento: estabilizando sinal...")
        startCand(p, C.TIME_UNSET)
    }

    private fun startCand(p: ExoPlayer, pos: Long) {
        p.setMediaItem(cands[idx], pos)
        p.prepare()
        p.playWhenReady = true
    }

    private fun release() {
        ui.removeCallbacks(ticker)
        ui.removeCallbacks(countRun)
        catFocusRun?.let { ui.removeCallbacks(it) }
        view.player = null
        player?.release()
        player = null
    }

    private fun save() {
        val p = player ?: return
        if (kind == K_LIVE) return
        val pos = p.currentPosition
        val dur = p.duration
        if (dur > 0 && pos > dur * 0.95) {
            Store.removeHist(this, key)
            Store.setWatched(this, key, true)
            Session.dirty = true
            return
        }
        if (pos < 10_000) return
        Store.putHist(this, Hist(key, title, poster, url, kind, pos, if (dur > 0) dur else 0L, System.currentTimeMillis()))
        Store.setWatched(this, key, false)
        Session.dirty = true
    }

    // ---------- barra de controle ----------
    private fun updateControls(p: ExoPlayer) {
        val pos = p.currentPosition
        val dur = p.duration
        curTv.text = Ui.fmtTime(pos)
        if (dur > 0) {
            durTv.text = Ui.fmtTime(dur)
            seekBar.progress = (pos * 1000 / dur).toInt()
        } else {
            durTv.text = "ao vivo"
            seekBar.progress = 0
        }
    }

    private fun showControls() {
        val p = player ?: return
        updateControls(p)
        controls.visibility = View.VISIBLE
        ui.removeCallbacks(hideControls)
        ui.postDelayed(hideControls, 4000)
    }

    private fun flashHint(t: String) {
        seekHint.text = t
        seekHint.visibility = View.VISIBLE
        ui.removeCallbacks(hideHint)
        ui.postDelayed(hideHint, 1200)
    }

    private fun seek(d: Long) {
        val p = player ?: return
        val dur = p.duration
        var t = p.currentPosition + d
        if (t < 0) t = 0
        if (dur > 0 && t > dur - 500) t = dur - 500
        p.seekTo(t)
        flashHint(if (d > 0) "▶▶  +10s" else "◀◀  −10s")
        showControls()
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) { p.pause(); flashHint("❚❚  Pausado") } else { p.play(); flashHint("▶  Reproduzindo") }
        showControls()
    }

    // ---------- próximo episódio / próxima temporada ----------
    private fun currentEpisode(): Episode? {
        if (kind != K_SERIES) return null
        return Session.queue.firstOrNull { it.key == key }
    }

    private fun nextEpisode(): Episode? {
        if (kind != K_SERIES) return null
        val q = Session.queue
        val i = q.indexOfFirst { it.key == key }
        return if (i >= 0 && i + 1 < q.size) q[i + 1] else null
    }

    private fun checkNext(p: ExoPlayer) {
        if (kind != K_SERIES || nextDismissed || nextBtn.visibility == View.VISIBLE) return
        val dur = p.duration
        if (dur <= 0) return
        val left = dur - p.currentPosition
        val nx = nextEpisode()
        if (nx != null && left < 20_000 && p.currentPosition > 10_000) showNext(nx, false)
    }

    private fun showNext(nx: Episode, ended: Boolean) {
        val cur = currentEpisode()
        if (cur != null && nx.season > cur.season) {
            nextBtn.text = "▶  Pular para Temporada " + nx.season + " (E" + nx.num + ")"
        } else {
            nextBtn.text = "▶  Próximo episódio  (T" + nx.season + " E" + nx.num + ")"
        }
        nextBtn.visibility = View.VISIBLE
        nextBtn.requestFocus()
        if (ended && countdown < 0) {
            countdown = 5
            ui.post(countRun)
        }
    }

    private fun hideNext() {
        countdown = -1
        ui.removeCallbacks(countRun)
        nextBtn.visibility = View.GONE
    }

    private fun playNext() {
        if (isAdvancing) return
        val e = nextEpisode() ?: return
        isAdvancing = true
        save()
        hideNext()
        key = e.key
        title = Session.queueTitle + " – T" + e.season + " E" + e.num
        poster = e.poster.ifEmpty { Session.queuePoster }
        url = e.url
        titleTv.text = title
        buildCands()
        nextDismissed = false
        val pos = Store.getPos(this, key)
        player?.let { startCand(it, if (pos > 10_000) pos else C.TIME_UNSET) }
        flashHint("▶  " + title)
        ui.postDelayed({ isAdvancing = false }, 600)
    }

    // ---------- canais ao vivo ----------
    private fun liveList(): List<Item> =
        Session.liveGroups().firstOrNull { it.first == grp }?.second ?: Session.catalog?.live ?: emptyList()

    private fun zap(d: Int) {
        val list = liveList()
        if (list.isEmpty()) return
        var i = list.indexOfFirst { it.key == key }
        i = if (i < 0) 0 else (i + d + list.size) % list.size
        playItem(list[i])
    }

    private fun playItem(x: Item) {
        key = x.key
        title = x.title
        poster = x.poster
        url = x.url
        kind = x.kind
        bufferingTicks = 0
        retryCount = 0
        buildCands()
        err.visibility = View.GONE
        player?.let { startCand(it, C.TIME_UNSET) }
        showBanner()
    }

    private fun showBanner() {
        val list = liveList()
        val n = list.indexOfFirst { it.key == key } + 1
        chanBanner.text = (if (n > 0) "$n   " else "") + title
        chanBanner.visibility = View.VISIBLE
        ui.removeCallbacks(hideBanner)
        ui.postDelayed(hideBanner, 3000)
    }

    private fun openChannelPanel() {
        val groups = Session.liveGroups()
        if (groups.isEmpty()) return
        var gi = groups.indexOfFirst { it.first == grp }
        if (gi < 0) gi = 0
        panelGroup = gi
        catAd.setItems(groups.map { it.first }, gi)
        fillChannels(gi)
        chanPanel.visibility = View.VISIBLE
        catList.scrollToPosition(gi)
        val ci = groups[gi].second.indexOfFirst { it.key == key }.coerceAtLeast(0)
        chList.scrollToPosition(ci)
        chList.postDelayed({
            val v = chList.findViewHolderForAdapterPosition(ci)?.itemView ?: chList.getChildAt(0)
            v?.requestFocus()
        }, 200)
    }

    private fun fillChannels(gi: Int) {
        val groups = Session.liveGroups()
        if (gi !in groups.indices) return
        val list = groups[gi].second
        chAd.setItems(list.map { it.title }, list.indexOfFirst { it.key == key })
    }

    private fun chooseChannel(i: Int) {
        val groups = Session.liveGroups()
        if (panelGroup !in groups.indices) return
        val list = groups[panelGroup].second
        if (i !in list.indices) return
        grp = groups[panelGroup].first
        playItem(list[i])
        closePanels()
    }

    // ---------- opções: qualidade, legendas, áudio, velocidade, tela, anti-travamento ----------
    private val modes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)
    private val modeNames = listOf("Ajustar (barras pretas)", "Preencher (corta as bordas)", "Esticar (ocupa a tela toda)")

    private fun closePanels() {
        optionsPanel.visibility = View.GONE
        chanPanel.visibility = View.GONE
        view.requestFocus()
    }

    private fun showMenu(head: String, items: List<Pair<String, () -> Unit>>) {
        optionsPanel.visibility = View.VISIBLE
        optionsBox.removeAllViews()
        optionsBox.addView(Ui.text(this, head, 20f, true, Color.WHITE))
        var first: View? = null
        for ((label, act) in items) {
            val b = Ui.btn(this, label) { act() }
            b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            optionsBox.addView(b, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@PlayerActivity, 6f) })
            if (first == null) first = b
        }
        val f0 = first
        f0?.post { f0.requestFocus() }
    }

    private class Trk(val g: Tracks.Group, val i: Int, val f: Format)

    private fun tracksOf(type: Int): List<Trk> {
        val out = ArrayList<Trk>()
        val t = player?.currentTracks ?: return out
        for (g in t.groups) {
            if (g.type != type) continue
            for (i in 0 until g.length) if (g.isTrackSupported(i)) out.add(Trk(g, i, g.getTrackFormat(i)))
        }
        return out
    }

    private fun hasOverride(type: Int): Boolean {
        val p = player ?: return false
        return p.trackSelectionParameters.overrides.values.any { it.type == type }
    }

    private fun mark(on: Boolean) = if (on) "✓  " else "     "

    private fun langName(f: Format, n: Int): String {
        val l = f.language
        val base = if (l != null && l != "und") Locale(l).displayLanguage.replaceFirstChar { it.uppercase() } else ""
        val lab = f.label ?: ""
        return when {
            lab.isNotEmpty() && base.isNotEmpty() && !lab.contains(base, true) -> "$base ($lab)"
            lab.isNotEmpty() -> lab
            base.isNotEmpty() -> base
            else -> "Faixa $n"
        }
    }

    private fun setTrack(t: Trk) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(t.g.type, false)
            .setOverrideForType(TrackSelectionOverride(t.g.mediaTrackGroup, t.i))
            .build()
        closePanels()
    }

    private fun autoTrack(type: Int) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, false)
            .build()
        closePanels()
    }

    private fun disableTrack(type: Int) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, true)
            .build()
        closePanels()
    }

    private fun videoMenu(): List<Pair<String, () -> Unit>> {
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add(Pair(mark(!hasOverride(C.TRACK_TYPE_VIDEO)) + "Automática", { autoTrack(C.TRACK_TYPE_VIDEO) }))
        val seen = HashSet<Int>()
        for (t in tracksOf(C.TRACK_TYPE_VIDEO).sortedByDescending { it.f.height }) {
            if (t.f.height <= 0 || !seen.add(t.f.height)) continue
            val on = hasOverride(C.TRACK_TYPE_VIDEO) && t.g.isTrackSelected(t.i)
            items.add(Pair(mark(on) + t.f.height + "p", { setTrack(t) }))
        }
        if (items.size == 1) items.add(Pair("     Este vídeo só tem uma qualidade", { closePanels() }))
        return items
    }

    private fun subtitleMenu(): List<Pair<String, () -> Unit>> {
        val p = player
        val items = ArrayList<Pair<String, () -> Unit>>()
        val off = p != null && p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val list = tracksOf(C.TRACK_TYPE_TEXT)
        val anyOn = list.any { it.g.isTrackSelected(it.i) }
        items.add(Pair(mark(off || !anyOn) + "Desligadas", { disableTrack(C.TRACK_TYPE_TEXT) }))
        for ((n, t) in list.withIndex()) {
            items.add(Pair(mark(!off && t.g.isTrackSelected(t.i)) + langName(t.f, n + 1), { setTrack(t) }))
        }
        if (list.isEmpty()) items.add(Pair("     Este vídeo não tem legendas", { closePanels() }))
        return items
    }

    private fun audioMenu(): List<Pair<String, () -> Unit>> {
        val items = ArrayList<Pair<String, () -> Unit>>()
        val list = tracksOf(C.TRACK_TYPE_AUDIO)
        for ((n, t) in list.withIndex()) {
            items.add(Pair(mark(t.g.isTrackSelected(t.i)) + langName(t.f, n + 1), { setTrack(t) }))
        }
        if (list.isEmpty()) items.add(Pair("     Só uma faixa de áudio", { closePanels() }))
        return items
    }

    private fun speedMenu(): List<Pair<String, () -> Unit>> {
        val cur = player?.playbackParameters?.speed ?: 1f
        val items = ArrayList<Pair<String, () -> Unit>>()
        for (v in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)) {
            items.add(Pair(mark(Math.abs(cur - v) < 0.01f) + v + "x", { player?.setPlaybackSpeed(v); closePanels() }))
        }
        return items
    }

    private fun aspectMenu(): List<Pair<String, () -> Unit>> {
        val items = ArrayList<Pair<String, () -> Unit>>()
        for ((i, n) in modeNames.withIndex()) {
            items.add(Pair(mark(i == aspect) + n, { aspect = i; view.resizeMode = modes[i]; closePanels() }))
        }
        return items
    }

    private fun openOptions() {
        val items = ArrayList<Pair<String, () -> Unit>>()
        val vt = tracksOf(C.TRACK_TYPE_VIDEO)
        val sel = vt.firstOrNull { it.g.isTrackSelected(it.i) }
        val q = if (!hasOverride(C.TRACK_TYPE_VIDEO)) "Automática" else (if (sel != null) sel.f.height.toString() + "p" else "—")
        items.add(Pair("Qualidade: $q", { showMenu("Qualidade", videoMenu()) }))
        items.add(Pair("Legendas", { showMenu("Legendas", subtitleMenu()) }))
        items.add(Pair("Áudio", { showMenu("Áudio", audioMenu()) }))
        if (kind == K_LIVE) {
            val af = if (Store.antiFreeze(this)) "LIGADO" else "DESLIGADO"
            items.add(Pair("Anti-travamento: $af", {
                val novo = !Store.antiFreeze(this)
                Store.setAntiFreeze(this, novo)
                closePanels()
                flashHint(if (novo) "Anti-travamento LIGADO" else "Anti-travamento DESLIGADO")
            }))
            items.add(Pair("Reconectar canal agora", {
                closePanels()
                reconnectLiveStream()
            }))
        } else {
            val sp = player?.playbackParameters?.speed ?: 1f
            items.add(Pair("Velocidade: " + sp + "x", { showMenu("Velocidade", speedMenu()) }))
        }
        items.add(Pair("Proporção da tela: " + modeNames[aspect].substringBefore(" ("), { showMenu("Proporção da tela", aspectMenu()) }))
        items.add(Pair("Fechar", { closePanels() }))
        showMenu("Opções", items)
    }

    // ---------- teclas do controle remoto ----------
    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        val code = ev.keyCode
        val down = ev.action == KeyEvent.ACTION_DOWN

        if (optionsPanel.visibility == View.VISIBLE || chanPanel.visibility == View.VISIBLE) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_MENU) {
                if (down) closePanels()
                return true
            }
            return super.dispatchKeyEvent(ev)
        }

        if (nextBtn.visibility == View.VISIBLE) {
            if (code == KeyEvent.KEYCODE_BACK) {
                if (down) { nextDismissed = true; hideNext() }
                return true
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (down) playNext()
                return true
            }
        }

        val handled = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> true
            else -> false
        }
        if (!handled) return super.dispatchKeyEvent(ev)
        if (!down) return true

        val live = kind == K_LIVE
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> if (!live) seek(-10_000)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (!live) seek(10_000)
            KeyEvent.KEYCODE_DPAD_UP -> if (live) zap(-1) else openOptions()
            KeyEvent.KEYCODE_DPAD_DOWN -> if (live) zap(1) else showControls()
            KeyEvent.KEYCODE_MENU -> openOptions()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> togglePlay()
            else -> if (live) openChannelPanel() else togglePlay()
        }
        return true
    }
}
