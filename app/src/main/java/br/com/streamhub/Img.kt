package br.com.streamhub

import android.content.Context
import coil.imageLoader
import coil.request.ImageRequest

/** Escolhe o tamanho certo de cada imagem: capas leves e banners em HD. */
object Img {
    private val tmdb = Regex("(image\\.tmdb\\.org/t/p/)[^/]+/")

    private fun isTmdb(u: String) = u.contains("image.tmdb.org/t/p/")

    /** TVs/boxes de tela menor não precisam da capa grande: w185 baixa e decodifica bem mais rápido. */
    private val cardSize: String by lazy {
        val d = android.content.res.Resources.getSystem().displayMetrics.density
        if (d * 108f <= 185f) "w185" else "w342"
    }

    /** Capa de cartão: leve e rápida. */
    fun card(u: String): String = if (isTmdb(u)) tmdb.replace(u, "\$1" + cardSize + "/") else u

    /** Miniatura de episódio. */
    fun thumb(u: String): String = if (isTmdb(u)) tmdb.replace(u, "\$1w300/") else u

    /** Imagem do cartão aberto (banner de tamanho médio). */
    fun back(u: String): String = if (isTmdb(u)) tmdb.replace(u, "\$1w780/") else u

    /** Banner grande (destaque e tela do título): HD. */
    fun hd(u: String, isBackdrop: Boolean): String =
        if (isTmdb(u)) tmdb.replace(u, if (isBackdrop) "\$1w1280/" else "\$1w780/") else u

    /** Banner (16:9) e logo do título vindos do TMDB (caminho começa com "/"). */
    fun artBack(path: String): String = "https://image.tmdb.org/t/p/w780" + path
    fun artLogo(path: String): String = "https://image.tmdb.org/t/p/w300" + path

    /** Já baixa as imagens para aparecerem na hora. */
    fun prefetch(c: Context, urls: List<String>, w: Int, h: Int) {
        for (u in urls) {
            if (u.isEmpty()) continue
            c.imageLoader.enqueue(ImageRequest.Builder(c).data(card(u)).size(w, h).build())
        }
    }
}
