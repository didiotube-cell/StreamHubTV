package br.com.streamhub

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.VideoView

/** Abertura animada (res/raw/abertura_dnet.mp4). OK ou Voltar pulam. */
class SplashActivity : Activity() {
    private var saiu = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // app já aberto por baixo: volta para onde estava, sem repetir a abertura
        if (!isTaskRoot) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val video = VideoView(this)
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        })
        video.setOnCompletionListener { abrirApp() }
        video.setOnErrorListener { _, _, _ -> abrirApp(); true }
        video.setVideoURI(Uri.parse("android.resource://$packageName/${R.raw.abertura_dnet}"))
        video.start()
    }

    private fun abrirApp() {
        if (saiu || isFinishing) return
        saiu = true
        startActivity(Intent(this, MainActivity::class.java))
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK) {
            abrirApp(); return true
        }
        return super.onKeyUp(code, e)
    }

    // saiu do app no meio da abertura: não abre por cima de outra coisa
    override fun onStop() {
        super.onStop()
        if (!saiu) finish()
    }
}
