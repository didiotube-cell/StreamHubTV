package br.com.streamhub

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.imageLoader
import coil.load
import coil.request.ImageRequest
import kotlin.math.max
import kotlin.math.min

class Card(
    val title: String, val poster: String, val kind: Int, val data: Any,
    val progress: Float = 0f, val watched: Boolean = false, val backdrop: String = ""
)

class Row(val title: String, val cards: List<Card>, val wide: Boolean)

class CardAdapter(
    private val cards: List<Card>,
    private val wide: Boolean,
    private val click: (Card) -> Unit,
    private val onFocus: ((Card) -> Unit)? = null,
    private val big: Boolean = false
) : RecyclerView.Adapter<CardAdapter.VH>() {

    class VH(
        val root: FrameLayout, val img: ImageView, val label: TextView,
        val bar: ProgressBar, val badge: TextView, val focusBorder: View
    ) : RecyclerView.ViewHolder(root) {
        var noPoster = false
        var card: Card? = null
        var loadedUrl = ""
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val c = parent.context
        val baseW = Ui.dp(c, if (wide) (if (big) 224f else 176f) else 124f)
        val h = Ui.dp(c, if (wide) (if (big) 126f else 99f) else 186f)
        val m = Ui.dp(c, 5f)
        val fitLogo = wide && !big

        val root = FrameLayout(c)
        root.layoutParams = RecyclerView.LayoutParams(baseW, h).apply { setMargins(m, m, m, m) }
        root.isFocusable = true
        root.isClickable = true
        root.background = Ui.rect(c, Ui.CARD, 6f)

        val img = ImageView(c)
        img.scaleType = if (fitLogo) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.FIT_XY
        if (fitLogo) img.setPadding(m * 2, m * 2, m * 2, m * 2)
        img.clipToOutline = true
        img.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, Ui.dp(c, 6f).toFloat())
            }
        }
        root.addView(img, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val label = TextView(c)
        label.setTextColor(Color.WHITE)
        label.textSize = if (big) 13f else 11f
        label.maxLines = 2
        label.setBackgroundColor(0xD9000000.toInt())
        label.setPadding(m, m, m, m + Ui.dp(c, 3f))
        root.addView(label, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))

        val bar = Ui.progressBar(c)
        bar.visibility = View.GONE
        root.addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 4f), Gravity.BOTTOM))

        val badge = TextView(c)
        badge.text = "✓"
        badge.setTextColor(Color.WHITE)
        badge.textSize = 12f
        badge.gravity = Gravity.CENTER
        badge.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC000000.toInt()) }
        badge.visibility = View.GONE
        root.addView(badge, FrameLayout.LayoutParams(Ui.dp(c, 22f), Ui.dp(c, 22f), Gravity.TOP or Gravity.END).apply {
            setMargins(0, m, m, 0)
        })

        // Borda de seleção perfeitamente encaixada no card, sem dar zoom na capa
        val focusBorder = View(c)
        focusBorder.background = Ui.rect(c, Color.TRANSPARENT, 6f, Color.WHITE)
        focusBorder.visibility = View.GONE
        root.addView(focusBorder, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val vh = VH(root, img, label, bar, badge, focusBorder)
        root.setOnFocusChangeListener { v, f ->
            v.elevation = if (f) Ui.dp(c, 8f).toFloat() else 0f
            focusBorder.visibility = if (f) View.VISIBLE else View.GONE
            label.visibility = if (f || vh.noPoster) View.VISIBLE else View.GONE
            val cd = vh.card
            if (f && cd != null) {
                // Garante que a capa nunca fique preta ao selecionar
                if (cd.poster.isNotEmpty() && vh.loadedUrl != cd.poster) {
                    loadPosterSafe(img, cd, vh)
                }
                onFocus?.invoke(cd)
            }
        }
        return vh
    }

    private fun loadPosterSafe(img: ImageView, cd: Card, vh: VH) {
        val primary = cd.poster.trim()
        val fallback = cd.backdrop.trim()
        val urlToLoad = primary.ifEmpty { fallback }
        if (urlToLoad.isEmpty()) {
            vh.noPoster = true
            vh.loadedUrl = ""
            img.setImageDrawable(null)
            return
        }
        vh.loadedUrl = urlToLoad
        img.load(urlToLoad) {
            crossfade(false)
            allowHardware(false)
            listener(
                onSuccess = { _, _ ->
                    vh.noPoster = false
                    if (!vh.root.isFocused) vh.label.visibility = View.GONE
                },
                onError = { _, _ ->
                    if (fallback.isNotEmpty() && urlToLoad != fallback) {
                        vh.loadedUrl = fallback
                        img.load(fallback) {
                            crossfade(false)
                            allowHardware(false)
                            listener(
                                onSuccess = { _, _ ->
                                    vh.noPoster = false
                                    if (!vh.root.isFocused) vh.label.visibility = View.GONE
                                },
                                onError = { _, _ ->
                                    vh.noPoster = true
                                    vh.label.visibility = View.VISIBLE
                                }
                            )
                        }
                    } else {
                        vh.noPoster = true
                        vh.label.visibility = View.VISIBLE
                    }
                }
            )
        }
    }

    override fun onBindViewHolder(h: VH, i: Int) {
        val cd = cards[i]
        h.card = cd
        h.label.text = cd.title
        h.noPoster = cd.poster.isEmpty() && cd.backdrop.isEmpty()
        h.focusBorder.visibility = if (h.root.isFocused) View.VISIBLE else View.GONE
        h.label.visibility = if (h.noPoster || h.root.isFocused) View.VISIBLE else View.GONE
        h.img.alpha = if (cd.watched) 0.5f else 1f
        h.badge.visibility = if (cd.watched) View.VISIBLE else View.GONE
        if (cd.progress > 0.01f && !cd.watched) {
            h.bar.visibility = View.VISIBLE
            h.bar.progress = (cd.progress * 1000).toInt()
        } else h.bar.visibility = View.GONE

        loadPosterSafe(h.img, cd, h)

        // Pré-carrega várias capas à frente e atrás para abertura instantânea
        val ctx = h.root.context
        val start = max(0, i - 4)
        val end = min(cards.size - 1, i + 14)
        for (j in start..end) {
            if (j == i) continue
            val u = cards[j].poster.ifEmpty { cards[j].backdrop }.trim()
            if (u.isNotEmpty()) {
                ctx.imageLoader.enqueue(
                    ImageRequest.Builder(ctx)
                        .data(u)
                        .allowHardware(false)
                        .build()
                )
            }
        }
        h.root.setOnClickListener { click(cd) }
    }

    override fun getItemCount() = cards.size
}

class RowsAdapter(
    private val rows: List<Row>,
    private val click: (Card) -> Unit,
    private val onFocus: (Card) -> Unit
) : RecyclerView.Adapter<RowsAdapter.RowVH>() {

    class RowVH(val root: LinearLayout, val title: TextView, val list: RecyclerView) : RecyclerView.ViewHolder(root)

    private val pool = RecyclerView.RecycledViewPool().apply {
        setMaxRecycledViews(0, 30)
    }

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowVH {
        val c = parent.context
        val root = LinearLayout(c)
        root.orientation = LinearLayout.VERTICAL
        root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP)
        root.clipChildren = false
        val title = Ui.text(c, "", 18f, true, 0xFFE5E5E5.toInt())
        title.setPadding(Ui.dp(c, Ui.LEFT + 16f), Ui.dp(c, 8f), Ui.dp(c, 16f), 0)
        root.addView(title)
        val list = RecyclerView(c)
        val lm = LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false)
        lm.initialPrefetchItemCount = 10
        list.layoutManager = lm
        list.setRecycledViewPool(pool)
        list.itemAnimator = null
        list.setItemViewCacheSize(12)
        list.clipChildren = false
        list.clipToPadding = false
        list.setPadding(Ui.dp(c, Ui.LEFT + 12f), Ui.dp(c, 8f), Ui.dp(c, 40f), Ui.dp(c, 12f))
        root.addView(list, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        return RowVH(root, title, list)
    }

    override fun onBindViewHolder(h: RowVH, position: Int) {
        val r = rows[position]
        h.title.text = r.title
        h.list.adapter = CardAdapter(r.cards, r.wide, click, onFocus)
    }
}

/** Destaque fixo no alto da tela: acompanha o cartão selecionado e nunca some. */
class HeroView(c: Context) : FrameLayout(c) {
    private val img = ImageView(c)
    private val tag = Ui.text(c, "", 11f, true, 0xFFB3B3B3.toInt())
    private val title = Ui.text(c, "", 34f, true, Color.WHITE)
    private val meta = TextView(c)
    private val plot = Ui.text(c, "", 15f, false, 0xFFE5E5E5.toInt())
    private var lastUrl = ""

    init {
        val dm = c.resources.displayMetrics
        val imgW = (dm.widthPixels * 0.74f).toInt()
        val imgH = (dm.heightPixels * 0.48f).toInt()
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(img, FrameLayout.LayoutParams(imgW, Ui.MATCH, Gravity.END))
        val left = View(c)
        left.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.BG, 0xD9141414.toInt(), 0x00141414))
        addView(left, FrameLayout.LayoutParams((dm.widthPixels * 0.78f).toInt(), Ui.MATCH, Gravity.START))
        val bottom = View(c)
        bottom.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00141414, Ui.BG))
        addView(bottom, FrameLayout.LayoutParams(Ui.MATCH, (imgH * 0.4f).toInt(), Gravity.BOTTOM))

        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(c, Ui.LEFT + 16f), 0, 0, Ui.dp(c, 8f))
        col.addView(tag)
        title.maxLines = 2
        title.setPadding(0, Ui.dp(c, 4f), 0, Ui.dp(c, 4f))
        col.addView(title)
        meta.textSize = 14f
        meta.setPadding(0, 0, 0, Ui.dp(c, 6f))
        col.addView(meta)
        plot.maxLines = 3
        col.addView(plot)
        addView(col, FrameLayout.LayoutParams((dm.widthPixels * 0.5f).toInt(), Ui.WRAP, Gravity.BOTTOM or Gravity.START))
    }

    fun bind(hr: Card) {
        val itm = hr.data as? Item
        tag.text = when (hr.kind) {
            K_LIVE -> "C A N A L   A O   V I V O"
            K_MOVIE -> "F I L M E"
            else -> "S É R I E"
        }
        Ui.titleStyle(title, itm?.group ?: "", hr.title, hr.kind)
        val rating = itm?.rating ?: ""
        val group = itm?.group ?: ""
        val sb = SpannableStringBuilder()
        if (rating.isNotEmpty() && rating != "0" && rating != "null") {
            val r = "★ $rating"
            sb.append(r)
            sb.setSpan(ForegroundColorSpan(0xFF46D369.toInt()), 0, r.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (group.isNotEmpty()) {
            if (sb.isNotEmpty()) sb.append("   ")
            val start = sb.length
            sb.append(group)
            sb.setSpan(ForegroundColorSpan(0xFFB3B3B3.toInt()), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        meta.text = sb
        plot.text = itm?.plot ?: ""
        plot.visibility = if (plot.text.isEmpty()) View.GONE else View.VISIBLE
        val bd = Loader.hdUrl(itm?.backdrop ?: "", true)
        val poster = Loader.hdUrl(hr.poster, true)
        val url = bd.ifEmpty { poster }
        if (url != lastUrl) {
            lastUrl = url
            if (url.isNotEmpty()) {
                img.load(url) {
                    crossfade(true)
                    allowHardware(false)
                    listener(onError = { _, _ ->
                        if (poster.isNotEmpty() && url != poster) {
                            img.load(poster) { crossfade(true); allowHardware(false) }
                        }
                    })
                }
            } else img.setImageDrawable(null)
        }
    }
}
