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
                    o.optString("server"), o.optString("user"), o.optString("pass"), o.optString("url"), o.optInt("avatar"), o.optString("photo"), o.optString("pin")))
            }
        } catch (e: Exception) { }
        return out
    }

    fun saveLists(c: Context, l: List<ListInfo>) {
        val a = JSONArray()
        for (x in l) {
            a.put(JSONObject().put("id", x.id).put("name", x.name).put("type", x.type)
                .put("server", x.server).put("user", x.user).put("pass", x.pass).put("url", x.url).put("avatar", x.avatar).put("photo", x.photo).put("pin", x.pin))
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
                h.optInt("k"), h.optLong("pos"), h.optLong("d"), h.optLong("time"), h.optString("s")))
        }
        out.sortByDescending { it.time }
        return out
    }

    fun getPos(c: Context, key: String): Long = histObj(c).optJSONObject(key)?.optLong("pos") ?: 0L

    fun getDur(c: Context, key: String): Long = histObj(c).optJSONObject(key)?.optLong("d") ?: 0L

    // ---------- aviso "Atualizar lista" (a cada 24 horas) ----------
    private const val HINT_EVERY_MS = 24L * 60 * 60 * 1000

    fun refreshHintDue(c: Context): Boolean {
        val last = p(c).getLong("refresh_hint_at", 0L)
        val now = System.currentTimeMillis()
        return last <= 0L || last > now || now - last >= HINT_EVERY_MS
    }

    fun markRefreshHint(c: Context) { p(c).edit().putLong("refresh_hint_at", System.currentTimeMillis()).apply() }

    fun putHist(c: Context, h: Hist) {
        val o = histObj(c)
        if (h.series.isNotEmpty()) {
            // uma só entrada por série: some o episódio antigo
            val ks = ArrayList<String>()
            val it = o.keys()
            while (it.hasNext()) { val k = it.next(); if (k != h.key && o.optJSONObject(k)?.optString("s") == h.series) ks.add(k) }
            for (k in ks) o.remove(k)
        }
        o.put(h.key, JSONObject().put("t", h.title).put("p", h.poster).put("u", h.url)
            .put("k", h.kind).put("pos", h.pos).put("d", h.dur).put("time", h.time).put("s", h.series))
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

    /** Tira um filme/série do "Continuar assistindo" (só o registro e o progresso dele, no perfil ativo). */
    fun removeContinue(c: Context, h: Hist) {
        val o = histObj(c)
        val rm = ArrayList<String>()
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            val e = o.optJSONObject(k)
            val same = k == h.key ||
                (h.series.isNotEmpty() && e?.optString("s") == h.series) ||
                (h.series.isEmpty() && h.kind == K_SERIES && h.title.contains(" – ") &&
                    e?.optString("t")?.substringBefore(" – ") == h.title.substringBefore(" – ") &&
                    k.substringBefore("|") == h.key.substringBefore("|"))
            if (same) rm.add(k)
        }
        for (k in rm) o.remove(k)
        p(c).edit().putString("hist", o.toString()).apply()
    }

    fun clearHist(c: Context) { p(c).edit().putString("hist", "{}").apply() }

    // ---------- fundo da tela do filme ----------
    /** 0 = só banner, 1 = trailer sem som, 2 = trailer com som */
    fun trailerMode(c: Context): Int = p(c).getInt("trailer_mode", 2)
    fun setTrailerMode(c: Context, m: Int) { p(c).edit().putInt("trailer_mode", m).apply() }

    // ---------- série concluída (por perfil) ----------
    fun seriesDone(c: Context, profile: String, key: String): Boolean =
        p(c).getStringSet("series_done_$profile", null)?.contains(key) == true

    fun setSeriesDone(c: Context, profile: String, key: String, on: Boolean) {
        val s = HashSet<String>(p(c).getStringSet("series_done_$profile", emptySet()) ?: emptySet())
        if (on) s.add(key) else s.remove(key)
        p(c).edit().putStringSet("series_done_$profile", s).apply()
    }

    // ---------- modo sono (por perfil) ----------
    fun sleepOn(c: Context, profile: String): Boolean = p(c).getBoolean("sleep_on_$profile", false)
    fun sleepMin(c: Context, profile: String): Int = p(c).getInt("sleep_min_$profile", 60)
    fun setSleep(c: Context, profile: String, on: Boolean, minutes: Int) {
        p(c).edit().putBoolean("sleep_on_$profile", on).putInt("sleep_min_$profile", minutes).apply()
    }

    /** Anti-travas do player (canais, filmes e séries): buffer maior, qualidade limitada e reforço automático. Já vem ligado. */
    fun antiFreeze(c: Context): Boolean = p(c).getBoolean("anti_freeze", true)
    /** Nível aprendido neste aparelho: 0 = padrão, 1 = reforçado (até 720p), 2 = máximo (até 480p). */
    fun antiLevel(c: Context): Int = p(c).getInt("anti_level", 0).coerceIn(0, 2)
    fun setAntiLevel(c: Context, v: Int) { p(c).edit().putInt("anti_level", v.coerceIn(0, 2)).apply() }
    fun setAntiFreeze(c: Context, on: Boolean) { p(c).edit().putBoolean("anti_freeze", on).apply() }

    // ---------- avaliação (👎 👍 ❤) ----------
    fun rating(c: Context, key: String): Int = try { JSONObject(p(c).getString("ratings", "{}") ?: "{}").optInt(key, 0) } catch (e: Exception) { 0 }

    fun setRating(c: Context, key: String, v: Int) {
        val o = try { JSONObject(p(c).getString("ratings", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
        if (v == 0) o.remove(key) else o.put(key, v)
        p(c).edit().putString("ratings", o.toString()).apply()
    }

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
