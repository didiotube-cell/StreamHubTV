package br.com.streamhub

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.Executors

/**
 * Miniaturas (quadros) do filme para a barra de adiantar, como na Netflix.
 * Os quadros são lidos em segundo plano direto do link do vídeo; se o formato não permitir
 * (ex.: HLS), a faixa continua funcionando só com os horários.
 */
class ScrubThumbs(private val url: String) {
    companion object {
        const val BUCKET_MS = 10_000L
        fun bucket(ms: Long): Long = (ms / BUCKET_MS) * BUCKET_MS
    }

    private val cache = LruCache<Long, Bitmap>(30)
    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "scrub-thumbs").apply { isDaemon = true } }
    private val pending = HashSet<Long>()
    @Volatile private var wanted: Set<Long> = emptySet()
    @Volatile private var failed = false
    @Volatile private var closed = false
    private var mmr: MediaMetadataRetriever? = null

    fun get(ms: Long): Bitmap? = synchronized(cache) { cache.get(bucket(ms)) }

    /** Pede os quadros dessas posições (os que já saíram da tela são descartados da fila). */
    fun want(positions: List<Long>, onLoaded: () -> Unit) {
        if (failed || closed) return
        val b = positions.map { bucket(it) }
        wanted = b.toSet()
        for (k in b) {
            val has = synchronized(cache) { cache.get(k) != null }
            if (has || !pending.add(k)) continue
            exec.execute {
                try {
                    if (closed || failed || k !in wanted) return@execute
                    val bmp = extract(k) ?: return@execute
                    synchronized(cache) { cache.put(k, bmp) }
                    main.post { if (!closed) onLoaded() }
                } catch (e: Throwable) {
                    // um quadro que não abriu fica só com o horário
                } finally {
                    main.post { pending.remove(k) }
                }
            }
        }
    }

    private fun extract(k: Long): Bitmap? {
        var r = mmr
        if (r == null) {
            r = MediaMetadataRetriever()
            try {
                if (url.startsWith("http")) r.setDataSource(url, hashMapOf("User-Agent" to UA))
                else r.setDataSource(url)
            } catch (e: Throwable) {
                failed = true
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
        exec.execute {
            try { mmr?.release() } catch (e: Throwable) { }
            mmr = null
        }
        exec.shutdown()
    }
}
