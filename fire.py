base='java/br/com/streamhub/'
def edit(p,pairs):
    s=open(p).read()
    for a,b in pairs:
        assert s.count(a)==1,(p,a[:70],s.count(a))
        s=s.replace(a,b)
    open(p,'w').write(s)
edit(base+'TrailerActivity.kt',[
("    const val BASE = \"https://br.com.streamhub\"\n","""    const val BASE = "https://br.com.streamhub"

    /**
     * Fire TV / Fire OS (Amazon): WebView com transparência (alpha < 1) mostra o vídeo PRETO e só toca o som.
     * Neste aparelho o WebView fica sempre 100% opaco e quem esconde a faixa inicial do YouTube é um véu preto
     * dentro da página (que some com fade na hora certa). Nos outros aparelhos nada muda.
     */
    val FIRE: Boolean = android.os.Build.MANUFACTURER.equals("Amazon", ignoreCase = true)
"""),
("            \"<script src='https://www.youtube.com/iframe_api'></script><script>\" +\n            \"var pl,",
 "            (if (FIRE) \"<div id='veil' style='position:absolute;left:0;top:0;width:100%;height:100%;z-index:9;background:#000;opacity:1;transition:opacity \" + TrailerFx.FADE_MS + \"ms'></div>\" else \"\") +\n            \"<script src='https://www.youtube.com/iframe_api'></script><script>\" +\n            \"function revealUi(){var v=document.getElementById('veil');if(v)v.style.opacity='0';}\" +\n            \"var pl,"),
("tm=setTimeout(function(){shown=true;Android.ok();},","tm=setTimeout(function(){shown=true;revealUi();Android.ok();},"),
("            w.alpha = TrailerFx.HIDDEN_ALPHA   // quase invisível","            w.setLayerType(View.LAYER_TYPE_HARDWARE, null)\n            w.webChromeClient = android.webkit.WebChromeClient()\n            w.alpha = if (TrailerHtml.FIRE) 1f else TrailerFx.HIDDEN_ALPHA   // quase invisível"),
])
edit(base+'Preview.kt',[
("    private var soundOn = false\n","    private var soundOn = false\n    private var revealedTok = -1\n"),
("                if (t == token) {\n                    web?.animate()","                if (t == token) {\n                    revealedTok = t\n                    web?.animate()"),
("        w.setBackgroundColor(Color.BLACK)\n        w.isFocusable = false","        w.setBackgroundColor(Color.BLACK)\n        // composição por hardware + WebChromeClient: necessários para o vídeo ser desenhado no Fire TV\n        w.setLayerType(View.LAYER_TYPE_HARDWARE, null)\n        w.webChromeClient = android.webkit.WebChromeClient()\n        w.isFocusable = false"),
("            w.alpha = TrailerFx.HIDDEN_ALPHA   // nunca 0","            w.alpha = if (TrailerHtml.FIRE) 1f else TrailerFx.HIDDEN_ALPHA   // Fire TV: sempre opaco (alpha < 1 = vídeo preto); outros: nunca 0"),
("if (t == token && w.alpha < 1f) stop()","if (t == token && revealedTok != t) stop()"),
])
edit('AndroidManifest.xml',[("    <application\n","    <application\n        android:hardwareAccelerated=\"true\"\n")])
