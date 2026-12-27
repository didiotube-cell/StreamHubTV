package br.com.streamhub

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Time(val nomes: List<String>, val escudo: String, val gols: String)
class Partida(val a: Time, val b: Time, val comecou: Boolean)

/** Escudos e placares do dia pela API pública (não oficial) da ESPN. */
object Placar {
    private var partidas: List<Partida> = emptyList()
    private var em = 0L

    fun carregar(fim: () -> Unit) {
        if (System.currentTimeMillis() - em < 60_000L) { fim(); return }
        Net.extra.execute {
            val dia = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            val out = ArrayList<Partida>()
            for (liga in listOf("soccer/all", "soccer/bra.1", "football/nfl", "football/college-football", "basketball/nba", "basketball/mens-college-basketball", "hockey/nhl")) {
                try {
                    val ev = JSONObject(Net.getQuick("https://site.api.espn.com/apis/site/v2/sports/$liga/scoreboard?limit=400&dates=$dia")).getJSONArray("events")
                    for (i in 0 until ev.length()) {
                        val e = ev.getJSONObject(i)
                        val comecou = e.optJSONObject("status")?.optJSONObject("type")?.optString("state") != "pre"
                        val cs = e.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors")
                        val t = (0 until cs.length()).map { n ->
                            val c = cs.getJSONObject(n)
                            val o = c.getJSONObject("team")
                            Time(listOf("displayName", "shortDisplayName", "location", "name").map { normTitle(o.optString(it)) }.filter { it.length >= 3 },
                                o.optString("logo"), c.optString("score"))
                        }
                        if (t.size == 2) out.add(Partida(t[0], t[1], comecou))
                    }
                } catch (x: Exception) { }
            }
            Net.ui.post {
                if (out.isNotEmpty()) { partidas = out; em = System.currentTimeMillis() }
                fim()
            }
        }
    }

    private fun bate(t: Time, s: String) = t.nomes.any { it == s || (s.length >= 5 && it.length >= 5 && (it.contains(s) || s.contains(it))) }

    /** Só devolve quando os DOIS times batem, na ordem do título. */
    fun achar(x: String, y: String): Partida? {
        val a = normTitle(x)
        val b = normTitle(y)
        for (p in partidas) {
            if (bate(p.a, a) && bate(p.b, b)) return p
            if (bate(p.b, a) && bate(p.a, b)) return Partida(p.b, p.a, p.comecou)
        }
        return null
    }
}
