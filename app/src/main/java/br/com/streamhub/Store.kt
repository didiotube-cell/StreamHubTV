package br.com.streamhub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Store {
    private fun p(c: Context) = c.getSharedPreferences("streamhub", Context.MODE_PRIVATE)

    // ---------- listas ----------
    fun lists(c: Context): MutableList<ListInfo> {
        val out = ArrayList<ListInfo>()
        try {
            val a = JSONArray(p(c).getString("lists", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(ListInfo(o.getString("id"), o.getString("name"), o.getString("type"),
                    o.optString("server"), o.optString("user"), o.optString("pass"), o.optString("url"), o.optInt("avatar"), o.optString("photo")))
            }
        } catch (e: Exception) { }
        return out
    }

    fun saveLists(c: Context, l: List<ListInfo>) {
        val a = JSONArray()
        for (x in l) {
            a.put(JSONObject().put("id", x.id).put("name", x.name).put("type", x.type)
                .put("server", x.server).put("user", x.user).put("pass", x.pass).put("url", x.url).put("avatar", x.avatar).put("photo", x.photo))
        }
        p(c).edit().putString("lists", a.toString()).apply()
    }

    fun active(c: Context): String = p(c).getString("active", "") ?: ""
    fun setActive(c: Context, id: String) { p(c).edit().putString("active", id).apply() }

    // ---------- favoritos ----------
    fun favs(c: Context): Set<String> = HashSet<String>(p(c).getStringSet("favs", emptySet()) ?: emptySet())

    fun isFav(c: Context, key: String) = key in favs(c)

    fun toggleFav(c: Context, key: String): Boolean {
        val s = HashSet<String>(favs(c))
        val on = if (key in s) { s.remove(key); false } else { s.add(key); true }
        p(c).edit().putStringSet("favs", s).apply()
        return on
    }

    // ---------- histórico ----------
    private fun histObj(c: Context): JSONObject =
        try { JSONObject(p(c).getString("hist", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    fun history(c: Context): List<Hist> {
        val out = ArrayList<Hist>()
        val o = histObj(c)
        val ks = o.keys()
        while (ks.hasNext()) {
            val k = ks.next()
            val h = o.optJSONObject(k) ?: continue
            out.add(Hist(k, h.optString("t"), h.optString("p"), h.optString("u"),
                h.optInt("k"), h.optLong("pos"), h.optLong("d"), h.optLong("time")))
        }
        out.sortByDescending { it.time }
        return out
    }

    fun getPos(c: Context, key: String): Long = histObj(c).optJSONObject(key)?.optLong("pos") ?: 0L

    // ---------- Continuar assistindo (deduplicado) ----------
    /**
     * Normaliza o título de um item do histórico para a chave do grupo:
     * episódios de uma série viram o nome da série ("Série X – T2 E5",
     * "Série X S01E01" ou key com "|ep|" -> "Série X"); filmes e itens
     * diretos usam a própria key. Assim cada filme/série aparece uma só vez.
     */
    fun continueGroupKey(h: Hist): String {
        val t = h.title.trim()
        // episódio Xtream: título "Nome da série – T<n> E<n>"
        val dash = t.indexOf(" – T")
        if (dash > 0) return t.substring(0, dash).trim().lowercase()
        // episódio M3U: "Nome da série S01E01" / "Nome S1E2"
        val m = Regex("""^(.*?)\s+[Ss]\d{1,2}[Ee]\d{1,2}\b.*$""").find(t)
        if (m != null) return m.groupValues[1].trim().lowercase()
        // episódio pela key ("...|ep|..."): o título já é o da série + episódio;
        // tira um sufixo " - Ep. n" / " Episódio n" que sobrar
        if (h.key.contains("|ep|")) {
            return t.replace(Regex("""\s+[-–]\s*(Ep\.?|Episódio)\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+E\d+\s*$"""), "").trim().lowercase()
        }
        return h.key
    }

    /**
     * "Continuar assistindo" sem duplicados: recebe Store.history()
     * (já ordenado por tempo desc), filtra pelo perfil (listId) e agrupa
     * por título (continueGroupKey). Fica só o PRIMEIRO (mais recente) de
     * cada grupo, com o progresso (pos/dur) desse episódio mais recente.
     * No máximo 30 cartões. O salvamento não muda: cada episódio continua
     * gravado separado no histórico; só a exibição deduplica.
     */
    fun continueWatching(c: Context, listId: String): List<Hist> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<Hist>()
        for (h in history(c)) {
            if (listId.isNotEmpty() && !h.key.startsWith(listId + "|")) continue
            val g = continueGroupKey(h)
            if (!seen.add(g)) continue
            out.add(h)
            if (out.size >= 30) break
        }
        return out
    }

    fun putHist(c: Context, h: Hist) {
        val o = histObj(c)
        o.put(h.key, JSONObject().put("t", h.title).put("p", h.poster).put("u", h.url)
            .put("k", h.kind).put("pos", h.pos).put("d", h.dur).put("time", h.time))
        if (o.length() > 60) {
            val times = ArrayList<Pair<String, Long>>()
            val ks = o.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                times.add(Pair(k, o.optJSONObject(k)?.optLong("time") ?: 0L))
            }
            times.sortBy { it.second }
            for (i in 0 until (times.size - 60)) o.remove(times[i].first)
        }
        p(c).edit().putString("hist", o.toString()).apply()
    }

    fun removeHist(c: Context, key: String) {
        val o = histObj(c)
        o.remove(key)
        p(c).edit().putString("hist", o.toString()).apply()
    }

    fun clearHist(c: Context) { p(c).edit().putString("hist", "{}").apply() }

    // ---------- fundo da tela do filme ----------
    /** 0 = só banner, 1 = trailer sem som, 2 = trailer com som */
    fun trailerMode(c: Context): Int = p(c).getInt("trailer_mode", 0)
    fun setTrailerMode(c: Context, m: Int) { p(c).edit().putInt("trailer_mode", m).apply() }

    /** Anti-travamento dos canais ao vivo: buffer maior (abre um pouco mais devagar, trava menos). */
    fun antiFreeze(c: Context): Boolean = p(c).getBoolean("anti_freeze", false)
    fun setAntiFreeze(c: Context, on: Boolean) { p(c).edit().putBoolean("anti_freeze", on).apply() }

    // ---------- assistidos ----------
    fun isWatched(c: Context, key: String): Boolean = key in (p(c).getStringSet("watched", emptySet()) ?: emptySet())

    fun setWatched(c: Context, key: String, on: Boolean) {
        val s = HashSet<String>(p(c).getStringSet("watched", emptySet()) ?: emptySet())
        if (on) s.add(key) else s.remove(key)
        p(c).edit().putStringSet("watched", s).apply()
    }

    // ---------- controle dos pais ----------
    fun parentalOn(c: Context) = p(c).getBoolean("parental", false)
    fun setParental(c: Context, on: Boolean) { p(c).edit().putBoolean("parental", on).apply() }
    fun pin(c: Context): String = p(c).getString("pin", "") ?: ""
    fun setPin(c: Context, pin: String) { p(c).edit().putString("pin", pin).apply() }
}
