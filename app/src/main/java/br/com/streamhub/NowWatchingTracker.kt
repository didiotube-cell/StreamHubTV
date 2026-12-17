package br.com.streamhub

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * "Assistindo agora": informa ao gestor o que cada aparelho está reproduzindo.
 *
 * Como funciona (reaproveita o que já existe no app):
 *  - Cliente  = License.deviceId() (DNET-XXXXXXXX) + nome vindo da licença salva (License.entry()).
 *  - Perfil   = Session.info (id e nome; NUNCA envia servidor/usuário/senha da lista).
 *  - Destino  = Firestore do projeto já configurado em Cloud.kt, documento  nowWatching/{DNET-XXXXXXXX}
 *               (um documento por aparelho, sobrescrito a cada envio). Autenticação anônima do Firebase.
 *  - Heartbeat a cada 30 s (Handler principal + 1 thread de rede própria); o gestor considera "online"
 *    quem enviou sinal nos últimos 90 s, então fechar o app à força também some da lista.
 *  - Sem vazamento: guarda só o Application e uma WeakReference da Activity; ao parar/destruir a tela dona,
 *    o rastreador se encerra sozinho (ActivityLifecycleCallbacks) e remove o heartbeat.
 *
 * Todas as funções públicas podem ser chamadas de qualquer thread.
 */
object NowWatchingTracker {
    /** Liga/desliga o recurso inteiro. */
    const val ENABLED = true

    private const val HEARTBEAT_MS = 30_000L
    private const val COLLECTION = "nowWatching"

    const val LIVE = "live"
    const val MOVIE = "movie"
    const val SERIES = "series"
    const val TRAILER = "trailer"

    private const val PLAYING = "playing"
    private const val PAUSED = "paused"
    private const val STOPPED = "stopped"

    private data class Snap(
        val key: String, val type: String, val title: String, val subtitle: String,
        val profileId: String, val profileName: String, val startedAt: Long, val status: String
    )

    // ---- estado (só mexe na thread principal) ----
    private var app: Application? = null
    private var owner: WeakReference<Activity>? = null
    private var cur: Snap? = null
    private var hooked = false

    /** Geração: cada start/stop incrementa; envios de heartbeat antigos são descartados na thread de rede. */
    private val gen = AtomicInteger()
    @Volatile private var disabled = false

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "now-watching").apply { isDaemon = true } }

    private val beat = object : Runnable {
        override fun run() {
            val s = cur ?: return
            send(s, gen.get(), false)
            Net.ui.postDelayed(this, HEARTBEAT_MS)
        }
    }

    // =====================================================================================
    //  API pública
    // =====================================================================================

    /** Começou (ou trocou) o conteúdo. Chame quando a reprodução realmente iniciar. */
    fun start(act: Activity, type: String, key: String, title: String, subtitle: String = "") {
        if (!ENABLED) return
        onMain { begin(act, type, key, title, subtitle) }
    }

    /** Canal ao vivo, filme ou item direto do catálogo. */
    fun startItem(act: Activity, item: Item) =
        start(act, typeOf(item.kind), item.key, item.title)

    /** Episódio de série: título = série, subtítulo = "T1 E3 · nome do episódio". */
    fun startEpisode(act: Activity, seriesTitle: String, ep: Episode) =
        start(act, SERIES, ep.key, seriesTitle, "T" + ep.season + " E" + ep.num + (if (ep.title.isNotBlank()) " · " + ep.title else ""))

    /** Pausou / retomou (continua aparecendo, com o selo "pausado"). */
    fun setPaused(paused: Boolean) = onMain {
        val s = cur ?: return@onMain
        val want = if (paused) PAUSED else PLAYING
        if (s.status == want) return@onMain
        val n = s.copy(status = want)
        cur = n
        send(n, gen.get(), false)
    }

    /** Parou: fim do vídeo, voltou do player, onStop/onDestroy. Pode chamar à vontade (ignora se já parado). */
    fun stop() = onMain { halt() }

    // =====================================================================================
    //  Interno
    // =====================================================================================

    private fun typeOf(kind: Int) = when (kind) {
        K_LIVE -> LIVE
        K_MOVIE -> MOVIE
        else -> SERIES
    }

    private fun onMain(r: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) r() else Net.ui.post { r() }
    }

    private fun begin(act: Activity, type: String, key: String, title: String, subtitle: String) {
        if (act.isFinishing) return
        hook(act.application)
        val old = cur
        if (old != null && old.key == key && old.type == type && owner?.get() === act) {
            // mesmo conteúdo: só garante que está como "tocando"
            if (old.status != PLAYING) setPaused(false)
            return
        }
        owner = WeakReference(act)
        val info = Session.info
        val s = Snap(key, type, title, subtitle, info?.id.orEmpty(), info?.name.orEmpty(), System.currentTimeMillis(), PLAYING)
        cur = s
        val g = gen.incrementAndGet()
        Net.ui.removeCallbacks(beat)
        send(s, g, false)
        Net.ui.postDelayed(beat, HEARTBEAT_MS)
    }

    private fun halt() {
        val s = cur ?: return
        cur = null
        owner = null
        Net.ui.removeCallbacks(beat)
        val g = gen.incrementAndGet()   // invalida qualquer heartbeat que ainda esteja na fila
        send(s.copy(status = STOPPED), g, true)
    }

    private fun hook(a: Application) {
        if (hooked) return
        hooked = true
        app = a
        a.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStopped(activity: Activity) { if (owner?.get() === activity) halt() }
            override fun onActivityDestroyed(activity: Activity) { if (owner?.get() === activity) halt() }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
    }

    private fun send(s: Snap, g: Int, force: Boolean) {
        io.execute {
            if (disabled) return@execute
            if (!force && g != gen.get()) return@execute
            val c = app ?: return@execute
            try { push(c, s) } catch (e: Exception) { /* sem rede: o próximo heartbeat tenta de novo */ }
        }
    }

    // ---------- envio (thread de rede) ----------
    private fun str(v: String) = JSONObject().put("stringValue", v.take(200))
    private fun num(v: Long) = JSONObject().put("integerValue", v.toString())

    private fun push(c: Context, s: Snap) {
        if (!Cloud.configured) return
        if (s.status != STOPPED && LicenseGuard.blocked != null) return
        val lic = License.entry(c) ?: return          // aparelho ainda não ativado
        val id = License.deviceId(c)
        val project = Cloud.FIREBASE_PROJECT_ID
        val fields = JSONObject()
            .put("clientId", str(id))
            .put("clientName", str(lic.cliente))
            .put("profileId", str(s.profileId))
            .put("profileName", str(s.profileName))
            .put("type", str(s.type))
            .put("itemKey", str(s.key))
            .put("title", str(s.title))
            .put("subtitle", str(s.subtitle))
            .put("status", str(s.status))
            .put("startedAt", num(s.startedAt))
            .put("clientAt", num(System.currentTimeMillis()))
        val write = JSONObject()
            .put("update", JSONObject()
                .put("name", "projects/$project/databases/(default)/documents/$COLLECTION/$id")
                .put("fields", fields))
            .put("updateTransforms", JSONArray().put(JSONObject()
                .put("fieldPath", "serverAt").put("setToServerValue", "REQUEST_TIME")))
        val body = JSONObject().put("writes", JSONArray().put(write)).toString()
        val url = "https://firestore.googleapis.com/v1/projects/$project/databases/(default)/documents:commit"

        var tok = token(c, false) ?: return
        var r = http(url, body, tok, false)
        if (r.code == 401 || r.code == 403) {           // token velho/revogado: renova uma vez e repete
            tok = token(c, true) ?: return
            r = http(url, body, tok, false)
        }
    }

    // ---------- autenticação anônima do Firebase (própria, não mexe na conta de e-mail do Cloud) ----------
    private class Resp(val code: Int, val body: String)

    private fun http(url: String, body: String, bearer: String?, form: Boolean): Resp {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 8000
            con.readTimeout = 10000
            con.useCaches = false
            con.requestMethod = "POST"
            con.setRequestProperty("Content-Type", if (form) "application/x-www-form-urlencoded" else "application/json; charset=utf-8")
            if (bearer != null) con.setRequestProperty("Authorization", "Bearer $bearer")
            con.doOutput = true
            con.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = con.responseCode
            val st = if (code in 200..299) con.inputStream else con.errorStream
            return Resp(code, st?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            con.disconnect()
        }
    }

    @Synchronized
    private fun token(c: Context, force: Boolean): String? {
        val p = c.getSharedPreferences("now_watching_auth", Context.MODE_PRIVATE)
        val key = Cloud.FIREBASE_API_KEY
        val tok = p.getString("idToken", "").orEmpty()
        if (!force && tok.isNotEmpty() && System.currentTimeMillis() < p.getLong("exp", 0L) - 60_000L) return tok

        val rt = p.getString("refresh", "").orEmpty()
        if (rt.isNotEmpty()) {
            val r = http("https://securetoken.googleapis.com/v1/token?key=$key",
                "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(rt, "UTF-8"), null, true)
            if (r.code in 200..299) return save(p, JSONObject(r.body))
            if (r.code != 400 && r.code != 401) return null     // erro temporário: tenta depois
            p.edit().clear().apply()                            // sessão inválida: cria outra anônima
        }
        val r = http("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$key",
            JSONObject().put("returnSecureToken", true).toString(), null, false)
        if (r.code in 200..299) return save(p, JSONObject(r.body))
        // "Anônimo" desativado no console: não adianta insistir nesta sessão do app
        if (r.body.contains("OPERATION_NOT_ALLOWED") || r.body.contains("ADMIN_ONLY_OPERATION")) disabled = true
        return null
    }

    private fun save(p: android.content.SharedPreferences, o: JSONObject): String {
        val idToken = o.optString("idToken", o.optString("id_token"))
        val secs = (o.optString("expiresIn", o.optString("expires_in", "3600"))).toLongOrNull() ?: 3600L
        p.edit()
            .putString("idToken", idToken)
            .putString("refresh", o.optString("refreshToken", o.optString("refresh_token")))
            .putLong("exp", System.currentTimeMillis() + secs * 1000L)
            .apply()
        return idToken
    }
}
