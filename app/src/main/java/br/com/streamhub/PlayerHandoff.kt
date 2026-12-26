package br.com.streamhub

import android.content.Context
import android.os.Looper
import android.os.MessageQueue
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import java.net.InetAddress

/**
 * Entrega o player da prévia (aba Canais) para a tela cheia sem recarregar o canal:
 * a prévia oferece o ExoPlayer já tocando e o PlayerActivity o adota em vez de criar outro.
 */
object PlayerHandoff {
    // ---------- player pré-aquecido (abertura rápida de filme/série) ----------
    // Montar o ExoPlayer (renderizadores, seletor de faixas, carregamento das classes) custa de 100 a 400 ms na primeira
    // reprodução em TV box fraca. A tela de detalhes monta um player vazio em segundo plano; o PlayerActivity o adota.
    // Só vale com o anti-travas desligado e sem troca inteligente (mesma configuração do modo normal).
    private var warmP: ExoPlayer? = null
    private var warmLive = false
    private var warmAt = 0L
    private const val WARM_MAX_AGE_MS = 3 * 60 * 1000L

    /** Buffer do modo normal (anti-travas desligado). Usado também pelo PlayerActivity, para os dois ficarem iguais. */
    fun fastLoadControl(live: Boolean): DefaultLoadControl {
        val b = DefaultLoadControl.Builder()
        // 500 ms de vídeo já bastam para começar a tocar (era 700/1000): primeiro quadro mais cedo
        if (live) b.setBufferDurationsMs(6000, 30000, 500, 2500) else b.setBufferDurationsMs(15000, 60000, 500, 3000)
        return b.build()
    }

    fun httpFactory(): DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent(UA)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15000)
        .setReadTimeoutMs(25000)

    private fun build(app: Context, live: Boolean): ExoPlayer {
        val ts = DefaultTrackSelector(app)
        ts.setParameters(ts.buildUponParameters().setViewportSizeToPhysicalDisplaySize(app, true))
        val rf = DefaultRenderersFactory(app)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setEnableDecoderFallback(true)
            .setAllowedVideoJoiningTimeMs(2000)
        return ExoPlayer.Builder(app)
            .setRenderersFactory(rf)
            .setTrackSelector(ts)
            .setLoadControl(fastLoadControl(live))
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory()))
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    /**
     * Prepara um player vazio quando a tela estiver ociosa (não atrapalha a animação da tela). [url] (opcional):
     * também já resolve o endereço do servidor (DNS) em segundo plano. Chame na thread principal.
     */
    fun warm(c: Context, kind: Int, url: String = "") {
        val app = c.applicationContext
        if (url.startsWith("http")) {
            val host = try { java.net.URI(url).host } catch (e: Exception) { null }
            if (!host.isNullOrEmpty()) Net.bg.execute { try { InetAddress.getByName(host) } catch (e: Exception) { } }
        }
        val live = kind == K_LIVE
        val cur = warmP
        if (cur != null && warmLive == live && System.currentTimeMillis() - warmAt < WARM_MAX_AGE_MS) return
        clearWarm()
        Looper.myQueue().addIdleHandler(MessageQueue.IdleHandler {
            if (warmP == null) {
                try {
                    warmP = build(app, live)
                    warmLive = live
                    warmAt = System.currentTimeMillis()
                } catch (e: Exception) { warmP = null }
            }
            false
        })
    }

    /** Entrega o player pré-aquecido (se for do mesmo tipo e ainda recente); senão null (o chamador monta o seu). */
    fun takeWarm(kind: Int): ExoPlayer? {
        val x = warmP ?: return null
        warmP = null
        if (warmLive != (kind == K_LIVE) || System.currentTimeMillis() - warmAt >= WARM_MAX_AGE_MS) {
            try { x.release() } catch (e: Exception) { }
            return null
        }
        return x
    }

    fun clearWarm() {
        try { warmP?.release() } catch (e: Exception) { }
        warmP = null
    }

    private var p: ExoPlayer? = null
    private var url: String = ""

    fun offer(player: ExoPlayer, url: String) {
        clear()
        p = player
        this.url = url
    }

    /** Pega o player oferecido se for do mesmo link; senão devolve null (o chamador cria o seu). */
    fun take(url: String): ExoPlayer? {
        val x = p
        if (x != null && this.url == url) {
            p = null
            this.url = ""
            return x
        }
        return null
    }

    // ---- volta da tela cheia para a prévia: o player continua tocando, sem recarregar ----
    private var bp: ExoPlayer? = null
    private var bKey: String = ""
    private var bUrl: String = ""

    fun giveBack(player: ExoPlayer, key: String, url: String) {
        bp?.release()
        bp = player
        bKey = key
        bUrl = url
    }

    /** Devolve (player, chave do canal, link) se a tela cheia deixou o player para a prévia; senão null. */
    fun takeBack(): Triple<ExoPlayer, String, String>? {
        val x = bp ?: return null
        val r = Triple(x, bKey, bUrl)
        bp = null; bKey = ""; bUrl = ""
        return r
    }

    fun clearBack() {
        bp?.release()
        bp = null; bKey = ""; bUrl = ""
    }

    /** Descarta uma oferta que ninguém pegou (evita player vazando). */
    fun clear() {
        p?.release()
        p = null
        url = ""
    }
}
