package br.com.streamhub

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.TreeMap

object Loader {
    private val adult = Regex("adult|xxx|\\+18|18\\+|porn|sexo|erotic|er[óo]tic|hentai", RegexOption.IGNORE_CASE)
    private val epRegex = Regex("s\\d{1,2}\\s?e\\d{1,3}", RegexOption.IGNORE_CASE)
    private val attrCache = HashMap<String, Regex>()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun firstUrl(o: JSONObject, name: String): String {
        val a = o.optJSONArray(name)
        if (a != null) return if (a.length() > 0) a.optString(0) else ""
        val s = o.optString(name)
        return if (s == "null") "" else s
    }

    /** Extrai o código do vídeo do YouTube (aceita link ou só o código). */
    fun ytId(s: String): String {
        val t = s.trim()
        if (t.isEmpty() || t == "null") return ""
        if (!t.contains("/") && !t.contains("?")) return if (t.length in 8..16) t else ""
        return Regex("(?:v=|youtu\\.be/|embed/)([A-Za-z0-9_-]{6,15})").find(t)?.groupValues?.get(1) ?: ""
    }

    private fun cacheFile(c: Context, name: String) = File(c.filesDir, "cache_$name.txt")

    /** preferCache = só lê o que já foi salvo; senão busca na rede (e salva). */
    private fun res(c: Context, name: String, url: String, preferCache: Boolean): String? {
        val f = cacheFile(c, name)
        if (preferCache) return if (f.exists()) f.readText() else null
        return try {
            val t = if (url.startsWith("file:")) File(url.substring(5)).readText() else Net.get(url)
            f.writeText(t)
            t
        } catch (e: Exception) {
            if (f.exists()) f.readText() else throw e
        }
    }

    private fun opt(c: Context, name: String, url: String, pc: Boolean): String =
        try { res(c, name, url, pc) ?: "[]" } catch (e: Exception) { "[]" }

    fun base(info: ListInfo): String {
        var s = info.server.trim().trimEnd('/')
        if (!s.startsWith("http", true)) s = "http://$s"
        return s
    }

    fun api(info: ListInfo) = base(info) + "/player_api.php?username=" + enc(info.user) + "&password=" + enc(info.pass)

    fun build(c: Context, info: ListInfo, preferCache: Boolean): Catalog? {
        val cat = try {
            if (info.type == "xtream") buildXtream(c, info, preferCache) else buildM3u(c, info, preferCache)
        } catch (e: JSONException) {
            throw Exception("Resposta inválida do servidor. Confira o endereço, o usuário e a senha.")
        } ?: return null
        if (Store.parentalOn(c)) {
            for (l in listOf(cat.live, cat.movies, cat.series)) l.removeAll { adult.containsMatchIn(it.group) }
        }
        cat.index()
        return cat
    }

    private fun cats(t: String): HashMap<String, String> {
        val m = HashMap<String, String>()
        try {
            val a = JSONArray(t)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                m[o.optString("category_id")] = o.optString("category_name")
            }
        } catch (e: Exception) { }
        return m
    }

    private fun buildXtream(c: Context, info: ListInfo, pc: Boolean): Catalog? {
        val b = base(info)
        val u = enc(info.user)
        val p = enc(info.pass)
        val a = api(info)
        val liveT = res(c, info.id + "_ls", "$a&action=get_live_streams", pc) ?: return null
        val liveC = cats(opt(c, info.id + "_lc", "$a&action=get_live_categories", pc))
        val movT = opt(c, info.id + "_vs", "$a&action=get_vod_streams", pc)
        val movC = cats(opt(c, info.id + "_vc", "$a&action=get_vod_categories", pc))
        val serT = opt(c, info.id + "_ss", "$a&action=get_series", pc)
        val serC = cats(opt(c, info.id + "_sc", "$a&action=get_series_categories", pc))
        val cat = Catalog()

        val la = JSONArray(liveT)
        for (i in 0 until la.length()) {
            val o = la.getJSONObject(i)
            val id = o.optString("stream_id")
            cat.live.add(Item(info.id + "|0|" + id, K_LIVE, id, o.optString("name"), o.optString("stream_icon"),
                liveC[o.optString("category_id")] ?: "Sem categoria",
                "$b/live/$u/$p/$id.m3u8", epgId = o.optString("epg_channel_id")))
        }
        try {
            val ma = JSONArray(movT)
            for (i in 0 until ma.length()) {
                val o = ma.getJSONObject(i)
                val id = o.optString("stream_id")
                val ext = o.optString("container_extension").ifEmpty { "mp4" }
                cat.movies.add(Item(info.id + "|1|" + id, K_MOVIE, id, o.optString("name"), o.optString("stream_icon"),
                    movC[o.optString("category_id")] ?: "Sem categoria",
                    "$b/movie/$u/$p/$id.$ext", rating = o.optString("rating"),
                    added = o.optString("added").toLongOrNull() ?: 0L))
            }
        } catch (e: Exception) { }
        try {
            val sa = JSONArray(serT)
            for (i in 0 until sa.length()) {
                val o = sa.getJSONObject(i)
                val id = o.optString("series_id")
                cat.series.add(Item(info.id + "|2|" + id, K_SERIES, id, o.optString("name"), o.optString("cover"),
                    serC[o.optString("category_id")] ?: "Sem categoria", "",
                    plot = o.optString("plot"), rating = o.optString("rating"), direct = false,
                    added = o.optString("last_modified").toLongOrNull() ?: 0L, backdrop = firstUrl(o, "backdrop_path")))
            }
        } catch (e: Exception) { }
        return cat
    }

    private fun buildM3u(c: Context, info: ListInfo, pc: Boolean): Catalog? {
        val t = res(c, info.id + "_m3u", info.url, pc) ?: return null
        return parseM3u(info.id, t)
    }

    private fun attr(line: String, name: String): String {
        val r = attrCache.getOrPut(name) { Regex(name + "=\"([^\"]*)\"") }
        return r.find(line)?.groupValues?.get(1) ?: ""
    }

    private fun classify(url: String, group: String, title: String): Int {
        val g = group.lowercase()
        if (url.contains("/series/") || g.contains("série") || g.contains("serie") ||
            g.contains("temporada") || epRegex.containsMatchIn(title)) return K_SERIES
        if (url.contains("/movie/") || g.contains("filme") || g.contains("movie") || g.contains("vod")) return K_MOVIE
        return K_LIVE
    }

    fun parseM3u(listId: String, text: String): Catalog {
        val cat = Catalog()
        var title = ""
        var logo = ""
        var group = ""
        var tvg = ""
        var n = 0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXTINF")) {
                title = line.substringAfterLast(",", "").trim()
                logo = attr(line, "tvg-logo")
                group = attr(line, "group-title")
                tvg = attr(line, "tvg-id")
                if (title.isEmpty()) title = attr(line, "tvg-name")
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                n++
                val kind = classify(line, group, title)
                val id = "h" + Integer.toHexString(line.hashCode())
                val x = Item(listId + "|" + kind + "|" + id, kind, id, title.ifEmpty { "Item $n" }, logo,
                    group.ifEmpty { "Sem categoria" }, line, epgId = tvg)
                when (kind) {
                    K_LIVE -> cat.live.add(x)
                    K_MOVIE -> cat.movies.add(x)
                    else -> cat.series.add(x)
                }
                title = ""; logo = ""; group = ""; tvg = ""
            }
        }
        return cat
    }

    // ---------- detalhes sob demanda ----------
    fun seriesInfo(info: ListInfo, item: Item): SeriesData {
        val o = JSONObject(Net.get(api(info) + "&action=get_series_info&series_id=" + enc(item.id)))
        val inf = o.optJSONObject("info")
        val plot = inf?.optString("plot").orEmpty().ifEmpty { item.plot }
        val poster = inf?.optString("cover").orEmpty().ifEmpty { item.poster }
        val b = base(info)
        val u = enc(info.user)
        val p = enc(info.pass)
        val seasons = TreeMap<Int, ArrayList<Episode>>()

        fun add(e: JSONObject, hint: Int) {
            val id = e.optString("id")
            if (id.isEmpty()) return
            val ext = e.optString("container_extension").ifEmpty { "mp4" }
            val ei = e.optJSONObject("info")
            val s = e.optInt("season", hint)
            seasons.getOrPut(s) { ArrayList() }.add(Episode(
                info.id + "|ep|" + id, e.optString("title").ifEmpty { "Episódio" }, "$b/series/$u/$p/$id.$ext",
                s, e.optInt("episode_num"), ei?.optString("movie_image").orEmpty(),
                ei?.optString("plot").orEmpty(), ei?.optString("duration").orEmpty()))
        }

        val eps = o.opt("episodes")
        if (eps is JSONObject) {
            val ks = eps.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                val arr = eps.optJSONArray(k) ?: continue
                for (i in 0 until arr.length()) add(arr.getJSONObject(i), k.toIntOrNull() ?: 1)
            }
        } else if (eps is JSONArray) {
            for (s in 0 until eps.length()) {
                val arr = eps.optJSONArray(s) ?: continue
                for (i in 0 until arr.length()) add(arr.getJSONObject(i), s + 1)
            }
        }
        for (l in seasons.values) l.sortBy { it.num }
        val meta = listOf(inf?.optString("releaseDate").orEmpty().take(4), inf?.optString("genre").orEmpty())
            .filter { it.isNotEmpty() && it != "null" }.joinToString("  ·  ")
        val cast = inf?.optString("cast").orEmpty().let { if (it == "null") "" else it }
        val sd = SeriesData(plot, poster, seasons, inf?.let { firstUrl(it, "backdrop_path") }.orEmpty(),
            ytId(inf?.optString("youtube_trailer").orEmpty()), meta, cast)
        seriesCache[item.key] = sd
        return sd
    }

    fun vodInfo(info: ListInfo, item: Item): Extra {
        val o = JSONObject(Net.get(api(info) + "&action=get_vod_info&vod_id=" + enc(item.id)))
        val i = o.optJSONObject("info") ?: return Extra("", "", "", "")
        val plot = i.optString("plot").ifEmpty { i.optString("description") }
        val meta = listOf(i.optString("releasedate"), i.optString("genre"), i.optString("duration"))
            .filter { it.isNotEmpty() && it != "null" }.joinToString("  ·  ")
        val bd = firstUrl(i, "backdrop_path").ifEmpty { i.optString("movie_image") }
        val cast = i.optString("cast").let { if (it == "null") "" else it }
        return Extra(if (plot == "null") "" else plot, bd, ytId(i.optString("youtube_trailer")), meta, cast)
    }

    private val busy = HashSet<String>()
    val seriesCache = HashMap<String, SeriesData>()

    /** Busca (uma vez) banner HD, sinopse, elenco e trailer de um filme ou série do Xtream e avisa quando chegar. */
    fun ensureExtra(info: ListInfo, item: Item, done: () -> Unit) {
        if (item.kind == K_LIVE || info.type != "xtream" || item.extraLoaded) { done(); return }
        synchronized(busy) { if (!busy.add(item.key)) return }
        Net.extra.execute {
            try {
                if (item.kind == K_MOVIE) {
                    val e = vodInfo(info, item)
                    if (e.backdrop.isNotEmpty()) item.backdrop = e.backdrop
                    if (item.plot.isEmpty()) item.plot = e.plot
                    if (e.trailer.isNotEmpty()) item.trailer = e.trailer
                    item.meta = e.meta
                    item.cast = e.cast
                } else {
                    val sd = seriesCache[item.key] ?: seriesInfo(info, item)
                    if (sd.backdrop.isNotEmpty() && item.backdrop.isEmpty()) item.backdrop = sd.backdrop
                    if (item.plot.isEmpty()) item.plot = sd.plot
                    if (sd.trailer.isNotEmpty()) item.trailer = sd.trailer
                    item.meta = sd.meta
                    item.cast = sd.cast
                }
            } catch (x: Exception) { }
            item.extraLoaded = true
            synchronized(busy) { busy.remove(item.key) }
            Net.ui.post { done() }
        }
    }

    /** Programa de agora e os próximos, com horário de início e fim (em segundos). */
    fun epgList(info: ListInfo, item: Item, limit: Int = 3): List<EpgNow> {
        val o = JSONObject(Net.get(api(info) + "&action=get_short_epg&stream_id=" + enc(item.id) + "&limit=" + limit))
        val a = o.optJSONArray("epg_listings") ?: return emptyList()
        val out = ArrayList<EpgNow>()
        for (i in 0 until a.length()) {
            val e = a.getJSONObject(i)
            val raw = e.optString("title")
            val t = try { String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8) } catch (x: Exception) { raw }
            var s = e.optString("start_timestamp").toLongOrNull() ?: 0L
            var en = e.optString("stop_timestamp").toLongOrNull() ?: 0L
            if (s == 0L) s = epgTs(e.optString("start"))
            if (en == 0L) en = epgTs(e.optString("end"))
            out.add(EpgNow(t.trim(), s, en))
        }
        return out
    }

    private fun epgTs(s: String): Long = try {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).parse(s)!!.time / 1000
    } catch (x: Exception) { 0L }

    /** Guia de programação curto (agora e próximos) de um canal do Xtream. */
    fun epg(info: ListInfo, item: Item, limit: Int = 3): List<String> {
        val o = JSONObject(Net.get(api(info) + "&action=get_short_epg&stream_id=" + enc(item.id) + "&limit=" + limit))
        val a = o.optJSONArray("epg_listings") ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until a.length()) {
            val e = a.getJSONObject(i)
            val raw = e.optString("title")
            val title = try { String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8) } catch (x: Exception) { raw }
            val st = e.optString("start")
            val hh = if (st.length >= 16) st.substring(11, 16) else ""
            out.add((if (hh.isEmpty()) "" else "$hh  ") + title.trim())
        }
        return out
    }
}

/** Um programa do guia: título, início e fim em segundos (0 = não informado). */
class EpgNow(val title: String, val start: Long, val end: Long) {
    fun isNow(nowSec: Long): Boolean = start in 1..nowSec && end > nowSec
    fun progress(nowSec: Long): Int =
        if (start > 0 && end > start) (((nowSec - start).toFloat() / (end - start).toFloat()) * 1000f).toInt().coerceIn(0, 1000) else 0
}
