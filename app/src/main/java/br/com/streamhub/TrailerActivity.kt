package br.com.streamhub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView

object TrailerHtml {
    /** Endereço que identifica o app para o YouTube (necessário para o trailer tocar embutido). */
    const val BASE = "https://br.com.streamhub"

    fun build(id: String, sound: Boolean): String =
        "<html><body style='margin:0;background:#000;overflow:hidden'><div id='p'></div>" +
            "<script src='https://www.youtube.com/iframe_api'></script><script>" +
            "var pl;function onYouTubeIframeAPIReady(){pl=new YT.Player('p',{width:'100%',height:'100%',videoId:'" + id + "'," +
            "playerVars:{autoplay:1,mute:" + (if (sound) 0 else 1) + ",controls:0,loop:1,playlist:'" + id +
            "',modestbranding:1,rel:0,playsinline:1,iv_load_policy:3,disablekb:1,origin:'" + BASE + "'}," +
            "events:{onReady:function(e){" + (if (sound) "e.target.unMute();e.target.setVolume(90);" else "e.target.mute();") +
            "e.target.playVideo();}," +
            "onStateChange:function(e){if(e.data==1){Android.ok();}}," +
            "onError:function(e){Android.fail();}}});}</script></body></html>"
}

/** Trailer em tela cheia dentro do próprio app (com som). */
class TrailerActivity : Activity() {

    companion object {
        fun start(c: Context, id: String, title: String) {
            c.startActivity(Intent(c, TrailerActivity::class.java).putExtra("id", id).putExtra("title", title))
        }
    }

    private var web: WebView? = null
    private lateinit var info: TextView
    private var playing = false

    inner class Bridge {
        @JavascriptInterface
        fun ok() {
            Net.ui.post { info.text = "OK pausa  ·  ◀ ▶ voltam/avançam 10s  ·  Voltar sai" }
        }

        @JavascriptInterface
        fun fail() {
            Net.ui.post { info.text = "Este trailer não pode ser exibido no app. Aperte Voltar." }
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val id = intent.getStringExtra("id") ?: ""
        val title = intent.getStringExtra("title") ?: ""
        if (id.isEmpty()) { finish(); return }
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        try {
            val w = WebView(this)
            w.setBackgroundColor(Color.BLACK)
            w.isFocusable = false
            val st = w.settings
            st.javaScriptEnabled = true
            st.domStorageEnabled = true
            st.mediaPlaybackRequiresUserGesture = false
            w.addJavascriptInterface(Bridge(), "Android")
            root.addView(w, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            w.loadDataWithBaseURL(TrailerHtml.BASE, TrailerHtml.build(id, true), "text/html", "utf-8", null)
            web = w
        } catch (e: Exception) { }
        info = Ui.text(this, if (web == null) "Esta TV não tem o componente de vídeo da web. Aperte Voltar." else "Carregando trailer…", 14f, true, Color.WHITE)
        info.setBackgroundColor(0x99000000.toInt())
        info.setPadding(Ui.dp(this, 14f), Ui.dp(this, 8f), Ui.dp(this, 14f), Ui.dp(this, 8f))
        root.addView(info, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = Ui.dp(this@TrailerActivity, 24f)
        })
        val t = Ui.text(this, "Trailer · $title", 16f, true, Color.WHITE)
        t.setShadowLayer(6f, 0f, 0f, Color.BLACK)
        root.addView(t, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.START).apply {
            setMargins(Ui.dp(this@TrailerActivity, 24f), Ui.dp(this@TrailerActivity, 18f), 0, 0)
        })
        setContentView(root)
    }

    private fun js(code: String) {
        try { web?.evaluateJavascript("try{" + code + "}catch(e){}", null) } catch (e: Exception) { }
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (ev.action == KeyEvent.ACTION_DOWN) {
            when (ev.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    js("if(pl.getPlayerState()==1){pl.pauseVideo();}else{pl.playVideo();}")
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> { js("pl.seekTo(Math.max(0,pl.getCurrentTime()-10),true);"); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { js("pl.seekTo(pl.getCurrentTime()+10,true);"); return true }
            }
        }
        return super.dispatchKeyEvent(ev)
    }

    override fun onPause() {
        super.onPause()
        try { web?.onPause() } catch (e: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        try { web?.onResume() } catch (e: Exception) { }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { web?.destroy() } catch (e: Exception) { }
        web = null
    }
}
