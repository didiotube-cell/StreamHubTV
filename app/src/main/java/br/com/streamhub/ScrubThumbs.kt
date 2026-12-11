package br.com.streamhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.TextureView
import android.widget.FrameLayout
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.concurrent.Executors

/**
 * Miniaturas (quadros) do filme para a barra de adiantar, como na Netflix.
 * 1) tenta ler os quadros direto do link (rápido);
 * 2) se o aparelho/servidor não deixar, usa um segundo player mudo e pequeno que pula até cada ponto e tira a "foto".
 * Se nada funcionar, a faixa continua só com os horários (o player mostra o pôster no lugar, nunca fica escuro).
 */
class ScrubThumbs(private val ctx: Context, private val host: FrameLayout, private val url: String) {
    companion object {
        const val BUCKET_MS = 10_000L
        fun bucket(ms: Long): Long = (ms / BUCKET_MS) * BUCKET_MS
    }

    private val cache = LruCache<Long, Bitmap>(40)
    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "scrub-thumbs").apply { isDaemon = true } }
    private val pending = HashSet<Long>()
    @Volatile private var wanted: Set<Long> = emptySet()
    @Volatile private var closed = false
    @Volatile private var misses = 0
    @Volatile private var useExo = false
    private var lastWanted: List<Long> = emptyList()
    private var onLoaded: () -> Unit = {}
    private var mmr: MediaMetadataRetriever? = null
    private var mmrDead = false
    private var grabber: Grabber? = null

    fun get(ms: Long): Bitmap? = synchronized(cache) { cache.get(bucket(ms)) }
    private fun has(k: Long): Boolean = synchronized(cache) { cache.get(k) != null }
    private fun put(k: Long, b: Bitmap) { synchronized(cache) { cache.put(k, b) } }

    /** Pede os quadros dessas posições (os que já saíram da tela são descartados da fila). */
    fun want(positions: List<Long>, loaded: () -> Unit) {
        if (closed) return
        onLoaded = loaded
        val b = positions.map { bucket(it) }
        lastWanted = b
        wanted = b.toSet()
        if (useExo) { grabber?.want(b); return }
        for (k in b) {
            if (has(k) || !pending.add(k)) continue
            exec.execute {
                try {
                    if (closed || useExo || k !in wanted) return@execute
                    val bmp = extract(k)
                    if (bmp != null) {
                        put(k, bmp)
                        main.post { if (!closed) onLoaded() }
                    } else if (++misses >= 2 && !closed) {
                        main.post { switchToExo() }
                    }
                } catch (e: Throwable) {
                    if (++misses >= 2 && !closed) main.post { switchToExo() }
                } finally {
                    main.post { pending.remove(k) }
                }
            }
        }
    }

    private fun switchToExo() {
        if (useExo || closed) return
        useExo = true
        try {
            val g = Grabber(ctx, host, url, { k -> has(k) }, { k, b -> put(k, b); if (!closed) onLoaded() })
            grabber = g
            g.want(lastWanted)
        } catch (e: Throwable) {
            // sem como gerar quadros: ficam só os horários
        }
    }

    private fun extract(k: Long): Bitmap? {
        if (mmrDead) return null
        var r = mmr
        if (r == null) {
            r = MediaMetadataRetriever()
            try {
                if (url.startsWith("http")) r.setDataSource(url, hashMapOf("User-Agent" to UA))
                else r.setDataSource(url)
            } catch (e: Throwable) {
                mmrDead = true
                misses = 99
                try { r.release() } catch (e2: Throwable) { }
                return null
            }
            mmr = r
        }
        val src = r.getFrameAtTime((k + BUCKET_MS / 2) * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        val w = 320
        val h = maxOf(1, src.height * w / maxOf(1, src.width))
        val out = if (src.width > w) Bitmap.createScaledBitmap(src, w, h, true) else src
        if (out !== src) src.recycle()
        return out
    }

    fun close() {
        closed = true
        grabber?.close()
        grabber = null
        exec.execute {
            try { mmr?.release() } catch (e: Throwable) { }
            mmr = null
        }
        exec.shutdown()
    }

    /** Segundo player pequeno, mudo, só para tirar os quadros (pula até cada ponto e copia a imagem). */
    private class Grabber(
        ctx: Context, private val host: FrameLayout, url: String,
        private val has: (Long) -> Boolean, private val got: (Long, Bitmap) -> Unit
    ) {
        private val h = Handler(Looper.getMainLooper())
        private val tv = TextureView(ctx)
        private val player: ExoPlayer
        private val queue = ArrayList<Long>()
        private var cur = -1L
        private var busy = false
        private var errors = 0
        private var dead = false
        private val timeout = Runnable { finish() }
        private val grabRun = Runnable { grab() }

        init {
            // decodificador por software primeiro: não disputa o decodificador de hardware com o filme que está passando
            val sel = MediaCodecSelector { mime, secure, tunneling ->
                MediaCodecUtil.getDecoderInfos(mime, secure, tunneling).sortedBy {
                    if (it.name.startsWith("OMX.google.") || it.name.startsWith("c2.android.")) 0 else 1
                }
            }
            val rf = DefaultRenderersFactory(ctx).setEnableDecoderFallback(true).setMediaCodecSelector(sel)
            val http = DefaultHttpDataSource.Factory().setUserAgent(UA).setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10000).setReadTimeoutMs(15000)
            player = ExoPlayer.Builder(ctx, rf).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setMaxVideoSize(640, 360)
                .setForceLowestBitrate(true)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            player.volume = 0f
            player.playWhenReady = false
            player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            // fica atrás do filme, quase transparente, mas "desenhado" para receber os quadros
            tv.alpha = 0.02f
            host.addView(tv, 0, FrameLayout.LayoutParams(320, 180))
            player.setVideoTextureView(tv)
            player.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    if (busy) { h.removeCallbacks(grabRun); h.postDelayed(grabRun, 100) }
                }
                override fun onPlayerError(error: PlaybackException) {
                    if (++errors >= 3) { dead = true; queue.clear() }
                    finish()
                }
            })
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
        }

        fun want(list: List<Long>) {
            if (dead) return
            queue.clear()
            for (k in list) if (!has(k) && k != cur) queue.add(k)
            next()
        }

        private fun next() {
            if (busy || dead) return
            while (queue.isNotEmpty()) {
                val k = queue.removeAt(0)
                if (has(k)) continue
                busy = true
                cur = k
                player.seekTo(k + BUCKET_MS / 2)
                h.removeCallbacks(timeout)
                h.postDelayed(timeout, 6000)
                return
            }
        }

        private fun finish() {
            h.removeCallbacks(timeout)
            h.removeCallbacks(grabRun)
            busy = false
            cur = -1L
            next()
        }

        private fun grab() {
            if (!busy) return
            val k = cur
            try {
                val bmp = tv.getBitmap(320, 180)
                if (bmp != null && !mostlyBlack(bmp)) got(k, bmp)
            } catch (e: Throwable) { }
            finish()
        }

        private fun mostlyBlack(b: Bitmap): Boolean {
            var sum = 0L
            var n = 0
            for (i in 1..5) for (j in 1..5) {
                val p = b.getPixel(b.width * i / 6, b.height * j / 6)
                sum += Color.red(p) + Color.green(p) + Color.blue(p)
                n += 3
            }
            return sum / n < 10
        }

        fun close() {
            dead = true
            h.removeCallbacksAndMessages(null)
            try { player.release() } catch (e: Throwable) { }
            try { host.removeView(tv) } catch (e: Throwable) { }
        }
    }
}
