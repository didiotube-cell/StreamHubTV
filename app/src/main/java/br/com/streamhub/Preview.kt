package br.com.streamhub

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout

/** Prévia em vídeo (trailer) dentro de um cartão, do destaque ou do fundo da tela do título. */
class PreviewHost(private val act: Activity) {
    private var web: WebView? = null
    private var holder: FrameLayout? = null
    private var token = 0
    private var onVisible: ((Boolean) -> Unit)? = null
    private var cover: View? = null

    inner class Bridge(private val t: Int) {
        @JavascriptInterface
        fun ok() {
            Net.ui.post {
                if (t == token) {
                    web?.animate()?.alpha(1f)?.setDuration(400)?.start()
                    onVisible?.invoke(true)
                    // depois do fade, esconde a capa para ela nunca ficar por cima do vídeo
                    Net.ui.postDelayed({ if (t == token) cover?.visibility = View.INVISIBLE }, 450)
                }
            }
        }

        @JavascriptInterface
        fun fail() {
            Net.ui.post { if (t == token) stop() }
        }
    }

    val active: Boolean get() = web != null

    /** Se o stream demorar demais para começar, cancela a prévia sem travar a interface. */
    private val LOAD_TIMEOUT_MS = 12000L

    /** [visible] avisa quando o vídeo aparece (true) e quando some (false), para esconder/mostrar o nome do cartão. */
    fun play(parent: FrameLayout, id: String, sound: Boolean, index: Int, visible: ((Boolean) -> Unit)? = null, coverView: View? = null) {
        stop()
        cover = coverView
        if (id.isEmpty() || act.isFinishing) return
        onVisible = visible
        val t = ++token
        try {
            val w = WebView(act)
            w.setBackgroundColor(Color.BLACK)
            w.alpha = 0f
            w.isFocusable = false
            w.isClickable = false
            w.isLongClickable = false
            w.isVerticalScrollBarEnabled = false
            w.isHorizontalScrollBarEnabled = false
            w.isFocusableInTouchMode = false
            val st = w.settings
            st.javaScriptEnabled = true
            st.domStorageEnabled = true
            st.mediaPlaybackRequiresUserGesture = false
            w.addJavascriptInterface(Bridge(t), "Android")
            parent.addView(w, index.coerceIn(0, parent.childCount), FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            w.loadDataWithBaseURL(TrailerHtml.BASE, TrailerHtml.build(id, sound), "text/html", "utf-8", null)
            web = w
            holder = parent
            Net.ui.postDelayed({ if (t == token && w.alpha < 1f) stop() }, LOAD_TIMEOUT_MS)
        } catch (e: Exception) {
            web = null
            holder = null
        }
    }

    fun stop() {
        token++
        cover?.visibility = View.VISIBLE
        cover = null
        val cb = onVisible
        onVisible = null
        val w = web
        if (w == null) return
        cb?.invoke(false)
        try {
            holder?.removeView(w)
            w.stopLoading()
            w.evaluateJavascript("try{pl.pauseVideo();pl.stopVideo();}catch(e){}", null)
            w.loadUrl("about:blank")
            w.clearCache(true)
            w.destroy()
        } catch (e: Exception) { }
        web = null
        holder = null
    }

    fun pause() { try { web?.onPause() } catch (e: Exception) { } }

    fun resume() { try { web?.onResume() } catch (e: Exception) { } }
}
