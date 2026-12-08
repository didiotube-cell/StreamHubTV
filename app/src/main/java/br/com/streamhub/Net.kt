package br.com.streamhub

import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

const val UA = "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

object Net {
    val bg = Executors.newFixedThreadPool(3)
    /** Busca de banner, sinopse e trailer dos títulos (separada, para não esperar o resto). */
    val extra = Executors.newFixedThreadPool(5)
    val ui = Handler(Looper.getMainLooper())

    /** Baixa um texto seguindo redirecionamentos (inclusive de http para https). */
    fun get(start: String): String {
        var u = start
        for (i in 0 until 6) {
            val con = URL(u).openConnection() as HttpURLConnection
            con.connectTimeout = 15000
            con.readTimeout = 60000
            con.instanceFollowRedirects = false
            con.setRequestProperty("User-Agent", UA)
            val code = con.responseCode
            if (code in 300..399) {
                val loc = con.getHeaderField("Location")
                con.disconnect()
                if (loc == null) throw Exception("Redirecionamento inválido")
                u = URL(URL(u), loc).toString()
                continue
            }
            if (code !in 200..299) {
                con.disconnect()
                throw Exception("O servidor respondeu com erro $code")
            }
            try {
                return con.inputStream.bufferedReader().use { it.readText() }
            } finally {
                con.disconnect()
            }
        }
        throw Exception("Redirecionamentos demais")
    }
}
