package br.com.streamhub

import android.content.Context
import android.os.SystemClock
import java.text.Normalizer
import java.util.Locale

/**
 * Canal canônico + variantes: junta SD/HD/FHD/4K/H.265/reserva do mesmo canal em um único [Item],
 * escolhe a variante a tocar e controla o cooldown das que falharam.
 * Número solto no fim do nome é do canal (Telecine 2, HBO 2) e NÃO é removido. Prefixo de país e
 * textos como (SP)/(RJ) também ficam, para não juntar canais diferentes.
 */
object ChannelBackup {
    private const val COOLDOWN_MS = 3 * 60 * 1000L
    private const val L = """(?<![\p{L}\p{N}])"""
    private const val R = """(?![\p{L}\p{N}])"""

    private val quality = Regex(
        L + """(full\s?hd|fhd|uhd|qhd|4k|8k|hd|sd|hevc|h[\s.]?26[45]|x26[45]|1080[pi]?|720p?|480p?|2160p?|(60|50)\s?fps|raw|alternativ[oa]|alt|reserva|backup|bkp)""" + R,
        RegexOption.IGNORE_CASE
    )
    private val server = Regex(L + """(srv|server|servidor|backup|reserva|alt)\s*#?\s*\d{1,2}""" + R + """|#\s*\d{1,2}""" + R, RegexOption.IGNORE_CASE)
    private val brackets = Regex("""[\[({]([^\[\](){}]*)[\])}]""")
    private val spaces = Regex("""\s+""")
    private val marks = Regex("""\p{M}+""")
    private val junk = Regex("""[^\p{L}\p{N}+&]+""")
    private val h265 = Regex(L + """(hevc|h[\s.]?265|x265)""" + R)
    private val fps60 = Regex("""60\s?fps""")
    private val alt = Regex(L + """(alt|alternativ[oa]|reserva|backup|bkp)""")
    private val k4 = Regex(L + """(4k|uhd|2160p?)""" + R)
    private val fhd = Regex(L + """(full\s?hd|fhd|1080[pi]?)""" + R)
    private val hd = Regex(L + """(hd|720p?)""" + R)
    private val sd = Regex(L + """(sd|480p?)""" + R)

    private val cooling = HashMap<String, Long>()

    private fun strip(s: String) = quality.replace(server.replace(s, " "), " ")

    /** Nome para exibir: sem qualidade, codec, servidor e colchetes que só tinham isso. */
    fun cleanName(title: String): String {
        var s = Normalizer.normalize(title, Normalizer.Form.NFKC)   // "ᴴᴰ" vira "HD"
        s = brackets.replace(s) { m -> if (strip(m.groupValues[1]).none { it.isLetterOrDigit() }) " " else m.value }
        s = strip(s)
        s = spaces.replace(s, " ").trim().trim('|', '-', ':', '•', '*', '_', '/', '.', ' ')
        return s.ifEmpty { title.trim() }
    }

    /** Chave de comparação (sem acento, caixa e pontuação). */
    fun baseName(title: String): String {
        val s = Normalizer.normalize(cleanName(title), Normalizer.Form.NFD)
        return junk.replace(marks.replace(s, "").lowercase(Locale.ROOT), " ").trim()
    }

    private fun variantOf(x: Item): Variant {
        val t = Normalizer.normalize(x.title, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        val q: String
        var rank: Int
        when {
            k4.containsMatchIn(t) -> { q = "4K"; rank = 8 }
            fhd.containsMatchIn(t) -> { q = "Full HD"; rank = 0 }
            hd.containsMatchIn(t) -> { q = "HD"; rank = 2 }
            sd.containsMatchIn(t) -> { q = "SD"; rank = 6 }
            else -> { q = ""; rank = 4 }
        }
        val codec = if (h265.containsMatchIn(t)) "H.265" else ""
        if (codec.isNotEmpty()) rank += 20   // H.265 não toca em todo aparelho: fica por último no automático
        if (alt.containsMatchIn(t)) rank += 1
        val label = listOf(q, codec, if (fps60.containsMatchIn(t)) "60fps" else "").filter { it.isNotEmpty() }
            .joinToString(" ").ifEmpty { "Padrão" }
        return Variant(x.key, x.id, x.url, x.title, label, rank, x.epgId, x.archiveDays)
    }

    /** Troca a lista ao vivo por um item canônico por canal e migra favoritos/último canal antigos. */
    fun merge(c: Context, listId: String, cat: Catalog) {
        val m = LinkedHashMap<String, ArrayList<Item>>()
        for (x in cat.live) {
            val k = baseName(x.title).ifEmpty { x.key }
            m.getOrPut(k) { ArrayList() }.add(x)
        }
        val moved = HashMap<String, String>()
        val out = ArrayList<Item>(m.size)
        for ((canon, src) in m) {
            val vs = src.map { variantOf(it) }
            val count = HashMap<String, Int>()
            for (v in vs) {
                val n = (count[v.label] ?: 0) + 1
                count[v.label] = n
                if (n > 1) v.label += " ($n)"
            }
            val first = src[0]
            // o id é o da variante usada no guia e no replay
            val main = vs.filter { it.archiveDays > 0 }.maxByOrNull { it.archiveDays }
                ?: vs.firstOrNull { it.epgId.isNotEmpty() } ?: vs[0]
            val item = Item("$listId|0|c:$canon", K_LIVE, main.id, cleanName(first.title),
                src.firstOrNull { it.poster.isNotEmpty() }?.poster ?: "", first.group, main.url,
                epgId = main.epgId.ifEmpty { vs.firstOrNull { it.epgId.isNotEmpty() }?.epgId ?: "" })
            item.variants = vs
            item.canon = canon
            item.archiveDays = main.archiveDays
            pick(c, item)
            for (v in vs) moved[v.key] = item.key
            out.add(item)
        }
        cat.live.clear()
        cat.live.addAll(out)
        Store.migrateLive(c, listId, moved)
    }

    @Synchronized fun fail(v: Variant) { cooling[v.key] = SystemClock.elapsedRealtime() + COOLDOWN_MS }
    @Synchronized fun clearFail(v: Variant) { cooling.remove(v.key) }
    @Synchronized private fun isCooling(v: Variant) = (cooling[v.key] ?: 0L) > SystemClock.elapsedRealtime()

    /** Variante a usar: escolha do canal, depois a preferência global, depois a melhor compatível. Atualiza x.url. */
    fun pick(c: Context, x: Item): Variant? {
        if (x.variants.isEmpty()) return null
        val ok = x.variants.filter { !isCooling(it) }.ifEmpty { x.variants }
        val mine = Store.channelQuality(c, x.key)
        val all = Store.globalQuality(c)
        val v = ok.firstOrNull { it.label == mine } ?: ok.firstOrNull { it.label == all } ?: ok.minByOrNull { it.rank }!!
        x.url = v.url
        return v
    }

    fun current(x: Item?, url: String): Variant? = x?.variants?.firstOrNull { it.url == url }

    /** Próxima variante ainda não tentada e fora do cooldown. */
    fun next(x: Item, tried: Set<String>): Variant? {
        val usedUrls = x.variants.filter { it.key in tried }.map { it.url }.toHashSet()
        return x.variants.sortedBy { it.rank }.firstOrNull { it.key !in tried && it.url !in usedUrls && !isCooling(it) }
    }
}
