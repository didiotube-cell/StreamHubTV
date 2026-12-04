package br.com.streamhub

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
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
        val bar: ProgressBar, val badge: TextView
    ) : RecyclerView.ViewHolder(root) {
        var noPoster = false
        var card: Card? = null
        var baseW = 0
        var h = 0
    }

    private fun animW(root: View, to: Int) {
        (root.tag as? ValueAnimator)?.cancel()
        val from = root.layoutParams.width
        if (from == to) return
        val a = ValueAnimator.ofInt(from, to)
        a.duration = 160
        a.addUpdateListener { va ->
            val lp = root.layoutParams
            lp.width = va.animatedValue as Int
            root.layoutParams = lp
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(an: Animator) {
                val p = root.parent
                if (p is RecyclerView && root.isFocused) p.requestChildRectangleOnScreen(root, Rect(0, 0, root.width, root.height), false)
            }
        })
        root.tag = a
        a.start()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val c = parent.context
        val baseW = Ui.dp(c, if (wide) (if (big) 224f else 176f) else 116f)
        val h = Ui.dp(c, if (wide) (if (big) 126f else 99f) else 174f)
        val expW = Ui.dp(c, 250f)
        val m = Ui.dp(c, 4f)
        val expandable = !wide
        val fitLogo = wide && !big

        val root = FrameLayout(c)
        root.layoutParams = RecyclerView.LayoutParams(baseW, h).apply { setMargins(m, m, m, m) }
        root.isFocusable = true
        root.isClickable = true
        root.background = Ui.rect(c, Ui.CARD, 5f)
        root.foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, Color.TRANSPARENT, 5f, Color.WHITE))
            addState(intArrayOf(), Ui.rect(c, Color.TRANSPARENT, 5f))
        }
        val img = ImageView(c)
        img.scaleType = if (fitLogo) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        if (fitLogo) img.setPadding(m * 2, m * 2, m * 2, m * 2)
        root.addView(img, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val label = TextView(c)
        label.setTextColor(Color.WHITE)
        label.textSize = if (big) 13f else 11f
        label.maxLines = 2
        label.setBackgroundColor(0xCC000000.toInt())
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

        val vh = VH(root, img, label, bar, badge)
        vh.baseW = baseW
        vh.h = h
        root.setOnFocusChangeListener { v, f ->
            v.elevation = if (f) Ui.dp(c, 12f).toFloat() else 0f
            label.visibility = if (f || vh.noPoster) View.VISIBLE else View.GONE
            val cd = vh.card
            if (expandable) {
                animW(root, if (f) expW else baseW)
                if (cd != null && cd.backdrop.isNotEmpty()) {
                    if (f) img.load(cd.backdrop) { size(expW, h); crossfade(false) }
                    else if (cd.poster.isNotEmpty()) img.load(cd.poster) { size(baseW, h); crossfade(false) }
                }
            } else {
                v.animate().scaleX(if (f) 1.06f else 1f).scaleY(if (f) 1.06f else 1f).setDuration(120).start()
            }
            if (f && cd != null) onFocus?.invoke(cd)
        }
        return vh
    }

    override fun onBindViewHolder(h: VH, i: Int) {
        val cd = cards[i]
        h.card = cd
        h.label.text = cd.title
        h.noPoster = cd.poster.isEmpty()
        (h.root.tag as? ValueAnimator)?.cancel()
        val lp = h.root.layoutParams
        if (lp.width != h.baseW) { lp.width = h.baseW; h.root.layoutParams = lp }
        h.label.visibility = if (h.noPoster || h.root.isFocused) View.VISIBLE else View.GONE
        h.img.alpha = if (cd.watched) 0.5f else 1f
        h.badge.visibility = if (cd.watched) View.VISIBLE else View.GONE
        if (cd.progress > 0.01f && !cd.watched) {
            h.bar.visibility = View.VISIBLE
            h.bar.progress = (cd.progress * 1000).toInt()
        } else h.bar.visibility = View.GONE
        if (cd.poster.isNotEmpty()) h.img.load(cd.poster) { size(h.baseW, h.h); crossfade(false) } else h.img.setImageDrawable(null)
        // já baixa as próximas capas para aparecerem na hora
        val ctx = h.root.context
        for (j in (i + 1)..min(i + 6, cards.size - 1)) {
            val u = cards[j].poster
            if (u.isNotEmpty()) ctx.imageLoader.enqueue(ImageRequest.Builder(ctx).data(u).size(h.baseW, h.h).build())
        }
        h.root.setOnClickListener { click(cd) }
    }

    override fun onViewRecycled(h: VH) {
        (h.root.tag as? ValueAnimator)?.cancel()
        super.onViewRecycled(h)
    }

    override fun getItemCount() = cards.size
}

class RowsAdapter(
    private val rows: List<Row>,
    private val click: (Card) -> Unit,
    private val onFocus: (Card) -> Unit
) : RecyclerView.Adapter<RowsAdapter.RowVH>() {

    class RowVH(val root: LinearLayout, val title: TextView, val list: RecyclerView) : RecyclerView.ViewHolder(root)

    private val pool = RecyclerView.RecycledViewPool()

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
        lm.initialPrefetchItemCount = 6
        list.layoutManager = lm
        list.setRecycledViewPool(pool)
        list.itemAnimator = null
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
    private val imgW: Int
    private val imgH: Int

    init {
        val dm = c.resources.displayMetrics
        imgW = (dm.widthPixels * 0.74f).toInt()
        imgH = (dm.heightPixels * 0.48f).toInt()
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
        val url = (itm?.backdrop ?: "").ifEmpty { hr.poster }
        if (url != lastUrl) {
            lastUrl = url
            if (url.isNotEmpty()) img.load(url) { size(imgW, imgH); crossfade(true) } else img.setImageDrawable(null)
        }
    }
}
