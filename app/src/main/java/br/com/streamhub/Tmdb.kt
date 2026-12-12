package br.com.streamhub

import android.content.Context
import org.json.JSONObject
import java.net.URLEncoder

/** Chave (v3) da API do TMDB: https://www.themoviedb.org/settings/api. Sem chave, a prévia usa o trailer que a lista já trouxer. */
const val TMDB_API_KEY = "c5b00186b108c8bcd0e23ac5bd444f7e"

/** Arte do título no TMDB: banner sem texto, melhor banner qualquer e logo do título (caminhos do TMDB; "" se não houver). */
class TmdbArt(val backdrop: String, val anyBackdrop: String, val logo: String)

/** Acha o trailer oficial no TMDB pelo nome limpo do título e guarda o resultado (memória + disco). */
object Tmdb {
    private const val PREFS = "tmdb_trailers2"
    private val mem = HashMap<String, String>()
    private val waiting = HashMap<String, ArrayList<(String) -> Unit>>()

    private val bracket = Regex("""[\[\(\{][^\]\)\}]*[\]\)\}]""")
    private val lang = Regex("""^\s*[A-Za-z]{2,4}\s*\|\s*""")
    private val epTail = Regex("""(?i)\bs\d{1,2}\s?e\d{1,3}\b.*$|\btemporada\s*\d+.*$|\bs\d{1,2}\b\s*$""")
    private val junk = Regex(
        """(?i)\b(4k|uhd|fhd|hd|sd|hdr|hevc|x26[45]|h26[45]|1080p|720p|480p|2160p|web-?dl|web-?rip|blu-?ray|bdrip|dvdrip|hdtv|dual|dublado|dub|legendado|leg|nacional|pt-?br|multi|completo)\b"""
    )
    private val yearRx = Regex("""\b(19|20)\d{2}\b""")

    /** Tira ano, qualidade, idioma e tags do nome vindo da lista. Retorna (nome limpo, ano ou ""). */
    fun clean(raw: String): Pair<String, String> {
        val year = yearRx.findAll(raw).lastOrNull()?.value.orEmpty()
        var t = raw
        t = lang.replace(t, "")
        t = bracket.replace(t, " ")
        t = epTail.replace(t, " ")
        t = junk.replace(t, " ")
        val noYear = t.replace(yearRx, " ").replace(Regex("""\s+"""), " ").trim(' ', '-', '–', '|', '.', ':', '_')
        t = if (noYear.isNotEmpty()) noYear else t.replace(Regex("""\s+"""), " ").trim(' ', '-', '|', '_')
        return Pair(t, year)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Devolve na thread da interface o código do vídeo do YouTube ("" se não houver). */
    fun trailerId(ctx: Context, title: String, kind: Int, cb: (String) -> Unit) {
        val (name, year) = clean(title)
        if (TMDB_API_KEY.isEmpty() || name.isEmpty()) { cb(""); return }
        val key = (if (kind == K_SERIES) "tv:" else "movie:") + name.lowercase() + ":" + year
        val app = ctx.applicationContext
        synchronized(mem) {
            val m = mem[key] ?: app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null)?.also { mem[key] = it }
            if (m != null) { Net.ui.post { cb(m) }; return }
            val w = waiting[key]
            if (w != null) { w.add(cb); return }
            waiting[key] = arrayListOf(cb)
        }
        Net.extra.execute {
            var id = ""
            var ok = true
            try { id = lookup(name, year, kind == K_SERIES) } catch (e: Exception) { ok = false }
            val cbs: List<(String) -> Unit>
            synchronized(mem) {
                // falha de rede não fica guardada (tenta de novo depois); "sem trailer" fica
                if (ok) {
                    mem[key] = id
                    // só o que achou fica salvo no disco; "sem trailer" vale só nesta sessão (tenta de novo depois)
                    if (id.isNotEmpty()) app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, id).apply()
                }
                cbs = waiting.remove(key) ?: arrayListOf()
            }
            Net.ui.post { for (c in cbs) c(id) }
        }
    }

    // ---------- arte (banner sem texto + logo) ----------
    private const val ART_PREFS = "tmdb_art1"
    private val artMem = HashMap<String, TmdbArt>()
    private val artWaiting = HashMap<String, ArrayList<(TmdbArt) -> Unit>>()
    private val noArt = TmdbArt("", "", "")

    /** Devolve na thread da interface a arte do título (guardada em memória e disco). */
    fun art(ctx: Context, title: String, kind: Int, cb: (TmdbArt) -> Unit) {
        val (name, year) = clean(title)
        if (TMDB_API_KEY.isEmpty() || name.isEmpty()) { cb(noArt); return }
        val key = (if (kind == K_SERIES) "tv:" else "movie:") + name.lowercase() + ":" + year
        val app = ctx.applicationContext
        synchronized(artMem) {
            var m = artMem[key]
            if (m == null) {
                val sv = app.getSharedPreferences(ART_PREFS, Context.MODE_PRIVATE).getString(key, null)
                if (sv != null) {
                    val p = sv.split("|")
                    m = TmdbArt(p.getOrElse(0) { "" }, p.getOrElse(1) { "" }, p.getOrElse(2) { "" })
                    artMem[key] = m
                }
            }
            if (m != null) { val r = m; Net.ui.post { cb(r) }; return }
            val w = artWaiting[key]
            if (w != null) { w.add(cb); return }
            artWaiting[key] = arrayListOf(cb)
        }
        Net.extra.execute {
            var a = noArt
            var ok = true
            try { a = fetchArt(name, year, kind == K_SERIES) } catch (e: Exception) { ok = false }
            val cbs: List<(TmdbArt) -> Unit>
            synchronized(artMem) {
                if (ok) {
                    artMem[key] = a
                    // só o que achou fica salvo no disco; "sem arte" vale só nesta sessão
                    if (a.backdrop.isNotEmpty() || a.anyBackdrop.isNotEmpty() || a.logo.isNotEmpty())
                        app.getSharedPreferences(ART_PREFS, Context.MODE_PRIVATE).edit()
                            .putString(key, a.backdrop + "|" + a.anyBackdrop + "|" + a.logo).apply()
                }
                cbs = artWaiting.remove(key) ?: arrayListOf()
            }
            val res = a
            Net.ui.post { for (c in cbs) c(res) }
        }
    }

    private fun fetchArt(name: String, year: String, tv: Boolean): TmdbArt {
        val kind = if (tv) "tv" else "movie"
        val base = "https://api.themoviedb.org/3/"
        val yp = if (year.isEmpty()) "" else (if (tv) "&first_air_date_year=" else "&year=") + year
        var res = JSONObject(Net.getQuick(base + "search/" + kind + "?api_key=" + TMDB_API_KEY + "&language=pt-BR&query=" + enc(name) + yp)).optJSONArray("results")
        if ((res == null || res.length() == 0) && yp.isNotEmpty())
            res = JSONObject(Net.getQuick(base + "search/" + kind + "?api_key=" + TMDB_API_KEY + "&language=pt-BR&query=" + enc(name))).optJSONArray("results")
        if (res == null || res.length() == 0) return noArt
        val id = res.getJSONObject(0).optInt("id", 0)
        if (id == 0) return noArt
        val o = JSONObject(Net.getQuick(base + kind + "/" + id + "/images?api_key=" + TMDB_API_KEY + "&include_image_language=pt,en,null"))
        val bds = o.optJSONArray("backdrops")
        var textless = ""
        var textlessScore = -1.0
        var any = ""
        var anyScore = -1.0
        if (bds != null) for (i in 0 until bds.length()) {
            val b = bds.getJSONObject(i)
            val path = b.optString("file_path")
            if (path.isEmpty()) continue
            val ar = b.optDouble("aspect_ratio", 1.78)
            if (ar < 1.6 || ar > 1.95) continue   // só 16:9 (cabe no cartão sem cortar)
            val v = b.optDouble("vote_average", 0.0)
            val noLang = b.isNull("iso_639_1") || b.optString("iso_639_1").isEmpty()
            if (noLang && v > textlessScore) { textlessScore = v; textless = path }
            if (v > anyScore) { anyScore = v; any = path }
        }
        val lgs = o.optJSONArray("logos")
        var logo = ""
        var logoScore = -1.0
        if (lgs != null) for (i in 0 until lgs.length()) {
            val l = lgs.getJSONObject(i)
            val path = l.optString("file_path")
            if (path.isEmpty() || !path.endsWith(".png", true)) continue
            val lang = if (l.isNull("iso_639_1")) "" else l.optString("iso_639_1")
            val base0 = when (lang) { "pt" -> 30.0; "en" -> 20.0; "" -> 10.0; else -> -1.0 }
            if (base0 < 0) continue
            val sc = base0 + l.optDouble("vote_average", 0.0)
            if (sc > logoScore) { logoScore = sc; logo = path }
        }
        return TmdbArt(textless, any, logo)
    }

    private fun lookup(name: String, year: String, tv: Boolean): String {
        val kind = if (tv) "tv" else "movie"
        val base = "https://api.themoviedb.org/3/"
        val yp = if (year.isEmpty()) "" else (if (tv) "&first_air_date_year=" else "&year=") + year
        var res = JSONObject(Net.getQuick(base + "search/" + kind + "?api_key=" + TMDB_API_KEY + "&language=pt-BR&query=" + enc(name) + yp)).optJSONArray("results")
        if ((res == null || res.length() == 0) && yp.isNotEmpty())
            res = JSONObject(Net.getQuick(base + "search/" + kind + "?api_key=" + TMDB_API_KEY + "&language=pt-BR&query=" + enc(name))).optJSONArray("results")
        if (res == null || res.length() == 0) return ""
        // tenta os 3 primeiros resultados até achar um que tenha trailer (em português e, se faltar, em inglês)
        for (i in 0 until minOf(3, res.length())) {
            val tmdbId = res.getJSONObject(i).optInt("id", 0)
            if (tmdbId == 0) continue
            for (lg in arrayOf("pt-BR", "en-US")) {
                val k = bestVideo(base, kind, tmdbId, lg)
                if (k.isNotEmpty()) return k
            }
        }
        return ""
    }

    private fun bestVideo(base: String, kind: String, tmdbId: Int, lg: String): String {
        val vids = JSONObject(Net.getQuick(base + kind + "/" + tmdbId + "/videos?api_key=" + TMDB_API_KEY + "&language=" + lg + "&include_video_language=pt,en,null")).optJSONArray("results") ?: return ""
        var best = ""
        var bestScore = -1
        for (i in 0 until vids.length()) {
            val v = vids.getJSONObject(i)
            if (v.optString("site") != "YouTube") continue
            val k = v.optString("key")
            if (k.isEmpty()) continue
            val type = v.optString("type")
            var s = when (type) { "Trailer" -> 20; "Teaser" -> 10; else -> 0 }
            if (s == 0) continue
            if (v.optBoolean("official", false)) s += 5
            if (v.optString("iso_639_1") == "pt") s += 3
            if (s > bestScore) { bestScore = s; best = k }
        }
        return best
    }
}
