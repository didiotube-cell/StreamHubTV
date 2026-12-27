package br.com.streamhub

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.StateListDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Atalhos do topo: jogos de hoje, continuar assistindo, agora na TV e canais famosos. */
object HomeShortcuts {
    private val famous = Regex("""^(br )?(globo|record|sbt|band|espn|sportv|premiere|telecine|hbo|tnt|discovery|multishow|cartoon|warner)\b""")
    private val sporty = Regex("""esport|sport|espn|premiere|futebol|tnt|globo|band|record|sbt|caz""", RegexOption.IGNORE_CASE)
    private val match = Regex("""([\p{L}\p{N}.\- ]{3,30}?)\s+(?:x|X|vs\.?|×)\s+([\p{L}\p{N}.\- ]{3,30})""")
    @Volatile private var busy = false

    fun chip(a: Activity, text: CharSequence, gold: Boolean, onClick: () -> Unit): TextView =
        Ui.text(a, "", 12f, true, Color.WHITE).apply {
            this.text = text
            maxLines = 1
            setPadding(Ui.dp(a, 14f), Ui.dp(a, 8f), Ui.dp(a, 14f), Ui.dp(a, 8f))
            isFocusable = true
            isClickable = true
            val edge = if (gold) 0xFFFFC94D.toInt() else 0x5522D3EE
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(a, 0x6622D3EE, 18f, 0xFF22D3EE.toInt()))
                addState(intArrayOf(), Ui.rect(a, 0x1AFFFFFF, 18f, edge))
            }
            setOnClickListener { onClick() }
        }

    fun addChips(a: Activity, bar: LinearLayout, tune: (Item) -> Unit) {
        val games = SpannableStringBuilder("⚽ JOGOS DE HOJE  AO VIVO")
        games.setSpan(ForegroundColorSpan(0xFFFF4D5E.toInt()), games.length - 7, games.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        for (v in listOf(
            chip(a, games, false) { todayGames(a, tune) },
            chip(a, "⏱ CONTINUAR ASSISTINDO", false) { resume(a) },
            chip(a, "⚡ AGORA NA TV", false) { onNow(a, tune) },
            chip(a, "⭐ CANAIS FAMOSOS", true) {
                page(a, "Canais famosos", "Escolha o canal", famousList().map { x -> Pair(x.title, { tune(x) }) })
            }
        )) bar.addView(v, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(a, 8f) })
    }

    /** O menu não rola: mostra de 6 em 6. */
    private fun page(a: Activity, title: String, sub: String, all: List<Pair<String, () -> Unit>>, from: Int = 0) {
        if (all.isEmpty()) {
            Toast.makeText(a, "Nada para mostrar em $title", Toast.LENGTH_SHORT).show()
            return
        }
        val opts = ArrayList(all.subList(from, minOf(from + 6, all.size)))
        if (from + 6 < all.size) opts.add(Pair("Mais ▶", { page(a, title, sub, all, from + 6) }))
        Ui.glassMenu(a, title, sub, opts)
    }

    private fun famousList() = (Session.catalog?.live ?: emptyList()).filter { famous.containsMatchIn(it.canon) }.take(60)

    private fun resume(a: Activity) {
        val list = Store.history(a).filter { it.kind != K_LIVE && it.url.isNotEmpty() }.sortedByDescending { it.time }.take(18)
        page(a, "Continuar assistindo", "Retomar de onde parou", list.map { h ->
            Pair(h.title, { PlayerActivity.start(a, h.key, h.title, h.poster, h.url, h.kind) })
        })
    }

    /** Lê o guia fora da thread principal, com prazo total de 20 s. */
    private fun scan(a: Activity, channels: List<Item>, done: (List<Pair<Item, List<EpgNow>>>) -> Unit) {
        val inf = Session.info ?: return
        if (busy) return
        busy = true
        Toast.makeText(a, "Consultando a programação…", Toast.LENGTH_SHORT).show()
        val app = a.applicationContext
        Thread {
            val out = ArrayList<Pair<Item, List<EpgNow>>>()
            val deadline = System.currentTimeMillis() + 20_000
            try {
                for (x in channels) {
                    val old = EpgCache.cached(app, inf, x, 10)
                    val list = if (old != null && !EpgCache.isStale(app, inf, x)) old
                    else if (System.currentTimeMillis() < deadline) EpgCache.fetch(app, inf, x, 10) ?: old
                    else old
                    if (!list.isNullOrEmpty()) out.add(Pair(x, list))
                }
            } finally {
                busy = false
                Net.ui.post { if (!a.isFinishing) done(out) }
            }
        }.start()
    }

    private fun onNow(a: Activity, tune: (Item) -> Unit) = scan(a, famousList().take(30)) { res ->
        val now = System.currentTimeMillis() / 1000
        page(a, "Agora na TV", "Programas no ar", res.mapNotNull { (x, l) ->
            l.firstOrNull { it.isNow(now) }?.let { p -> Pair(x.title + "  •  " + p.title.take(40), { tune(x) }) }
        })
    }

    private class Game(val name: String, val start: Long, val end: Long) { val channels = LinkedHashSet<Item>() }

    private fun todayGames(a: Activity, tune: (Item) -> Unit) {
        val channels = (Session.catalog?.live ?: emptyList())
            .filter { sporty.containsMatchIn(it.group) || sporty.containsMatchIn(it.title) }.take(80)
        scan(a, channels) { res ->
            val end = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
            }.timeInMillis / 1000
            val now = System.currentTimeMillis() / 1000
            val games = LinkedHashMap<String, Game>()
            for ((x, list) in res) for (p in list) {
                if (p.start > end || p.end < now) continue
                val m = match.find(p.title.substringAfter(':')) ?: continue
                val name = m.groupValues[1].trim(' ', '-', '.') + " x " + m.groupValues[2].substringBefore(" - ").trim(' ', '-', '.')
                games.getOrPut(normTitle(name)) { Game(name, p.start, p.end) }.channels.add(x)
            }
            val hm = SimpleDateFormat("HH:mm", Locale.getDefault())
            page(a, "⚽ Jogos de hoje", "Encontrados no guia dos seus canais", games.values.sortedBy { it.start }.map { g ->
                val time = if (g.start <= now) "AO VIVO" else hm.format(Date(g.start * 1000))
                Pair("$time  •  ${g.name}", {
                    page(a, "Escolher canal de transmissão", "Selecione o canal para assistir ${g.name}", g.channels.map { x ->
                        val tags = x.variants.map { it.label }.distinct().take(3).joinToString(" | ")
                        Pair("📺 ${x.title}  ($tags)", { tune(x) })
                    })
                })
            })
        }
    }
}
