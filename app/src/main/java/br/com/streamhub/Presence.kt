package br.com.streamhub

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Painel do gestor (Firestore, pelas APIs REST, sem biblioteca extra):
 *  - [fetchAparelho]: lê o cadastro do aparelho (coleção "aparelhos"), criado no painel.
 *  - [start]/[stop]: enquanto um vídeo toca, avisa a cada 45 s o que está sendo assistido (coleção "online").
 * Envia só: ID do aparelho, nome do cliente (do cadastro), título e tipo. Nada de localização ou dados pessoais.
 */
object Presence {
    private const val BEAT_MS = 45_000L
    private const val FIRST_BEAT_MS = 6_000L

    private val base get() = "projects/${Cloud.FIREBASE_PROJECT_ID}/databases/(default)/documents"
    private fun api(path: String) = "https://firestore.googleapis.com/v1/$path?key=${Cloud.FIREBASE_API_KEY}"

    // ---------- cadastro do aparelho ----------
    class Aparelho(val entry: License.Entry?, val serverTime: Long)

    /** GET aparelhos/{id}. 404 = ainda não cadastrado (entry = null). Qualquer outro erro lança exceção. */
    fun fetchAparelho(id: String): Aparelho {
        val con = URL(api("$base/aparelhos/$id")).openConnection() as HttpURLConnection
        con.connectTimeout = 6000
        con.readTimeout = 8000
        con.useCaches = false
        con.setRequestProperty("Cache-Control", "no-cache")
        try {
            val code = con.responseCode
            val date = con.date
            if (code == 404) return Aparelho(null, date)
            if (code !in 200..299) throw Exception("Firestore respondeu $code")
            val text = con.inputStream.bufferedReader().use { it.readText() }
            val f = JSONObject(text).optJSONObject("fields") ?: JSONObject()
            fun s(k: String): String = f.optJSONObject(k)?.optString("stringValue", "")?.trim().orEmpty()
            val ativo = f.optJSONObject("ativo")?.optBoolean("booleanValue", false) ?: false
            return Aparelho(License.Entry(ativo, s("validade"), s("cliente"), s("servidor"), s("usuario"), s("senha"), s("url")), date)
        } finally {
            con.disconnect()
        }
    }

    // ---------- "assistindo agora" ----------
    private val ex = Executors.newSingleThreadExecutor()   // uma fila só: o "parou" nunca passa na frente do "assistindo"
    private var ctx: Context? = null
    private var info: (() -> Pair<String, Int>)? = null
    private var curTitle = ""
    private var startedAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            if (ctx == null) return
            beat()
            Net.ui.postDelayed(this, BEAT_MS)
        }
    }

    /** Liga o aviso (chame no onResume do player). [infoFn] devolve (título, tipo) do que está tocando: tipo 0 = canal, 1 = filme, 2 = série. */
    fun start(c: Context, infoFn: () -> Pair<String, Int>) {
        if (!Cloud.configured) return
        ctx = c.applicationContext
        info = infoFn
        Net.ui.removeCallbacks(tick)
        // o 1º aviso sai alguns segundos depois: a rede e a CPU ficam livres para o vídeo abrir primeiro
        Net.ui.postDelayed(tick, FIRST_BEAT_MS)
    }

    /** Desliga e tira o aparelho da lista "ao vivo" (chame no onPause do player). */
    fun stop() {
        val c = ctx ?: return
        ctx = null
        info = null
        curTitle = ""
        Net.ui.removeCallbacks(tick)
        val id = License.deviceId(c)
        ex.execute {
            try { commit(JSONArray().put(JSONObject().put("delete", "$base/online/$id"))) } catch (e: Exception) { }
        }
    }

    private fun str(v: String) = JSONObject().put("stringValue", v)
    private fun num(v: Long) = JSONObject().put("integerValue", v.toString())

    private fun beat() {
        val c = ctx ?: return
        val (titulo, tipo) = try { info?.invoke() } catch (e: Exception) { null } ?: return
        if (titulo.isBlank()) return
        val now = SystemClock.elapsedRealtime()
        if (titulo != curTitle) { curTitle = titulo; startedAt = now }
        val id = License.deviceId(c)
        val cliente = License.entry(c)?.cliente.orEmpty()
        val fields = JSONObject()
            .put("titulo", str(titulo.take(200)))
            .put("cliente", str(cliente.take(100)))
            .put("tipo", num(tipo.toLong()))
            .put("segundos", num((now - startedAt) / 1000))
        // "ts" é preenchido pelo servidor do Firebase (não depende do relógio do aparelho)
        val w = JSONObject()
            .put("update", JSONObject().put("name", "$base/online/$id").put("fields", fields))
            .put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "ts").put("setToServerValue", "REQUEST_TIME")))
        ex.execute { try { commit(JSONArray().put(w)) } catch (e: Exception) { } }
    }

    private fun commit(writes: JSONArray) {
        val con = URL(api("$base:commit")).openConnection() as HttpURLConnection
        con.requestMethod = "POST"
        con.connectTimeout = 8000
        con.readTimeout = 10000
        con.doOutput = true
        con.setRequestProperty("Content-Type", "application/json")
        try {
            con.outputStream.use { it.write(JSONObject().put("writes", writes).toString().toByteArray(Charsets.UTF_8)) }
            val code = con.responseCode
            (if (code in 200..299) con.inputStream else con.errorStream)?.close()
        } finally {
            con.disconnect()
        }
    }
}
