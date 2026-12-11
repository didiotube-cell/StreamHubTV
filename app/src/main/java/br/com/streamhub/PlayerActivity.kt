package br.com.streamhub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.view.TextureView
import androidx.media3.exoplayer.SeekParameters
import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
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
import coil.load
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lista simples de textos focáveis (categorias e canais dentro do player). */
class TextRowAdapter(
    private var n: Int,
    private var textOf: (Int) -> String,
    private val onClick: (Int) -> Unit,
    private val onFocus: ((Int) -> Unit)?
) : RecyclerView.Adapter<TextRowAdapter.VH>() {

    class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

    var sel = -1

    fun setItems(count: Int, text: (Int) -> String, s: Int) {
        n = count
        textOf = text
        sel = s
        notifyDataSetChanged()
    }

    override fun getItemCount() = n

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val c = parent.context
        val tv = TextView(c)
        tv.textSize = 17f
        tv.maxLines = 1
        tv.ellipsize = android.text.TextUtils.TruncateAt.END
        tv.gravity = Gravity.CENTER_VERTICAL
        tv.setPadding(Ui.dp(c, 16f), Ui.dp(c, 11f), Ui.dp(c, 14f), Ui.dp(c, 11f))
        tv.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(0, Ui.dp(c, 3f), 0, Ui.dp(c, 3f)) }
        tv.isFocusable = true
        tv.isClickable = true
        val vh = VH(tv)
        tv.setOnFocusChangeListener { _, f ->
            if (f) {
                val p = vh.adapterPosition
                if (p != RecyclerView.NO_POSITION) onFocus?.invoke(p)
            }
        }
        return vh
    }

    override fun onBindViewHolder(h: VH, i: Int) {
        val c = h.tv.context
        val playing = i == sel
        h.tv.text = (if (playing) "▶  " else "") + textOf(i)
        h.tv.setTextColor(ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
            intArrayOf(0xFF111111.toInt(), if (playing) 0xFFFFD54F.toInt() else Color.WHITE)))
        h.tv.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), ProfileUi.shape(c, 0xFFFFFFFF.toInt(), 14f, Color.WHITE, 2f))
            addState(intArrayOf(), ProfileUi.shape(c, if (playing) 0x26FFD54F else 0x12FFFFFF, 14f))
        }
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
    private lateinit var controls: FrameLayout
    private lateinit var infoLabel: TextView
    private lateinit var epTv: TextView
    private lateinit var plotTv: TextView
    private lateinit var pausedTv: TextView
    private lateinit var btnRow: LinearLayout
    private lateinit var btnWrap: FrameLayout
    private lateinit var topInfo: LinearLayout
    private lateinit var epPanel: FrameLayout
    private lateinit var epSub: TextView
    private lateinit var epList: RecyclerView
    private lateinit var pauseTag: LinearLayout
    private lateinit var tagTitle: TextView
    private lateinit var tagEp: TextView
    private val pauseInfoRun = Runnable { if (player?.playWhenReady == false) showPauseInfo() }
    private lateinit var epBtn: View
    private var btnMode = false
    private lateinit var titleTv: TextView
    private lateinit var curTv: TextView
    private lateinit var durTv: TextView
    private lateinit var seekBar: ProgressBar
    private lateinit var seekHint: TextView
    private lateinit var rootHost: FrameLayout
    // faixa de miniaturas ao adiantar/voltar (estilo Netflix)
    private lateinit var scrubStrip: LinearLayout
    private val scrubItems = ArrayList<FrameLayout>()
    private val scrubImgs = ArrayList<ImageView>()
    private val scrubTimes = ArrayList<TextView>()
    private var scrubbing = false
    private var scrubTarget = 0L
    private var scrubDir = 1
    private var thumbs: ScrubThumbs? = null
    private var thumbsUrl = ""
    private val commitScrubRun = Runnable { commitScrub() }
    private var scrubOrigin = 0L
    private var scrubWasPlaying = false
    private var seekBusy = false
    private var soughtPos = -1L
    private var sweeping = false
    private val frameRun = Runnable { frameReady() }
    private val sweepRun = Runnable { sweepNext() }
    private lateinit var chanBanner: TextView
    private lateinit var liveBar: LinearLayout
    private lateinit var liveLogo: ImageView
    private lateinit var liveName: TextView
    private lateinit var liveNum: TextView
    private lateinit var liveTech: TextView
    private lateinit var liveNow: TextView
    private lateinit var liveNext: TextView
    private lateinit var liveClock: TextView
    private lateinit var liveProgRow: LinearLayout
    private lateinit var liveProg: ProgressBar
    private lateinit var liveStart: TextView
    private lateinit var liveEnd: TextView
    private val hm = SimpleDateFormat("HH:mm", Locale.getDefault())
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

    // "Você ainda está assistindo?": modo 1 (fim de episódio) e modo 2 (Modo Sono por minutos)
    private var sleepOn = false
    private var sleepLimitMs = 0L
    private var sleepElapsedMs = 0L
    private var stillDialog: android.app.Dialog? = null
    private var stillCount: TextView? = null
    private var stillRemain = 0
    private val ui = Net.ui
    private var switching = false
    private var retries = 0
    private var bufSince = 0L
    private var fillRun: Runnable = Runnable { }

    private val ticker = object : Runnable {
        override fun run() {
            val p = player
            if (p != null) {
                if (controls.visibility == View.VISIBLE) updateControls(p)
                tick++
                if (tick % 10 == 0) save()
                if (tick % 6 == 3 && kind != K_LIVE && p.isPlaying && !scrubbing) sampleFrame(p)
                checkNext(p)
                // canal ao vivo parado carregando por muito tempo: reconecta sozinho
                if (kind == K_LIVE && p.playbackState == Player.STATE_BUFFERING) {
                    val now = SystemClock.uptimeMillis()
                    if (bufSince == 0L) bufSince = now
                    else if (now - bufSince > 12000) { bufSince = 0L; idx = 0; startCand(p, C.TIME_UNSET) }
                } else bufSince = 0L
            }
            ui.postDelayed(this, 500)
        }
    }
    private val hideControls = Runnable { if (!btnMode && player?.playWhenReady != false) controls.visibility = View.GONE }
    private val hideHint = Runnable { seekHint.visibility = View.GONE }
    private val hideBanner = Runnable { chanBanner.visibility = View.GONE; liveBar.visibility = View.GONE }
    /** Modo Sono: conta só enquanto o vídeo está tocando e sem nenhum aviso aberto. */
    private val sleepRun = object : Runnable {
        override fun run() {
            val p = player
            if (sleepOn && p != null && stillDialog == null && p.isPlaying) {
                sleepElapsedMs += 1000
                if (sleepElapsedMs >= sleepLimitMs) {
                    sleepElapsedMs = 0
                    p.pause()
                    askStillWatching(2)
                }
            }
            ui.postDelayed(this, 1000)
        }
    }

    /** Contagem regressiva de 2 minutos do aviso. Sem resposta, encerra tudo. */
    private val stillRun = object : Runnable {
        override fun run() {
            if (stillDialog == null) return
            if (stillRemain <= 0) {
                closeStill()
                encerrarEDesligarTV()
                return
            }
            stillCount?.text = String.format(Locale.getDefault(), "%d:%02d", stillRemain / 60, stillRemain % 60)
            stillRemain--
            ui.postDelayed(this, 1000)
        }
    }

    private val countRun = object : Runnable {
        override fun run() {
            if (countdown < 0) return
            if (countdown == 0) { countdown = -1; playNext(); return }
            val e = nextEpisode()
            nextBtn.text = "▶  " + (if (e != null) nextLabel(e) else "Próximo episódio") + "  em " + countdown + "s"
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
        val pid = Session.info?.id ?: ""
        sleepOn = pid.isNotEmpty() && Store.sleepOn(this, pid)
        sleepLimitMs = Store.sleepMin(this, pid) * 60_000L
        kind = intent.getIntExtra("kind", K_MOVIE)
        buildCands()

        val root = FrameLayout(this)
        rootHost = root
        root.setBackgroundColor(Color.BLACK)
        view = layoutInflater.inflate(R.layout.player_texture, null) as PlayerView
        view.useController = false
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
        root.addView(view, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // tela de controle no estilo "Você está assistindo": título, sinopse, barra vermelha e botões
        controls = FrameLayout(this)
        topInfo = LinearLayout(this)
        topInfo.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xE0000000.toInt(), 0x00000000))
        topInfo.visibility = View.GONE
        topInfo.orientation = LinearLayout.VERTICAL
        topInfo.setPadding(Ui.dp(this, 48f), Ui.dp(this, 36f), Ui.dp(this, 48f), 0)
        infoLabel = Ui.text(this, "VOCÊ ESTÁ ASSISTINDO", 15f, true, 0xFFA3A3AB.toInt())
        infoLabel.letterSpacing = 0.04f
        topInfo.addView(infoLabel)
        titleTv = Ui.text(this, title, 40f, true, Color.WHITE)
        titleTv.maxLines = 2
        titleTv.setShadowLayer(8f, 0f, 3f, 0x99000000.toInt())
        topInfo.addView(titleTv, LinearLayout.LayoutParams(Ui.dp(this, 760f), Ui.WRAP))
        epTv = Ui.text(this, "", 22f, true, Color.WHITE)
        epTv.setPadding(0, Ui.dp(this, 10f), 0, 0)
        topInfo.addView(epTv, LinearLayout.LayoutParams(Ui.dp(this, 760f), Ui.WRAP))
        plotTv = Ui.text(this, "", 17f, false, 0xFFBDBDC5.toInt())
        plotTv.maxLines = 3
        plotTv.setPadding(0, Ui.dp(this, 12f), 0, 0)
        topInfo.addView(plotTv, LinearLayout.LayoutParams(Ui.dp(this, 640f), Ui.WRAP))
        controls.addView(topInfo, FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 340f), Gravity.TOP))

        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.VERTICAL
        bottom.setPadding(Ui.dp(this, 48f), Ui.dp(this, 46f), Ui.dp(this, 48f), Ui.dp(this, 22f))
        bottom.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xF0000000.toInt()))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        curTv = Ui.text(this, "0:00", 16f, false, 0xFFC9C9D0.toInt())
        row.addView(curTv)
        val red = 0xFFE50914.toInt()
        val sb = SeekBar(this)
        sb.max = 1000
        sb.isFocusable = false
        sb.isClickable = false
        sb.splitTrack = false
        sb.progressTintList = ColorStateList.valueOf(red)
        sb.progressBackgroundTintList = ColorStateList.valueOf(0x55FFFFFF)
        sb.thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(red)
            setSize(Ui.dp(this@PlayerActivity, 15f), Ui.dp(this@PlayerActivity, 15f))
        }
        sb.setPadding(Ui.dp(this, 8f), 0, Ui.dp(this, 8f), 0)
        seekBar = sb
        row.addView(sb, LinearLayout.LayoutParams(0, Ui.dp(this, 26f), 1f).apply {
            setMargins(Ui.dp(this@PlayerActivity, 10f), 0, Ui.dp(this@PlayerActivity, 10f), 0)
        })
        durTv = Ui.text(this, "--", 16f, false, 0xFFC9C9D0.toInt())
        row.addView(durTv)
        bottom.addView(row)

        // botões: proporção da tela, áudio e legendas, qualidade, episódios  (▼ entra nos botões)
        btnWrap = FrameLayout(this)
        btnWrap.visibility = View.GONE
        btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.gravity = Gravity.CENTER
        btnRow.addView(playerBtn(R.drawable.si_grid, "Proporção da tela") { showMenu("Proporção da tela", aspectMenu()) })
        btnRow.addView(playerBtn(R.drawable.si_cc, "Áudio e legendas") {
            showMenu("Áudio e legendas", listOf(
                Pair("Áudio", { showMenu("Áudio", audioMenu()) }),
                Pair("Legendas", { showMenu("Legendas", subtitleMenu()) })
            ))
        })
        btnRow.addView(playerBtn(R.drawable.si_settings, "Qualidade") { showMenu("Qualidade", videoMenu()) })
        epBtn = playerBtn(R.drawable.si_list, "Episódios") { showEpisodePanel() }
        epBtn.visibility = if (kind == K_SERIES && Session.queue.isNotEmpty()) View.VISIBLE else View.GONE
        btnRow.addView(epBtn)
        btnWrap.addView(btnRow, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))
        bottom.addView(btnWrap, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@PlayerActivity, 6f) })
        val hint = Ui.text(this, "◀ ▶ voltam/avançam 10s     OK pausa     ▼ ▼ opções da tela, áudio e qualidade", 12f, false, 0xFF8E8E96.toInt())
        pausedTv = Ui.text(this, "Pausado", 15f, false, 0xFFA3A3AB.toInt())
        val infoRow = FrameLayout(this)
        infoRow.setPadding(0, Ui.dp(this, 8f), 0, 0)
        infoRow.addView(hint, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))
        infoRow.addView(pausedTv, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.END or Gravity.CENTER_VERTICAL))
        bottom.addView(infoRow, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        controls.addView(bottom, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
        // quadrinhos do filme acima da barra vermelha: o do meio (com borda branca) é onde você vai cair
        scrubStrip = LinearLayout(this)
        scrubStrip.orientation = LinearLayout.HORIZONTAL
        scrubStrip.gravity = Gravity.CENTER
        scrubStrip.visibility = View.GONE
        for (k in 0 until 5) {
            val center = k == 2
            val w = Ui.dp(this, if (center) 214f else 150f)
            val h = Ui.dp(this, if (center) 120f else 84f)
            val item = FrameLayout(this)
            item.background = GradientDrawable().apply {
                setColor(0xFF1B1D24.toInt())
                cornerRadius = Ui.dp(this@PlayerActivity, 10f).toFloat()
            }
            item.clipToOutline = true
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            item.addView(iv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            val tm = Ui.text(this, "", if (center) 14f else 11f, true, Color.WHITE)
            tm.setShadowLayer(6f, 0f, 1f, 0xFF000000.toInt())
            tm.setPadding(Ui.dp(this, 8f), 0, Ui.dp(this, 8f), Ui.dp(this, 5f))
            item.addView(tm, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.START))
            if (center) item.foreground = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = Ui.dp(this@PlayerActivity, 10f).toFloat()
                setStroke(Ui.dp(this@PlayerActivity, 3f), Color.WHITE)
            }
            scrubItems.add(item)
            scrubImgs.add(iv)
            scrubTimes.add(tm)
            scrubStrip.addView(item, LinearLayout.LayoutParams(w, h).apply {
                leftMargin = Ui.dp(this@PlayerActivity, 6f); rightMargin = Ui.dp(this@PlayerActivity, 6f)
            })
        }
        controls.addView(scrubStrip, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM).apply {
            bottomMargin = Ui.dp(this@PlayerActivity, 112f)
        })
        // etiqueta embaixo à esquerda: assim que pausa, mostra a série e o episódio (some depois de 10 s)
        pauseTag = LinearLayout(this)
        pauseTag.orientation = LinearLayout.VERTICAL
        pauseTag.setPadding(Ui.dp(this, 16f), Ui.dp(this, 10f), Ui.dp(this, 18f), Ui.dp(this, 10f))
        pauseTag.background = Ui.rect(this, 0xAA000000.toInt(), 10f)
        tagTitle = Ui.text(this, "", 20f, true, Color.WHITE)
        tagTitle.maxLines = 1
        tagTitle.maxWidth = Ui.dp(this, 520f)
        tagTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        tagEp = Ui.text(this, "", 15f, false, 0xFFD0D0D8.toInt())
        tagEp.maxLines = 1
        tagEp.maxWidth = Ui.dp(this, 520f)
        tagEp.ellipsize = android.text.TextUtils.TruncateAt.END
        pauseTag.addView(tagTitle)
        pauseTag.addView(tagEp)
        pauseTag.visibility = View.GONE
        controls.addView(pauseTag, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.START).apply {
            setMargins(Ui.dp(this@PlayerActivity, 48f), 0, 0, Ui.dp(this@PlayerActivity, 118f))
        })
        controls.visibility = View.GONE
        root.addView(controls, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        fillInfo()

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

        // painel de INFORMAÇÕES do canal ao vivo (1x OK): cartão de vidro escuro com logo, número, programa, horário e qualidade/áudio
        liveBar = LinearLayout(this)
        liveBar.orientation = LinearLayout.VERTICAL
        liveBar.setPadding(Ui.dp(this, 26f), Ui.dp(this, 22f), Ui.dp(this, 26f), Ui.dp(this, 16f))
        liveBar.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xF2171B24.toInt(), 0xEA0B0D12.toInt())).apply {
            cornerRadius = Ui.dp(this@PlayerActivity, 26f).toFloat()
            setStroke(Ui.dp(this@PlayerActivity, 1f).coerceAtLeast(1), 0x33FFFFFF)
        }
        val liveTop = LinearLayout(this)
        liveTop.orientation = LinearLayout.HORIZONTAL
        liveTop.gravity = Gravity.CENTER_VERTICAL
        liveLogo = ImageView(this)
        liveLogo.scaleType = ImageView.ScaleType.FIT_CENTER
        liveLogo.setPadding(Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f))
        liveLogo.background = ProfileUi.shape(this, 0x22FFFFFF, 18f)
        liveTop.addView(liveLogo, LinearLayout.LayoutParams(Ui.dp(this, 92f), Ui.dp(this, 92f)))
        val liveMid = LinearLayout(this)
        liveMid.orientation = LinearLayout.VERTICAL
        liveMid.setPadding(Ui.dp(this, 22f), 0, Ui.dp(this, 22f), 0)
        val nameRow = LinearLayout(this)
        nameRow.orientation = LinearLayout.HORIZONTAL
        nameRow.gravity = Gravity.CENTER_VERTICAL
        liveNum = Ui.text(this, "", 16f, true, 0xFF111111.toInt())
        liveNum.setPadding(Ui.dp(this, 12f), Ui.dp(this, 3f), Ui.dp(this, 12f), Ui.dp(this, 3f))
        liveNum.background = ProfileUi.shape(this, 0xFFFFD60A.toInt(), 12f)
        nameRow.addView(liveNum)
        liveName = Ui.text(this, "", 24f, true, Color.WHITE)
        liveName.maxLines = 1
        liveName.ellipsize = android.text.TextUtils.TruncateAt.END
        liveName.setPadding(Ui.dp(this, 12f), 0, 0, 0)
        nameRow.addView(liveName, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        liveNow = Ui.text(this, "", 18f, true, 0xFFE6E6E6.toInt())
        liveNow.maxLines = 1
        liveNow.ellipsize = android.text.TextUtils.TruncateAt.END
        liveProgRow = LinearLayout(this)
        liveProgRow.orientation = LinearLayout.HORIZONTAL
        liveProgRow.gravity = Gravity.CENTER_VERTICAL
        liveStart = Ui.text(this, "", 13f, true, 0xFFC9C9D0.toInt())
        liveProg = Ui.progressBar(this)
        liveEnd = Ui.text(this, "", 13f, true, 0xFFC9C9D0.toInt())
        liveProgRow.addView(liveStart)
        liveProgRow.addView(liveProg, LinearLayout.LayoutParams(0, Ui.dp(this, 5f), 1f).apply {
            setMargins(Ui.dp(this@PlayerActivity, 10f), 0, Ui.dp(this@PlayerActivity, 10f), 0)
        })
        liveProgRow.addView(liveEnd)
        liveProgRow.visibility = View.GONE
        liveMid.addView(nameRow)
        liveMid.addView(liveNow, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@PlayerActivity, 6f) })
        liveMid.addView(liveProgRow, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@PlayerActivity, 8f) })
        liveTop.addView(liveMid, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val liveRight = LinearLayout(this)
        liveRight.orientation = LinearLayout.VERTICAL
        liveClock = Ui.text(this, "", 14f, true, 0xFFC9C9D0.toInt())
        liveClock.gravity = Gravity.END
        val nextLbl = Ui.text(this, "A SEGUIR", 11f, true, 0xFFFFD60A.toInt())
        nextLbl.setPadding(0, Ui.dp(this, 8f), 0, 0)
        liveNext = Ui.text(this, "", 16f, false, Color.WHITE)
        liveNext.maxLines = 2
        liveNext.ellipsize = android.text.TextUtils.TruncateAt.END
        liveRight.addView(liveClock)
        liveRight.addView(nextLbl)
        liveRight.addView(liveNext)
        liveTop.addView(liveRight, LinearLayout.LayoutParams(Ui.dp(this, 280f), Ui.WRAP))
        liveBar.addView(liveTop)
        val liveFoot = LinearLayout(this)
        liveFoot.orientation = LinearLayout.HORIZONTAL
        liveFoot.gravity = Gravity.CENTER_VERTICAL
        liveTech = Ui.text(this, "", 13f, true, Color.WHITE)
        liveTech.setPadding(Ui.dp(this, 14f), Ui.dp(this, 5f), Ui.dp(this, 14f), Ui.dp(this, 5f))
        liveTech.background = ProfileUi.shape(this, 0x2AFFFFFF, 14f)
        liveFoot.addView(liveTech)
        val liveHint = Ui.text(this, "▲ ▼ trocar canal      OK lista de canais      VOLTAR fecha", 12f, false, 0xFFA9ADB8.toInt())
        liveHint.gravity = Gravity.END
        liveFoot.addView(liveHint, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        liveBar.addView(liveFoot, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@PlayerActivity, 14f) })
        liveBar.visibility = View.GONE
        root.addView(liveBar, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM).apply {
            setMargins(Ui.dp(this@PlayerActivity, 36f), 0, Ui.dp(this@PlayerActivity, 36f), Ui.dp(this@PlayerActivity, 28f))
        })

        // painel de opções
        optionsPanel = ScrollView(this)
        optionsPanel.setBackgroundColor(0xEE101014.toInt())
        optionsBox = LinearLayout(this)
        optionsBox.orientation = LinearLayout.VERTICAL
        optionsBox.setPadding(Ui.dp(this, 20f), Ui.dp(this, 24f), Ui.dp(this, 20f), Ui.dp(this, 24f))
        optionsPanel.addView(optionsBox)
        optionsPanel.visibility = View.GONE
        root.addView(optionsPanel, FrameLayout.LayoutParams(Ui.dp(this, 360f), Ui.MATCH, Gravity.END))

        // painel lateral de episódios (miniatura, nome, assistido / reproduzindo)
        epPanel = FrameLayout(this)
        epPanel.background = Ui.rect(this, 0xF21C1D22.toInt(), 22f)
        val epCol = LinearLayout(this)
        epCol.orientation = LinearLayout.VERTICAL
        epCol.setPadding(Ui.dp(this, 18f), Ui.dp(this, 18f), Ui.dp(this, 18f), Ui.dp(this, 10f))
        epCol.addView(Ui.text(this, "Episódios", 22f, true, Color.WHITE))
        epSub = Ui.text(this, "", 13f, false, 0xFFA3A3AB.toInt())
        epSub.setPadding(0, Ui.dp(this, 2f), 0, Ui.dp(this, 10f))
        epCol.addView(epSub)
        epList = RecyclerView(this)
        epList.layoutManager = LinearLayoutManager(this)
        epList.itemAnimator = null
        epList.clipToPadding = false
        epCol.addView(epList, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        epPanel.addView(epCol, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        epPanel.visibility = View.GONE
        root.addView(epPanel, FrameLayout.LayoutParams(Ui.dp(this, 390f), Ui.MATCH, Gravity.END).apply {
            setMargins(0, Ui.dp(this@PlayerActivity, 14f), Ui.dp(this@PlayerActivity, 14f), Ui.dp(this@PlayerActivity, 14f))
        })

        // MENU DE CANAIS dentro do player (2x OK): vidro escuro, categorias | canais, tudo navegável pelo D-pad
        chanPanel = LinearLayout(this)
        chanPanel.orientation = LinearLayout.HORIZONTAL
        chanPanel.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xF4151922.toInt(), 0xEC0A0C11.toInt())).apply {
            cornerRadius = Ui.dp(this@PlayerActivity, 26f).toFloat()
            setStroke(Ui.dp(this@PlayerActivity, 1f).coerceAtLeast(1), 0x33FFFFFF)
        }
        chanPanel.setPadding(Ui.dp(this, 16f), Ui.dp(this, 18f), Ui.dp(this, 16f), Ui.dp(this, 14f))
        catAd = TextRowAdapter(0, { "" }, { chList.getChildAt(0)?.requestFocus() }, { p ->
            if (p != panelGroup) {
                panelGroup = p
                ui.removeCallbacks(fillRun)
                fillRun = Runnable { fillChannels(p) }
                ui.postDelayed(fillRun, 250)
            }
        })
        chAd = TextRowAdapter(0, { "" }, { i -> chooseChannel(i) }, null)
        catList = RecyclerView(this)
        catList.layoutManager = LinearLayoutManager(this)
        catList.adapter = catAd
        catList.itemAnimator = null
        catList.clipToPadding = false
        chList = RecyclerView(this)
        chList.layoutManager = LinearLayoutManager(this)
        chList.adapter = chAd
        chList.itemAnimator = null
        chList.clipToPadding = false
        val catCol = LinearLayout(this)
        catCol.orientation = LinearLayout.VERTICAL
        catCol.addView(Ui.text(this, "CATEGORIAS", 12f, true, 0xFFFFD60A.toInt()).apply { setPadding(Ui.dp(this@PlayerActivity, 8f), 0, 0, Ui.dp(this@PlayerActivity, 8f)) })
        catCol.addView(catList, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        val chCol = LinearLayout(this)
        chCol.orientation = LinearLayout.VERTICAL
        chCol.addView(Ui.text(this, "CANAIS", 12f, true, 0xFFFFD60A.toInt()).apply { setPadding(Ui.dp(this@PlayerActivity, 8f), 0, 0, Ui.dp(this@PlayerActivity, 8f)) })
        chCol.addView(chList, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        chCol.addView(Ui.text(this, "OK troca de canal      VOLTAR fecha", 12f, false, 0xFFA9ADB8.toInt()).apply { setPadding(Ui.dp(this@PlayerActivity, 8f), Ui.dp(this@PlayerActivity, 8f), 0, 0) })
        chanPanel.addView(catCol, LinearLayout.LayoutParams(Ui.dp(this, 190f), Ui.MATCH))
        chanPanel.addView(chCol, LinearLayout.LayoutParams(Ui.dp(this, 310f), Ui.MATCH).apply { leftMargin = Ui.dp(this@PlayerActivity, 12f) })
        chanPanel.visibility = View.GONE
        root.addView(chanPanel, FrameLayout.LayoutParams(Ui.dp(this, 560f), Ui.MATCH, Gravity.START).apply {
            setMargins(Ui.dp(this@PlayerActivity, 16f), Ui.dp(this@PlayerActivity, 16f), 0, Ui.dp(this@PlayerActivity, 16f))
        })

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
        if (url.contains("/live/") && url.endsWith(".m3u8")) {
            // .ts começa a tocar bem mais rápido que .m3u8
            cands.add(MediaItem.fromUri(url.removeSuffix(".m3u8") + ".ts"))
            cands.add(MediaItem.fromUri(url))
        } else cands.add(MediaItem.fromUri(url))
        if (kind == K_LIVE) cands.add(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
    }

    override fun onStart() {
        super.onStart()
        initPlayer()
    }

    override fun onResume() {
        super.onResume()
        // licença vencida/bloqueada com o vídeo rodando: para o vídeo na hora e volta para a tela de bloqueio
        LicenseGuard.start(this) { release(); LicenseGuard.kick(this) }
    }

    override fun onPause() {
        super.onPause()
        LicenseGuard.stop(this)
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
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(25000)
        val lc = when {
            kind == K_LIVE && Store.antiFreeze(this) -> DefaultLoadControl.Builder().setBufferDurationsMs(30000, 60000, 3000, 6000).build()
            kind == K_LIVE -> DefaultLoadControl.Builder().setBufferDurationsMs(6000, 30000, 700, 2500).build()
            else -> DefaultLoadControl.Builder().setBufferDurationsMs(15000, 60000, 1000, 3000).build()
        }
        val p = ExoPlayer.Builder(this).setLoadControl(lc).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (idx + 1 < cands.size) {
                    idx++
                    startCand(p, C.TIME_UNSET)
                } else if (kind == K_LIVE && retries < 5) {
                    retries++
                    idx = 0
                    err.text = "Reconectando…"
                    err.visibility = View.VISIBLE
                    ui.postDelayed({ if (player === p) startCand(p, C.TIME_UNSET) }, 1200)
                } else {
                    err.text = "Não foi possível reproduzir.\n" + (error.message ?: "")
                    err.visibility = View.VISIBLE
                }
            }

            override fun onRenderedFirstFrame() {
                onVideoFrame()
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (kind == K_LIVE && liveBar.visibility == View.VISIBLE) liveTech.text = techText()
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) { err.visibility = View.GONE; retries = 0 }
                if (state == Player.STATE_ENDED && kind != K_LIVE) {
                    save()
                    val nx = nextEpisode()
                    // último episódio da última temporada: a série fica "Concluída" neste perfil
                    if (kind == K_SERIES && nx == null && Session.queueKey.isNotEmpty()) {
                        Store.setSeriesDone(this@PlayerActivity, Session.info?.id ?: "", Session.queueKey, true)
                        Session.dirty = true
                    }
                    if (nx != null && !nextDismissed) {
                        hideNext()
                        askStillWatching(1)
                    } else finish()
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
        ui.removeCallbacks(sleepRun)
        ui.postDelayed(sleepRun, 1000)
        if (kind == K_LIVE) showBanner()
    }

    private fun startCand(p: ExoPlayer, pos: Long) {
        p.setMediaItem(cands[idx], pos)
        p.prepare()
        p.playWhenReady = true
    }

    private fun release() {
        ui.removeCallbacks(ticker)
        ui.removeCallbacks(countRun)
        ui.removeCallbacks(pauseInfoRun)
        ui.removeCallbacks(sleepRun)
        closeStill()
        ui.removeCallbacks(commitScrubRun)
        ui.removeCallbacks(frameRun)
        ui.removeCallbacks(sweepRun)
        scrubbing = false
        seekBusy = false
        thumbs?.close()
        thumbs = null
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
            // série: o "Continuar assistindo" passa a mostrar o próximo episódio
            val nx = nextEpisode()
            if (nx != null) {
                Store.putHist(this, Hist(nx.key, Session.queueTitle + " – T" + nx.season + " E" + nx.num, Session.queuePoster,
                    nx.url, K_SERIES, 1000L, 0L, System.currentTimeMillis(), Session.queueKey))
            }
            Session.dirty = true
            return
        }
        if (pos < 10_000) return
        val sk = if (kind == K_SERIES) Session.queueKey else ""
        Store.putHist(this, Hist(key, title, poster, url, kind, pos, if (dur > 0) dur else 0L, System.currentTimeMillis(), sk))
        Store.setWatched(this, key, false)
        Session.dirty = true
    }

    // ---------- barra de controle ----------
    private fun updateControls(p: ExoPlayer) {
        pausedTv.visibility = if (!p.playWhenReady) View.VISIBLE else View.INVISIBLE
        val pos = if (scrubbing) scrubTarget else p.currentPosition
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
        ui.postDelayed(hideHint, 900)
    }

    // ---------- adiantar / voltar com quadros reais do vídeo ----------
    private fun ensureThumbs(): ScrubThumbs {
        var t = thumbs
        if (t == null || thumbsUrl != url) {
            t?.close()
            t = ScrubThumbs()
            thumbs = t
            thumbsUrl = url
        }
        return t
    }

    /** Copia o quadro que está na tela agora (o vídeo usa TextureView, então dá para ler a imagem real). */
    private fun grabFrame(): Bitmap? {
        val tv = view.videoSurfaceView as? TextureView ?: return null
        if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return null
        val w = 384
        val h = (w.toFloat() * tv.height / tv.width).toInt().coerceAtLeast(1)
        val b = try { tv.getBitmap(w, h) } catch (e: Throwable) { null } ?: return null
        var sum = 0L
        var n = 0
        for (i in 1..6) for (j in 1..6) {
            val px = b.getPixel(b.width * i / 7, b.height * j / 7)
            sum += Color.red(px) + Color.green(px) + Color.blue(px)
            n += 3
        }
        return if (sum / n < 5) null else b   // totalmente preto = ainda não desenhou
    }

    /** Enquanto o filme passa, guarda um quadro de tempos em tempos (são os "quadros de trás" da faixa). */
    private fun sampleFrame(p: ExoPlayer) {
        val t = ensureThumbs()
        val pos = p.currentPosition
        if (t.has(pos)) return
        grabFrame()?.let { t.put(pos, it) }
    }

    private fun scrubKey(dir: Int, repeat: Int) {
        val p = player ?: return
        val dur = p.duration
        if (!scrubbing) {
            scrubbing = true
            scrubOrigin = p.currentPosition
            scrubTarget = scrubOrigin
            scrubWasPlaying = p.playWhenReady
            p.playWhenReady = false                       // pausa: o vídeo mostra o quadro de onde você está passando
            p.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            seekBusy = false
            sweeping = false
            soughtPos = scrubOrigin
            val t = ensureThumbs()
            grabFrame()?.let { t.put(scrubOrigin, it) }
        }
        val step = if (repeat < 6) 10_000L else if (repeat < 16) 20_000L else 40_000L
        var t = scrubTarget + dir * step
        if (t < 0) t = 0
        if (dur > 0 && t > dur - 500) t = dur - 500
        val moved = t != scrubTarget
        scrubTarget = t
        scrubDir = dir
        showControls()
        ui.removeCallbacks(hideControls)
        ui.removeCallbacks(sweepRun)
        sweeping = false
        refreshScrub(moved)
        if (!seekBusy && soughtPos != scrubTarget) seekAndCapture(scrubTarget)
        ui.removeCallbacks(commitScrubRun)
        ui.postDelayed(commitScrubRun, 2200)
    }

    /** Pula o player até [pos] e, quando o quadro aparece, copia a imagem para a miniatura. */
    private fun seekAndCapture(pos: Long) {
        val p = player ?: return
        seekBusy = true
        soughtPos = pos
        ui.removeCallbacks(frameRun)
        p.seekTo(pos)
        ui.postDelayed(frameRun, 1500)   // se o aviso de quadro não vier, copia assim mesmo
    }

    private fun onVideoFrame() {
        if (!seekBusy) return
        ui.removeCallbacks(frameRun)
        ui.postDelayed(frameRun, 90)
    }

    private fun frameReady() {
        if (!seekBusy) return
        seekBusy = false
        val bmp = grabFrame()
        if (bmp != null) ensureThumbs().put(soughtPos, bmp)
        if (!scrubbing) return
        refreshScrub(false)
        if (sweeping) { ui.postDelayed(sweepRun, 30); return }
        if (soughtPos != scrubTarget) seekAndCapture(scrubTarget)
        else ui.postDelayed(sweepRun, 450)
    }

    /** Parado num ponto: passa rapidinho pelos quadros vizinhos que ainda não temos e volta ao ponto escolhido. */
    private fun sweepNext() {
        if (!scrubbing || seekBusy) return
        val p = player ?: return
        val dur = p.duration
        val th = ensureThumbs()
        for (k in intArrayOf(1, -1, 2, -2)) {
            val t = scrubTarget + k * ScrubThumbs.BUCKET_MS
            if (t < 0 || (dur > 0 && t > dur - 500) || th.has(t)) continue
            sweeping = true
            seekAndCapture(t)
            return
        }
        sweeping = false
        if (soughtPos != scrubTarget) seekAndCapture(scrubTarget)
    }

    private fun refreshScrub(animate: Boolean) {
        val p = player ?: return
        val dur = p.duration
        val th = ensureThumbs()
        scrubStrip.visibility = View.VISIBLE
        for (k in -2..2) {
            val t = scrubTarget + k * ScrubThumbs.BUCKET_MS
            val item = scrubItems[k + 2]
            if (t < 0 || (dur > 0 && t > dur)) { item.visibility = View.INVISIBLE; continue }
            item.visibility = View.VISIBLE
            scrubTimes[k + 2].text = Ui.fmtTime(t)
            // quadro real dessa cena; se ainda não chegou, o quadro real mais perto (nunca escuro)
            scrubImgs[k + 2].setImageBitmap(th.get(t) ?: th.nearest(t))
        }
        if (animate) {
            scrubStrip.animate().cancel()
            scrubStrip.translationX = if (scrubDir > 0) 56f else -56f
            scrubStrip.animate().translationX(0f).setDuration(130).start()
        }
        updateControls(p)
    }

    private fun endScrub(seekTo: Long) {
        ui.removeCallbacks(commitScrubRun)
        ui.removeCallbacks(frameRun)
        ui.removeCallbacks(sweepRun)
        scrubbing = false
        sweeping = false
        seekBusy = false
        scrubStrip.visibility = View.GONE
        val p = player ?: return
        p.setSeekParameters(SeekParameters.DEFAULT)
        p.seekTo(seekTo)
        p.playWhenReady = scrubWasPlaying
        updateControls(p)
        showControls()
    }

    private fun commitScrub() {
        if (!scrubbing) return
        endScrub(scrubTarget)
    }

    private fun cancelScrub() {
        if (!scrubbing) return
        endScrub(scrubOrigin)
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
        if (p.isPlaying) {
            p.pause()
            flashHint("❚❚  Pausado")
            showPauseTag()
            ui.removeCallbacks(pauseInfoRun)
            ui.postDelayed(pauseInfoRun, 10_000)
        } else {
            p.play()
            flashHint("▶  Reproduzindo")
            hidePauseInfo()
        }
        showControls()
    }

    /** Ao pausar: mostra embaixo à esquerda qual série (ou filme) e episódio está passando. */
    private fun showPauseTag() {
        fillInfo()
        tagTitle.text = titleTv.text
        tagEp.text = epTv.text
        tagEp.visibility = if (epTv.text.isEmpty()) View.GONE else View.VISIBLE
        controls.visibility = View.VISIBLE
        pauseTag.visibility = View.VISIBLE
    }

    /** Depois de uns 10 s pausado, a etiqueta some e aparece o bloco grande (título, episódio e sinopse). */
    private fun showPauseInfo() {
        val p = player ?: return
        pauseTag.visibility = View.GONE
        fillInfo()
        updateControls(p)
        controls.visibility = View.VISIBLE
        topInfo.alpha = 0f
        topInfo.visibility = View.VISIBLE
        topInfo.animate().alpha(1f).setDuration(350).start()
    }

    private fun hidePauseInfo() {
        ui.removeCallbacks(pauseInfoRun)
        topInfo.animate().cancel()
        topInfo.visibility = View.GONE
        pauseTag.visibility = View.GONE
    }

    // ---------- próximo episódio ----------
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

    /** Dentro da temporada: "Próximo episódio". No último episódio da temporada: "Pular para a Temporada N". */
    private fun nextLabel(nx: Episode): String {
        val cur = Session.queue.firstOrNull { it.key == key }
        return if (cur != null && cur.season != nx.season) "Pular para a Temporada " + nx.season
        else "Próximo episódio (T" + nx.season + " E" + nx.num + ")"
    }

    private fun showNext(nx: Episode, ended: Boolean) {
        nextBtn.text = "▶  " + nextLabel(nx)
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
        val e = nextEpisode() ?: return
        playEpisode(e)
    }

    private fun playEpisode(e: Episode) {
        if (switching) return
        switching = true
        ui.postDelayed({ switching = false }, 2000)
        hidePauseInfo()
        save()
        hideNext()
        key = e.key
        title = Session.queueTitle + " – T" + e.season + " E" + e.num
        poster = e.poster.ifEmpty { Session.queuePoster }
        url = e.url
        fillInfo()
        buildCands()
        nextDismissed = false
        val pos = Store.getPos(this, key)
        player?.let { startCand(it, if (pos > 10_000) pos else C.TIME_UNSET) }
        flashHint("▶  " + title)
    }

    // ---------- "Você ainda está assistindo?" (modo 1 e modo 2) ----------
    private fun closeStill() {
        ui.removeCallbacks(stillRun)
        try { stillDialog?.dismiss() } catch (e: Exception) { }
        stillDialog = null
        stillCount = null
    }

    /** mode 1 = terminou o episódio · mode 2 = Modo Sono. Um aviso por vez, os dois temporizadores não se misturam. */
    private fun askStillWatching(mode: Int) {
        if (stillDialog != null || isFinishing) return
        val nx = if (mode == 1) nextEpisode() else null
        val d = android.app.Dialog(this)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        d.setCancelable(false)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(Ui.dp(this, 36f), Ui.dp(this, 28f), Ui.dp(this, 36f), Ui.dp(this, 28f))
        box.background = Ui.rect(this, 0xF2181A1F.toInt(), 20f)
        val t = Ui.text(this, if (mode == 1) "Você ainda está assistindo?" else "Modo Sono: Você ainda está assistindo?", 24f, true, Color.WHITE)
        t.gravity = Gravity.CENTER
        box.addView(t)
        val sub = Ui.text(this,
            if (nx != null) "Próximo: T" + nx.season + " E" + nx.num + (if (nx.title.isNotBlank()) " – " + nx.title else "")
            else "O vídeo foi pausado.", 16f, false, 0xFFC9C9D0.toInt())
        sub.gravity = Gravity.CENTER
        sub.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 10f))
        box.addView(sub)
        val cnt = Ui.text(this, "2:00", 44f, true, Color.WHITE)
        cnt.gravity = Gravity.CENTER
        box.addView(cnt)
        val hint = Ui.text(this, "Sem resposta, o app será encerrado para a TV poder desligar.", 13f, false, 0xFF9A9AA2.toInt())
        hint.gravity = Gravity.CENTER
        hint.setPadding(0, Ui.dp(this, 4f), 0, Ui.dp(this, 16f))
        box.addView(hint)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        val primary = Ui.heroBtn(this, if (mode == 1) "Próximo Episódio" else "Continuar Assistindo", true) {
            closeStill()
            if (mode == 1) playNext() else {
                sleepElapsedMs = 0
                player?.play()
            }
        }
        val secondary = Ui.heroBtn(this, if (mode == 1) "Sair" else "Desligar Agora", false) {
            closeStill()
            if (mode == 1) finish() else encerrarEDesligarTV()
        }
        row.addView(primary)
        row.addView(secondary, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(this@PlayerActivity, 16f) })
        box.addView(row)
        d.setContentView(box)
        d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        d.window?.setDimAmount(0.75f)
        d.window?.setLayout(Ui.dp(this, 640f), ViewGroup.LayoutParams.WRAP_CONTENT)
        // apertar qualquer tecla do controle mostra que você está acordado: a contagem recomeça
        d.setOnKeyListener { _, _, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN) stillRemain = 120
            false
        }
        stillDialog = d
        stillCount = cnt
        stillRemain = 120
        d.show()
        primary.requestFocus()
        ui.post(stillRun)
    }

    /** Para tudo, solta a tela e devolve o controle ao Android (a TV/aparelho suspende sozinho e desliga a TV via HDMI-CEC). */
    private fun encerrarEDesligarTV() {
        ui.removeCallbacks(sleepRun)
        ui.removeCallbacks(stillRun)
        try { save() } catch (e: Exception) { }
        try {
            player?.pause()
            player?.clearMediaItems()
        } catch (e: Exception) { }
        release()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // serviço de acessibilidade ligado: apaga a tela na hora; senão vai para a tela inicial
        DeviceBridge(this).dormirDispositivo()
        finishAffinity()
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
        buildCands()
        err.visibility = View.GONE
        player?.let { startCand(it, C.TIME_UNSET) }
        showBanner()
    }

    private fun showBanner() {
        val n = Session.liveNumber(key)
        liveNum.text = if (n > 0) n.toString() else "TV"
        liveName.text = title
        liveTech.text = techText()
        liveNow.text = ""
        liveNext.text = ""
        liveProgRow.visibility = View.GONE
        if (poster.isNotEmpty()) liveLogo.load(poster) { size(180, 180); crossfade(false) } else liveLogo.setImageDrawable(null)
        liveClock.text = SimpleDateFormat("EEE dd   HH:mm", Locale.getDefault()).format(Date()).uppercase()
        liveBar.visibility = View.VISIBLE
        ui.removeCallbacks(hideBanner)
        ui.postDelayed(hideBanner, 8000)
        val inf = Session.info
        val x = Session.catalog?.byKey?.get(key)
        if (inf != null && inf.type == "xtream" && x != null) {
            val k = key
            Net.extra.execute {
                try {
                    val e = Loader.epgList(inf, x, 3)
                    ui.post { if (k == key) showLiveEpg(e) }
                } catch (ex: Exception) {
                }
            }
        }
    }

    private fun showLiveEpg(e: List<EpgNow>) {
        val nowSec = System.currentTimeMillis() / 1000
        val cur = e.firstOrNull { it.isNow(nowSec) } ?: e.firstOrNull()
        if (cur != null) {
            liveNow.text = cur.title
            if (cur.start > 0 && cur.end > cur.start) {
                liveProg.progress = cur.progress(nowSec)
                liveStart.text = hm.format(Date(cur.start * 1000))
                liveEnd.text = hm.format(Date(cur.end * 1000))
                liveProgRow.visibility = View.VISIBLE
            }
        }
        val i = if (cur != null) e.indexOf(cur) else -1
        liveNext.text = e.getOrNull(i + 1)?.title ?: ""
    }

    /** Qualidade e áudio atuais do canal (ex.: 1080p • AAC • Estéreo • Português). */
    private fun techText(): String {
        val p = player ?: return "Carregando…"
        val parts = ArrayList<String>()
        var vh = 0
        var af: Format? = null
        for (g in p.currentTracks.groups) {
            for (i in 0 until g.length) {
                if (!g.isTrackSelected(i)) continue
                val f = g.getTrackFormat(i)
                if (g.type == C.TRACK_TYPE_VIDEO && vh == 0) vh = f.height
                if (g.type == C.TRACK_TYPE_AUDIO && af == null) af = f
            }
        }
        if (vh > 0) parts.add(if (vh >= 2160) "4K" else vh.toString() + "p")
        val a = af
        if (a != null) {
            when (a.sampleMimeType) {
                MimeTypes.AUDIO_AAC -> parts.add("AAC")
                MimeTypes.AUDIO_AC3 -> parts.add("Dolby Digital")
                MimeTypes.AUDIO_E_AC3 -> parts.add("Dolby Digital+")
                MimeTypes.AUDIO_MPEG -> parts.add("MP3")
            }
            when (a.channelCount) {
                1 -> parts.add("Mono")
                2 -> parts.add("Estéreo")
                6 -> parts.add("5.1")
                8 -> parts.add("7.1")
            }
            val l = a.language
            if (l != null && l != "und") parts.add(Locale(l).displayLanguage.replaceFirstChar { it.uppercase() })
        }
        return if (parts.isEmpty()) "Carregando…" else parts.joinToString("  •  ")
    }

    private fun hideLiveInfo() {
        ui.removeCallbacks(hideBanner)
        liveBar.visibility = View.GONE
        chanBanner.visibility = View.GONE
    }

    private fun openChannelPanel() {
        val groups = Session.liveGroups()
        if (groups.isEmpty()) return
        hideLiveInfo()
        var gi = groups.indexOfFirst { it.first == grp }
        if (gi < 0) gi = 0
        panelGroup = gi
        catAd.setItems(groups.size, { groups[it].first }, gi)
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
        chAd.setItems(list.size, { val n = Session.liveNumber(list[it].key); (if (n > 0) "$n   " else "") + list[it].title }, list.indexOfFirst { it.key == key })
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

    // ---------- opções: qualidade, legendas, áudio, velocidade, tela ----------
    private val modes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)
    private val modeNames = listOf("Ajustar (barras pretas)", "Preencher (corta as bordas)", "Esticar (ocupa a tela toda)")

    private fun closePanels() {
        optionsPanel.visibility = View.GONE
        chanPanel.visibility = View.GONE
        epPanel.visibility = View.GONE
        if (btnMode) exitButtons() else view.requestFocus()
    }

    // ---------- painel de episódios (lado direito) ----------
    private fun fmtDur(d: String): String {
        if (d.isBlank() || d == "null") return ""
        val p = d.split(":").mapNotNull { it.trim().toIntOrNull() }
        val min = when (p.size) {
            3 -> p[0] * 60 + p[1]
            2 -> p[0]
            else -> return ""
        }
        return "$min min"
    }

    private fun showEpisodePanel() {
        val cur = Session.queue.firstOrNull { it.key == key }
        val season = cur?.season ?: Session.queue.firstOrNull()?.season ?: 1
        val eps = Session.queue.filter { it.season == season }
        if (eps.isEmpty()) return
        epSub.text = "Temporada " + season + " • " + eps.size + " Episódios"
        val hist = Store.history(this).associateBy { it.key }
        epList.adapter = EpPanelAdapter(eps, hist)
        optionsPanel.visibility = View.GONE
        chanPanel.visibility = View.GONE
        epPanel.visibility = View.VISIBLE
        val idx = eps.indexOfFirst { it.key == key }.coerceAtLeast(0)
        epList.scrollToPosition(idx)
        epList.postDelayed({ epList.findViewHolderForAdapterPosition(idx)?.itemView?.requestFocus() }, 150)
    }

    private class EpPVH(
        val root: LinearLayout, val img: ImageView, val bar: ProgressBar,
        val badge: TextView, val title: TextView, val sub: TextView
    ) : RecyclerView.ViewHolder(root)

    private inner class EpPanelAdapter(
        private val eps: List<Episode>,
        private val hist: Map<String, Hist>
    ) : RecyclerView.Adapter<EpPVH>() {
        override fun getItemCount() = eps.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EpPVH {
            val c = parent.context
            val root = LinearLayout(c)
            root.orientation = LinearLayout.HORIZONTAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(0, Ui.dp(c, 3f), 0, Ui.dp(c, 3f)) }
            root.setPadding(Ui.dp(c, 8f), Ui.dp(c, 7f), Ui.dp(c, 10f), Ui.dp(c, 7f))
            root.isFocusable = true
            root.isClickable = true
            root.background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, 0x33FFFFFF, 12f, 0xFFE50914.toInt()))
                addState(intArrayOf(), Ui.rect(c, 0x22FFFFFF, 12f))
            }
            val thumb = FrameLayout(c)
            thumb.background = Ui.rect(c, Ui.CARD, 6f)
            val img = ImageView(c)
            img.scaleType = ImageView.ScaleType.CENTER_CROP
            thumb.addView(img, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            val bar = Ui.progressBar(c)
            bar.visibility = View.GONE
            thumb.addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 3f), Gravity.BOTTOM))
            val badge = Ui.text(c, "✓ ASSISTIDO", 7f, true, Color.WHITE)
            badge.setPadding(Ui.dp(c, 3f), Ui.dp(c, 1f), Ui.dp(c, 3f), Ui.dp(c, 1f))
            badge.setBackgroundColor(0xAA000000.toInt())
            badge.visibility = View.GONE
            thumb.addView(badge, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.START).apply {
                setMargins(Ui.dp(c, 3f), 0, 0, Ui.dp(c, 5f))
            })
            root.addView(thumb, LinearLayout.LayoutParams(Ui.dp(c, 96f), Ui.dp(c, 54f)))
            val tcol = LinearLayout(c)
            tcol.orientation = LinearLayout.VERTICAL
            tcol.setPadding(Ui.dp(c, 12f), 0, 0, 0)
            val title = Ui.text(c, "", 15f, true, Color.WHITE)
            title.maxLines = 1
            title.ellipsize = android.text.TextUtils.TruncateAt.END
            val sub = Ui.text(c, "", 12f, false, 0xFFA3A3AB.toInt())
            sub.setPadding(0, Ui.dp(c, 2f), 0, 0)
            tcol.addView(title)
            tcol.addView(sub)
            root.addView(tcol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            return EpPVH(root, img, bar, badge, title, sub)
        }

        override fun onBindViewHolder(h: EpPVH, i: Int) {
            val e = eps[i]
            val c = h.root.context
            val cur = e.key == key
            val watched = Store.isWatched(c, e.key)
            h.title.text = "E" + e.num + " • " + e.title
            h.sub.text = if (cur) "Reproduzindo" else if (watched) "Assistido" else fmtDur(e.duration)
            h.sub.setTextColor(if (cur) Color.WHITE else 0xFFA3A3AB.toInt())
            val u = e.poster.ifEmpty { poster }
            if (u.isNotEmpty()) h.img.load(Img.thumb(u)) { size(Ui.dp(c, 96f), Ui.dp(c, 54f)); crossfade(false) }
            else h.img.setImageDrawable(null)
            val ph = hist[e.key]
            if (watched) {
                h.bar.visibility = View.VISIBLE
                h.bar.progress = 1000
            } else if (ph != null && ph.dur > 0 && ph.pos >= 10_000) {
                h.bar.visibility = View.VISIBLE
                h.bar.progress = (ph.pos.toFloat() / ph.dur.toFloat() * 1000f).toInt().coerceIn(0, 1000)
            } else h.bar.visibility = View.GONE
            h.badge.visibility = if (watched) View.VISIBLE else View.GONE
            h.root.setOnClickListener {
                closePanels()
                if (!cur) playEpisode(e)
            }
        }
    }

    // ---------- botões da tela de controle ----------
    private fun playerBtn(icon: Int, label: String, act: () -> Unit): LinearLayout {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.HORIZONTAL
        b.gravity = Gravity.CENTER_VERTICAL
        b.setPadding(Ui.dp(this, 16f), Ui.dp(this, 9f), Ui.dp(this, 18f), Ui.dp(this, 9f))
        b.isFocusable = true
        b.isClickable = true
        b.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), Ui.rect(this@PlayerActivity, 0x44FFFFFF, 10f, Color.WHITE))
            addState(intArrayOf(), Ui.rect(this@PlayerActivity, Color.TRANSPARENT, 10f))
        }
        val ic = ImageView(this)
        ic.setImageResource(icon)
        ic.setColorFilter(Color.WHITE)
        b.addView(ic, LinearLayout.LayoutParams(Ui.dp(this, 22f), Ui.dp(this, 22f)))
        val t = Ui.text(this, label, 16f, true, Color.WHITE)
        t.setPadding(Ui.dp(this, 10f), 0, 0, 0)
        b.addView(t)
        b.setOnClickListener { act() }
        b.layoutParams = LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply {
            setMargins(Ui.dp(this@PlayerActivity, 6f), 0, Ui.dp(this@PlayerActivity, 6f), 0)
        }
        return b
    }

    private fun enterButtons() {
        if (kind == K_LIVE) return
        showControls()
        btnWrap.visibility = View.VISIBLE
        btnMode = true
        ui.removeCallbacks(hideControls)
        for (i in 0 until btnRow.childCount) {
            val v = btnRow.getChildAt(i)
            if (v.visibility == View.VISIBLE) { v.requestFocus(); break }
        }
    }

    private fun exitButtons() {
        btnMode = false
        btnWrap.visibility = View.GONE
        controls.clearFocus()
        view.requestFocus()
        showControls()
    }

    /** Título grande, episódio e sinopse da tela de controle. */
    private fun fillInfo() {
        var plot = ""
        var ep = ""
        if (kind == K_SERIES) {
            titleTv.text = Session.queueTitle.ifEmpty { title }
            val e = Session.queue.firstOrNull { it.key == key }
            if (e != null) {
                ep = "T" + e.season + ":E" + e.num + (if (e.title.isNotBlank()) "  \"" + e.title + "\"" else "")
                plot = e.plot
            }
        } else {
            titleTv.text = title
            plot = Session.catalog?.byKey?.get(key)?.plot ?: ""
        }
        epTv.text = ep
        epTv.visibility = if (ep.isEmpty()) View.GONE else View.VISIBLE
        plotTv.text = plot
        plotTv.visibility = if (plot.isEmpty()) View.GONE else View.VISIBLE
        infoLabel.visibility = if (kind == K_LIVE) View.GONE else View.VISIBLE
    }

    /** Lista de episódios da temporada que está tocando (OK troca de episódio). */
    private fun episodesMenu(): List<Pair<String, () -> Unit>> {
        val cur = Session.queue.firstOrNull { it.key == key }
        val items = ArrayList<Pair<String, () -> Unit>>()
        for (e in Session.queue) {
            if (cur != null && e.season != cur.season) continue
            val label = mark(e.key == key) + "E" + e.num + (if (e.title.isNotBlank()) "   " + e.title else "")
            items.add(Pair(label, { closePanels(); if (e.key != key) playEpisode(e) }))
        }
        return items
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
        if (kind != K_LIVE) {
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

        if (optionsPanel.visibility == View.VISIBLE || chanPanel.visibility == View.VISIBLE || epPanel.visibility == View.VISIBLE) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_MENU) {
                if (down) closePanels()
                return true
            }
            // no painel de episódios ◀ ▶ não saem da lista
            if (epPanel.visibility == View.VISIBLE && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) return true
            return super.dispatchKeyEvent(ev)
        }

        if (nextBtn.visibility == View.VISIBLE) {
            if (code == KeyEvent.KEYCODE_BACK) {
                if (down) { nextDismissed = true; hideNext() }
                return true
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (down && ev.repeatCount == 0) playNext()
                return true
            }
        }

        if (btnMode && kind != K_LIVE) {
            when (code) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_UP -> {
                    if (down) exitButtons()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> return true
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    ui.removeCallbacks(hideControls)
                    return super.dispatchKeyEvent(ev)
                }
            }
        }

        // VOLTAR: depois do menu de canais, fecha o painel de informações do canal; sem overlay aberto, sai do player
        if (kind == K_LIVE && code == KeyEvent.KEYCODE_BACK && liveBar.visibility == View.VISIBLE) {
            if (down) hideLiveInfo()
            return true
        }

        // VOLTAR durante o adiantar: cancela e fica onde estava
        if (scrubbing && code == KeyEvent.KEYCODE_BACK) {
            if (down) cancelScrub()
            return true
        }

        val handled = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> true
            else -> false
        }
        if (!handled) return super.dispatchKeyEvent(ev)
        if (!down) return true

        if (scrubbing) {
            val lr = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT ||
                code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            if (!lr) {
                commitScrub()
                // OK só confirma o ponto escolhido; as outras teclas confirmam e seguem o que pediram
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) return true
            }
        }
        val live = kind == K_LIVE
        val isArrowLR = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
        // segurar o botão só repete as setas ◀ ▶ (voltar/avançar); o resto vale uma vez só
        if (ev.repeatCount > 0 && !isArrowLR) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> if (!live) scrubKey(-1, ev.repeatCount)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (!live) scrubKey(1, ev.repeatCount)
            KeyEvent.KEYCODE_DPAD_UP -> if (live) zap(-1) else showControls()
            KeyEvent.KEYCODE_DPAD_DOWN -> if (live) zap(1) else if (controls.visibility == View.VISIBLE) enterButtons() else showControls()
            KeyEvent.KEYCODE_MENU -> openOptions()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> togglePlay()
            else -> if (live) { if (liveBar.visibility == View.VISIBLE) openChannelPanel() else showBanner() } else togglePlay()
        }
        return true
    }
}
