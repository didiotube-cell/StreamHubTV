package br.com.streamhub

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** [fase]: 0 = ao vivo, 1 = mais tarde, 2 = encerrado. */
class Jogo(val liga: String, val casa: String, val fora: String, val escCasa: String, val escFora: String,
           val nomesCasa: List<String>, val nomesFora: List<String>, val placar: String, val inicio: Long, val fase: Int)

/** Jogos de hoje pelo football-data.org (plano grátis: 10 consultas por minuto). */
object FutebolApi {
    private const val CHAVE = "998e4254f169443fa8a59081573dc223"
    var jogos: List<Jogo> = emptyList()
        private set
    private var em = 0L

    fun carregar(fim: (erro: Boolean) -> Unit) {
        if (System.currentTimeMillis() - em < 60_000L) { fim(false); return }
        Net.extra.execute {
            var out: List<Jogo>? = null
            try {
                val dia = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val hoje = dia.format(Date())
                val depois = dia.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 2) }.time)
                val con = URL("https://api.football-data.org/v4/matches?dateFrom=$hoje&dateTo=$depois").openConnection() as HttpURLConnection
                con.connectTimeout = 8000
                con.readTimeout = 10000
                con.setRequestProperty("X-Auth-Token", CHAVE)
                val a = JSONObject(con.inputStream.bufferedReader().use { it.readText() }).getJSONArray("matches")
                val utc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                val lista = ArrayList<Jogo>()
                for (i in 0 until a.length()) {
                    val m = a.getJSONObject(i)
                    val data = utc.parse(m.getString("utcDate")) ?: continue
                    val fase = when (m.optString("status")) {
                        "IN_PLAY", "PAUSED" -> 0
                        "SCHEDULED", "TIMED" -> 1
                        "FINISHED" -> 2
                        else -> continue
                    }
                    if (fase != 0 && dia.format(data) != hoje) continue
                    val c = m.getJSONObject("homeTeam")
                    val f = m.getJSONObject("awayTeam")
                    val g = m.optJSONObject("score")?.optJSONObject("fullTime")
                    fun texto(o: JSONObject, k: String) = if (o.isNull(k)) "" else o.optString(k)
                    fun curto(o: JSONObject) = texto(o, "shortName").ifEmpty { texto(o, "name") }
                    fun nomes(o: JSONObject) = listOf(texto(o, "shortName"), texto(o, "name")).map { normTitle(it) }.filter { it.length >= 3 }
                    val placar = if (g == null || g.isNull("home") || g.isNull("away")) "VS" else "${g.getInt("home")} x ${g.getInt("away")}"
                    lista.add(Jogo(m.getJSONObject("competition").optString("name"), curto(c), curto(f), texto(c, "crest"), texto(f, "crest"),
                        nomes(c), nomes(f), placar, data.time / 1000, fase))
                }
                out = lista.sortedBy { it.inicio }
            } catch (e: Exception) { }
            Net.ui.post {
                val r = out
                if (r != null) { jogos = r; em = System.currentTimeMillis() }
                fim(r == null)
            }
        }
    }

    private fun bate(nomes: List<String>, s: String) = nomes.any { it == s || (s.length >= 5 && it.length >= 5 && (it.contains(s) || s.contains(it))) }

    fun achar(x: String, y: String): Jogo? {
        val a = normTitle(x)
        val b = normTitle(y)
        return jogos.firstOrNull { (bate(it.nomesCasa, a) && bate(it.nomesFora, b)) || (bate(it.nomesCasa, b) && bate(it.nomesFora, a)) }
    }
}
