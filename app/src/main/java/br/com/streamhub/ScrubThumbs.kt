package br.com.streamhub

import android.graphics.Bitmap
import android.util.LruCache

/**
 * Quadros reais do filme/episódio para a faixa de miniaturas ao adiantar.
 * Eles vêm do próprio player (sem abrir outra conexão com o servidor): ficam guardados de 10 em 10 segundos.
 */
class ScrubThumbs {
    companion object {
        const val BUCKET_MS = 10_000L
        fun bucket(ms: Long): Long = (ms / BUCKET_MS) * BUCKET_MS
    }

    private val cache = LruCache<Long, Bitmap>(90)

    fun put(ms: Long, b: Bitmap) { synchronized(cache) { cache.put(bucket(ms), b) } }
    fun has(ms: Long): Boolean = synchronized(cache) { cache.get(bucket(ms)) != null }
    fun get(ms: Long): Bitmap? = synchronized(cache) { cache.get(bucket(ms)) }

    /** O quadro guardado mais perto dessa posição (para a miniatura nunca ficar vazia enquanto o certo não chega). */
    fun nearest(ms: Long): Bitmap? = synchronized(cache) {
        val snap = cache.snapshot()
        var best: Bitmap? = null
        var bd = Long.MAX_VALUE
        for ((k, v) in snap) {
            val d = Math.abs(k - bucket(ms))
            if (d < bd) { bd = d; best = v }
        }
        best
    }

    fun close() { synchronized(cache) { cache.evictAll() } }
}
