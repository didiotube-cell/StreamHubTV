package br.com.streamhub

import android.content.Context
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/**
 * Guia com cache em disco (TTL + ETag/Last-Modified) e XMLTV reserva opcional.
 * [cached] e [fetch] fazem disco/rede: chamar somente fora da thread principal.
 */
object EpgCache {
    private const val TTL_MS = 30L * 60 * 1000
    private const val XML_TTL_MS = 6L * 60 * 60 * 1000
    private const val XML_MAX_BYTES = 80L * 1024 * 1024

    val exec = Executors.newFixedThreadPool(2)
    private val xmlExec = Executors.newSingleThreadExecutor()

    @Volatile private var fails = 0
    @Volatile private var blockedUntil = 0L

    @Volatile private var xmlMap: Map<String, List<EpgNow>> = emptyMap()
    @Volatile private var xmlFor = ""
    @Volatile private var xmlNext = 0L
    @Volatile private var xmlBusy = false

    private fun prefs(c: Context) = c.getSharedPreferences("streamhub", Context.MODE_PRIVATE)
    fun reserveUrl(c: Context): String = prefs(c).getString("epg_reserve", "") ?: ""
    fun setReserveUrl(c: Context, url: String) {
        prefs(c).edit().putString("epg_reserve", url.trim()).apply()
        xmlMap = emptyMap(); xmlFor = ""; xmlNext = 0L
    }

    private fun dir(c: Context) = File(c.cacheDir, "epg").apply { mkdirs() }
    private fun file(c: Context, info: ListInfo, x: Item): File {
        val h = MessageDigest.getInstance("MD5").digest((info.id + "|" + x.id).toByteArray())
        return File(dir(c), h.joinToString("") { "%02x".format(it) } + ".json")
    }

    fun isStale(c: Context, info: ListInfo, x: Item): Boolean {
        val f = file(c, info, x)
        return !f.exists() || System.currentTimeMillis() - f.lastModified() > TTL_MS
    }

    private fun upcoming(l: List<EpgNow>, limit: Int): List<EpgNow> {
        val now = System.currentTimeMillis() / 1000
        return l.filter { it.end == 0L || it.end > now }.take(limit)
    }

    private fun read(f: File): Pair<JSONObject, List<EpgNow>>? = try {
        val o = JSONObject(f.readText())
        val a = o.getJSONArray("d")
        val l = ArrayList<EpgNow>(a.length())
        for (i in 0 until a.length()) a.getJSONObject(i).let { l.add(EpgNow(it.optString("t"), it.optLong("s"), it.optLong("e"))) }
        Pair(o, l)
    } catch (e: Exception) { null }

    fun cached(c: Context, info: ListInfo, x: Item, limit: Int): List<EpgNow>? =
        read(file(c, info, x))?.second?.let { upcoming(it, limit) }?.takeIf { it.isNotEmpty() }

    /** Busca na rede. null = nada novo (manter o que já está na tela). */
    fun fetch(c: Context, info: ListInfo, x: Item, limit: Int): List<EpgNow>? {
        val primary = if (info.type == "xtream") fetchXtream(c, info, x) else null
        if (primary != null && primary.isNotEmpty()) return upcoming(primary, limit)
        return fromReserve(c, x, limit) ?: cached(c, info, x, limit)
    }

    private fun fetchXtream(c: Context, info: ListInfo, x: Item): List<EpgNow>? {
        if (System.currentTimeMillis() < blockedUntil) return null
        val f = file(c, info, x)
        val old = read(f)
        var con: HttpURLConnection? = null
        return try {
            con = URL(Loader.api(info) + "&action=get_short_epg&stream_id=" + x.id + "&limit=10").openConnection() as HttpURLConnection
            con.connectTimeout = 4000
            con.readTimeout = 6000
            con.setRequestProperty("User-Agent", UA)
            old?.first?.optString("etag")?.takeIf { it.isNotEmpty() }?.let { con.setRequestProperty("If-None-Match", it) }
            old?.first?.optString("mod")?.takeIf { it.isNotEmpty() }?.let { con.setRequestProperty("If-Modified-Since", it) }
            val code = con.responseCode
            if (code == 304 && old != null) {
                f.setLastModified(System.currentTimeMillis())
                fails = 0
                return old.second
            }
            if (code !in 200..299) throw Exception("EPG $code")
            val list = Loader.parseEpg(JSONObject(con.inputStream.bufferedReader().use { it.readText() }))
            val a = JSONArray()
            for (p in list) a.put(JSONObject().put("t", p.title).put("s", p.start).put("e", p.end))
            f.writeText(JSONObject().put("etag", con.getHeaderField("ETag") ?: "")
                .put("mod", con.getHeaderField("Last-Modified") ?: "").put("d", a).toString())
            fails = 0
            list
        } catch (e: Exception) {
            if (++fails >= 3) { blockedUntil = System.currentTimeMillis() + 60_000; fails = 0 }
            null
        } finally {
            con?.disconnect()
        }
    }

    // ---------- XMLTV reserva ----------
    private fun fromReserve(c: Context, x: Item, limit: Int): List<EpgNow>? {
        val url = reserveUrl(c)
        if (url.isEmpty()) return null
        val cat = Session.catalog ?: return null
        val tag = url + "|" + (Session.info?.id ?: "")
        if ((tag != xmlFor || System.currentTimeMillis() > xmlNext) && !xmlBusy) {
            xmlBusy = true
            val app = c.applicationContext
            val wanted = HashSet<String>()
            for (ch in cat.live) {
                if (ch.epgId.isNotEmpty()) wanted.add(ch.epgId.lowercase(Locale.ROOT))
                for (v in ch.variants) if (v.epgId.isNotEmpty()) wanted.add(v.epgId.lowercase(Locale.ROOT))
            }
            xmlExec.execute {
                try {
                    xmlMap = loadXml(app, url, wanted)
                    xmlNext = System.currentTimeMillis() + XML_TTL_MS
                } catch (e: Exception) {
                    xmlNext = System.currentTimeMillis() + 5 * 60_000   // falhou: mantém o anterior
                } finally {
                    xmlFor = tag
                    xmlBusy = false
                }
            }
        }
        for (id in listOf(x.epgId) + x.variants.map { it.epgId }) {
            val l = xmlMap[id.lowercase(Locale.ROOT)] ?: continue
            val u = upcoming(l, limit)
            if (u.isNotEmpty()) return u
        }
        return null
    }

    private fun loadXml(c: Context, url: String, wanted: Set<String>): Map<String, List<EpgNow>> {
        val f = File(dir(c), "reserve.xml")
        val meta = prefs(c)
        val same = meta.getString("epg_xml_url", "") == url && f.exists()
        try {
            val con = URL(url).openConnection() as HttpURLConnection
            con.connectTimeout = 5000
            con.readTimeout = 15000
            con.setRequestProperty("User-Agent", UA)
            if (same) {
                meta.getString("epg_xml_etag", "")?.takeIf { it.isNotEmpty() }?.let { con.setRequestProperty("If-None-Match", it) }
                meta.getString("epg_xml_mod", "")?.takeIf { it.isNotEmpty() }?.let { con.setRequestProperty("If-Modified-Since", it) }
            }
            try {
                val code = con.responseCode
                if (code != 304) {
                    if (code !in 200..299) throw Exception("XMLTV $code")
                    val tmp = File(dir(c), "reserve.part")
                    val limit = System.currentTimeMillis() + 60_000
                    var total = 0L
                    con.inputStream.use { i -> tmp.outputStream().use { o ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = i.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > XML_MAX_BYTES || System.currentTimeMillis() > limit) throw Exception("XMLTV grande ou lento")
                            o.write(buf, 0, n)
                        }
                    } }
                    if (!tmp.renameTo(f)) { tmp.copyTo(f, true); tmp.delete() }
                    meta.edit().putString("epg_xml_url", url).putString("epg_xml_etag", con.getHeaderField("ETag") ?: "")
                        .putString("epg_xml_mod", con.getHeaderField("Last-Modified") ?: "").apply()
                }
            } finally {
                con.disconnect()
            }
        } catch (e: Exception) {
            if (!same) throw e   // sem cópia desta URL para usar
        }
        return parseXml(f, wanted)
    }

    private fun open(f: File): InputStream {
        val s = BufferedInputStream(f.inputStream())
        s.mark(2)
        val gz = s.read() == 0x1f && s.read() == 0x8b
        s.reset()
        return if (gz) GZIPInputStream(s) else s
    }

    private fun parseXml(f: File, wanted: Set<String>): Map<String, List<EpgNow>> {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
        fun ts(s: String?): Long = try { fmt.parse(s!!)!!.time / 1000 } catch (e: Exception) { 0L }
        val now = System.currentTimeMillis() / 1000
        val out = HashMap<String, ArrayList<EpgNow>>()
        open(f).use { input ->
            val p = Xml.newPullParser()
            p.setInput(input, null)
            var id = ""
            var start = 0L
            var end = 0L
            var keep = false
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "programme") {
                    id = (p.getAttributeValue(null, "channel") ?: "").lowercase(Locale.ROOT)
                    keep = id in wanted
                    if (keep) {
                        start = ts(p.getAttributeValue(null, "start"))
                        end = ts(p.getAttributeValue(null, "stop"))
                        keep = end > now - 3600 && start < now + 86400
                    }
                } else if (ev == XmlPullParser.START_TAG && p.name == "title" && keep) {
                    val l = out.getOrPut(id) { ArrayList() }
                    if (l.size < 30) l.add(EpgNow(p.nextText().trim(), start, end))
                    keep = false
                }
                ev = p.next()
            }
        }
        for (l in out.values) l.sortBy { it.start }
        return out
    }
}
