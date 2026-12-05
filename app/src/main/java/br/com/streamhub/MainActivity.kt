package br.com.streamhub

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.RoundedCornersTransformation
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private var content: FrameLayout? = null
    private var topBar: TopBar? = null
    private var searchText = ""
    private var heroView: HeroView? = null
    private var tab = 0
    private var homeShown = false
    private var pendingName = ""
    private var pendingAvatar = 0
    private var pendingPhoto = ""
    private var currentHero: Card? = null
    private var searchRun: Runnable? = null
    private var tabRun: Runnable? = null
    private var heroRun: Runnable? = null
    private val REQ_FILE = 77

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        root = FrameLayout(this)
        root.setBackgroundColor(Ui.BG)
        setContentView(root)
        start()
    }

    override fun onResume() {
        super.onResume()
        if (homeShown && Session.pendingTab >= 0) {
            val t = Session.pendingTab
            Session.pendingTab = -1
            if (t == 3) openChannels() else { tab = t; render(true) }
        } else if (Session.pendingTab == -2) {
            Session.pendingTab = -1
            showSettings()
        } else if (Session.dirty) {
            Session.dirty = false
            if (homeShown && tab != 4 && tab != 5) render()
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun setScreen(v: View) {
        root.removeAllViews()
        root.addView(v, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
    }

    private fun dlg() = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)

    private fun newId() = UUID.randomUUID().toString().substring(0, 8)

    // ---------- início ----------
    private fun start() {
        if (Store.lists(this).isEmpty()) showWelcome() else showProfiles(false)
    }

    private fun showMsg(s: String) {
        homeShown = false
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.addView(ProgressBar(this))
        val t = Ui.text(this, s, 16f, false, Ui.DIM)
        t.gravity = Gravity.CENTER
        t.setPadding(0, Ui.dp(this, 14f), 0, 0)
        col.addView(t)
        setScreen(col)
    }

    private fun showError(info: ListInfo, msg: String) {
        homeShown = false
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.setPadding(Ui.dp(this, 32f), 0, Ui.dp(this, 32f), 0)
        val t = Ui.text(this, "Não foi possível carregar o perfil \"${info.name}\".\n\n$msg", 16f, false, Color.WHITE)
        t.gravity = Gravity.CENTER
        col.addView(t)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        row.setPadding(0, Ui.dp(this, 18f), 0, 0)
        row.addView(Ui.btn(this, "Tentar de novo") { openList(info, true) })
        row.addView(Ui.btn(this, "Trocar de perfil") { showProfiles(false) },
            LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(this@MainActivity, 10f) })
        col.addView(row)
        setScreen(col)
    }

    private fun showWelcome() {
        homeShown = false
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.addView(Ui.text(this, "STREAMHUB", 40f, true, Ui.ACC))
        val sub = Ui.text(this, "Seu player de listas IPTV. Sem cadastro e sem pagamento.", 16f, false, Ui.DIM)
        sub.setPadding(0, Ui.dp(this, 6f), 0, Ui.dp(this, 22f))
        col.addView(sub)
        col.addView(Ui.heroBtn(this, "Criar meu perfil", true) { showAddList(false, true) })
        setScreen(col)
    }

    // ---------- perfis (estilo "Quem está assistindo?") ----------
    private fun tile(name: String, glyph: String, color: Int, dark: Boolean, photo: String, onClick: () -> Unit): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        val pad = Ui.dp(this, 8f)
        box.setPadding(pad, pad, pad, pad)
        val size = Ui.dp(this, 112f)
        val frame = FrameLayout(this)
        val av = TextView(this)
        av.text = glyph
        av.gravity = Gravity.CENTER
        av.textSize = 30f
        av.typeface = android.graphics.Typeface.DEFAULT_BOLD
        av.setTextColor(if (dark) Color.BLACK else Color.WHITE)
        av.background = Ui.rect(this, color, 12f)
        frame.addView(av, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        if (photo.isNotEmpty()) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.load(photo) {
                size(size, size)
                transformations(RoundedCornersTransformation(Ui.dp(this@MainActivity, 12f).toFloat()))
                crossfade(false)
            }
            frame.addView(iv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }
        box.addView(frame, LinearLayout.LayoutParams(size, size))
        val nm = Ui.text(this, name, 16f, false, Ui.DIM)
        nm.gravity = Gravity.CENTER
        nm.maxLines = 1
        nm.setPadding(0, Ui.dp(this, 8f), 0, 0)
        box.addView(nm, LinearLayout.LayoutParams(size, Ui.WRAP))
        box.isFocusable = true
        box.isClickable = true
        box.setOnFocusChangeListener { v, f ->
            frame.foreground = Ui.rect(this, Color.TRANSPARENT, 12f, if (f) Color.WHITE else 0)
            nm.setTextColor(if (f) Color.WHITE else Ui.DIM)
            v.animate().scaleX(if (f) 1.1f else 1f).scaleY(if (f) 1.1f else 1f).setDuration(120).start()
        }
        box.setOnClickListener { onClick() }
        return box
    }

    // ---------- perfis (estilo Netflix: lista VERTICAL à esquerda) ----------
    private fun profileRow(name: String, glyph: String, color: Int, dark: Boolean, photo: String, manage: Boolean, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f))
        val size = Ui.dp(this, 96f)
        val frame = FrameLayout(this)
        val av = Ui.avatar(this, Ui.AVATARS.indexOfFirst { it.label == glyph }.coerceAtLeast(0), 96f)
        // Ui.avatar usa o índice; recria com a cor certa quando o glifo não é um avatar padrão
        av.text = glyph
        av.background = Ui.rect(this, color, 12f)
        av.setTextColor(if (dark) Color.BLACK else Color.WHITE)
        frame.addView(av, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        if (photo.isNotEmpty()) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.load(photo) {
                size(size, size)
                transformations(RoundedCornersTransformation(Ui.dp(this@MainActivity, 12f).toFloat()))
                crossfade(false)
            }
            frame.addView(iv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }
        row.addView(frame, LinearLayout.LayoutParams(size, size))
        val nm = Ui.text(this, name, 22f, false, Ui.DIM)
        nm.maxLines = 1
        nm.setPadding(Ui.dp(this, 20f), 0, Ui.dp(this, 16f), 0)
        row.addView(nm, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        val edit = Ui.text(this, "✎  Editar", 16f, false, Ui.DIM)
        edit.visibility = if (manage) View.VISIBLE else View.GONE
        row.addView(edit, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        row.isFocusable = true
        row.isClickable = true
        row.setOnFocusChangeListener { v, f ->
            frame.foreground = Ui.rect(this, Color.TRANSPARENT, 12f, if (f) Color.WHITE else 0)
            nm.setTextColor(if (f) Color.WHITE else Ui.DIM)
            edit.visibility = if (f || manage) View.VISIBLE else View.GONE
            edit.setTextColor(if (f) Color.WHITE else Ui.DIM)
            v.animate().scaleX(if (f) 1.05f else 1f).scaleY(if (f) 1.05f else 1f).setDuration(120).start()
        }
        row.setOnClickListener { onClick() }
        return row
    }

    private fun showProfiles(manage: Boolean) {
        homeShown = false
        val lists = Store.lists(this)
        if (lists.isEmpty()) { showWelcome(); return }
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(this, 28f), Ui.dp(this, 36f), Ui.dp(this, 28f), Ui.dp(this, 24f))
        col.addView(Ui.text(this, "STREAMHUB", 26f, true, Ui.ACC))
        val title = Ui.text(this, if (manage) "Gerenciar perfis" else "Escolha um perfil", 30f, true, Color.WHITE)
        title.setPadding(0, Ui.dp(this, 18f), 0, Ui.dp(this, 10f))
        col.addView(title)
        val listCol = LinearLayout(this)
        listCol.orientation = LinearLayout.VERTICAL
        var first: View? = null
        for (info in lists) {
            val a = Ui.AVATARS[info.avatar.coerceIn(0, Ui.AVATARS.size - 1)]
            val r = profileRow(info.name, a.label, a.color, a.dark, info.photo, manage) {
                if (manage) manageProfile(info) else openList(info)
            }
            if (first == null) first = r
            listCol.addView(r, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        }
        val add = profileRow("Adicionar perfil", "+", 0xFF2A2A30.toInt(), false, "", manage) { showAddList(true, false) }
        listCol.addView(add, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        col.addView(listCol)
        val mg = Ui.pill(this, if (manage) "Concluído" else "Gerenciar perfis") { showProfiles(!manage) }
        col.addView(mg, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 28f) })
        setScreen(col)
        val f0 = first
        f0?.post { f0.requestFocus() }
    }

    private fun manageProfile(info: ListInfo) {
        dlg().setTitle(info.name).setItems(arrayOf("Renomear", "Trocar ícone", "Trocar foto (por link)", "Remover perfil")) { _, w ->
            when (w) {
                0 -> renameProfile(info)
                1 -> avatarProfile(info)
                2 -> photoProfile(info)
                else -> removeProfile(info)
            }
        }.setNegativeButton("Voltar", null).show()
    }

    private fun renameProfile(info: ListInfo) {
        val e = EditText(this)
        e.setText(info.name)
        e.setTextColor(Color.WHITE)
        dlg().setTitle("Renomear perfil").setView(e).setPositiveButton("Salvar") { _, _ ->
            val nm = e.text.toString().trim()
            if (nm.isNotEmpty()) {
                val l = Store.lists(this)
                l.firstOrNull { it.id == info.id }?.name = nm
                Store.saveLists(this, l)
                info.name = nm
                if (!homeShown) showProfiles(true)
            }
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun photoProfile(info: ListInfo) {
        val e = EditText(this)
        e.setText(info.photo)
        e.hint = "Link da imagem (http://...). Vazio = usar o ícone"
        e.setTextColor(Color.WHITE)
        dlg().setTitle("Foto do perfil").setView(e).setPositiveButton("Salvar") { _, _ ->
            val u = e.text.toString().trim()
            val l = Store.lists(this)
            l.firstOrNull { it.id == info.id }?.photo = u
            Store.saveLists(this, l)
            info.photo = u
            if (!homeShown) showProfiles(true)
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun avatarProfile(info: ListInfo) {
        dlg().setTitle("Escolha o ícone").setItems(Ui.AVATARS.map { it.label }.toTypedArray()) { _, i ->
            val l = Store.lists(this)
            l.firstOrNull { it.id == info.id }?.avatar = i
            Store.saveLists(this, l)
            info.avatar = i
            if (!homeShown) showProfiles(true)
        }.show()
    }

    private fun removeProfile(info: ListInfo) {
        dlg().setTitle("Remover perfil").setMessage("Remover \"${info.name}\" do app?")
            .setPositiveButton("Remover") { _, _ ->
                val l = Store.lists(this)
                l.removeAll { it.id == info.id }
                Store.saveLists(this, l)
                if (Session.info?.id == info.id) { Session.info = null; Session.catalog = null }
                showProfiles(true)
            }.setNegativeButton("Cancelar", null).show()
    }

    // ---------- criar perfil ----------
    private fun showAddList(canCancel: Boolean, first: Boolean) {
        homeShown = false
        val sc = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(this, 28f)
        col.setPadding(pad, pad, pad, pad)
        sc.addView(col)
        col.addView(Ui.text(this, if (first) "Crie seu perfil" else "Novo perfil", 26f, true, Color.WHITE))

        // ícone do perfil
        var avatar = 0
        val avRow = LinearLayout(this)
        avRow.orientation = LinearLayout.HORIZONTAL
        avRow.setPadding(0, Ui.dp(this, 14f), 0, Ui.dp(this, 4f))
        val avViews = ArrayList<TextView>()
        fun refreshAv() {
            for ((i, v) in avViews.withIndex()) {
                val a = Ui.AVATARS[i]
                v.background = Ui.rect(this, a.color, 10f, if (i == avatar) Color.WHITE else 0)
                v.alpha = if (i == avatar) 1f else 0.5f
            }
        }
        for (i in Ui.AVATARS.indices) {
            val v = Ui.avatar(this, i, 54f)
            v.isFocusable = true
            v.isClickable = true
            v.setOnFocusChangeListener { _, f -> if (f) { avatar = i; refreshAv() } }
            v.setOnClickListener { avatar = i; refreshAv() }
            avViews.add(v)
            avRow.addView(v, LinearLayout.LayoutParams(Ui.dp(this, 54f), Ui.dp(this, 54f)).apply { rightMargin = Ui.dp(this@MainActivity, 8f) })
        }
        col.addView(avRow)
        val fPhoto = Ui.edit(this, "Link da foto do perfil (opcional)")
        col.addView(fPhoto, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply {
            topMargin = Ui.dp(this@MainActivity, 6f)
        })

        var type = "xtream"
        val types = listOf("xtream", "m3u", "file", "p2p")
        val typeRow = LinearLayout(this)
        typeRow.orientation = LinearLayout.HORIZONTAL
        typeRow.setPadding(0, Ui.dp(this, 10f), 0, Ui.dp(this, 10f))
        val fName = Ui.edit(this, "Nome do perfil (ex.: Xtream, P2P, Meu)")
        val fServer = Ui.edit(this, "Servidor (ex.: http://servidor.com:8080)")
        val fUser = Ui.edit(this, "Usuário")
        val fPass = Ui.edit(this, "Senha")
        val fUrl = Ui.edit(this, "Link da lista (http://...)")
        val note = Ui.text(this, "", 14f, false, Ui.DIM)
        val tbs = ArrayList<TextView>()

        fun refresh() {
            val x = type == "xtream"
            val u = type == "m3u" || type == "p2p"
            fServer.visibility = if (x) View.VISIBLE else View.GONE
            fUser.visibility = if (x) View.VISIBLE else View.GONE
            fPass.visibility = if (x) View.VISIBLE else View.GONE
            fUrl.visibility = if (u) View.VISIBLE else View.GONE
            note.text = when (type) {
                "file" -> "Toque em Conectar para escolher o arquivo .m3u do aparelho."
                "p2p" -> "P2P Binstream: por enquanto a lista é carregada pelo link, como uma lista M3U. O protocolo P2P nativo ainda não está incluído."
                else -> ""
            }
            for ((i, t) in tbs.withIndex()) t.alpha = if (types[i] == type) 1f else 0.5f
        }

        val labels = listOf("Xtream Codes", "Lista M3U (link)", "Arquivo M3U", "P2P Binstream")
        for ((i, l) in labels.withIndex()) {
            val tb = Ui.btn(this, l) { type = types[i]; refresh() }
            tbs.add(tb)
            typeRow.addView(tb, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(this@MainActivity, 8f) })
        }
        col.addView(typeRow)
        fun lp() = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { bottomMargin = Ui.dp(this@MainActivity, 10f) }
        col.addView(fName, lp())
        col.addView(fServer, lp())
        col.addView(fUser, lp())
        col.addView(fPass, lp())
        col.addView(fUrl, lp())
        col.addView(note)

        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.setPadding(0, Ui.dp(this, 14f), 0, 0)
        buttons.addView(Ui.btn(this, "Conectar") {
            val name = fName.text.toString().trim()
            when (type) {
                "xtream" -> {
                    val s = fServer.text.toString().trim()
                    val u = fUser.text.toString().trim()
                    val p = fPass.text.toString().trim()
                    if (s.isEmpty() || u.isEmpty() || p.isEmpty()) {
                        toast("Preencha servidor, usuário e senha")
                    } else {
                        val host = s.removePrefix("http://").removePrefix("https://").substringBefore("/")
                        saveAndOpen(ListInfo(newId(), name.ifEmpty { host }, "xtream", s, u, p, "", avatar, fPhoto.text.toString().trim()))
                    }
                }
                "m3u", "p2p" -> {
                    val u = fUrl.text.toString().trim()
                    if (!u.startsWith("http", true)) toast("Cole o link completo da lista (http://...)")
                    else saveAndOpen(ListInfo(newId(), name.ifEmpty { if (type == "p2p") "P2P Binstream" else "Minha lista" },
                        if (type == "p2p") "p2p" else "m3u", "", "", "", u, avatar, fPhoto.text.toString().trim()))
                }
                else -> {
                    pendingName = name
                    pendingAvatar = avatar
                    pendingPhoto = fPhoto.text.toString().trim()
                    try {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            this.type = "*/*"
                        }, REQ_FILE)
                    } catch (e: ActivityNotFoundException) {
                        toast("Este aparelho não tem seletor de arquivos. Use o link da lista.")
                    }
                }
            }
        })
        if (canCancel) {
            buttons.addView(Ui.btn(this, "Cancelar") { showProfiles(false) },
                LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(this@MainActivity, 10f) })
        }
        col.addView(buttons)
        refresh()
        refreshAv()
        setScreen(sc)
    }

    private fun saveAndOpen(info: ListInfo) {
        val l = Store.lists(this)
        l.add(info)
        Store.saveLists(this, l)
        Store.setActive(this, info.id)
        openList(info, true)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != REQ_FILE || res != RESULT_OK) return
        val uri = data?.data ?: return
        showMsg("Importando arquivo…")
        Net.bg.execute {
            try {
                val id = newId()
                val f = File(filesDir, "m3u_$id.m3u")
                contentResolver.openInputStream(uri)!!.use { i -> FileOutputStream(f).use { o -> i.copyTo(o) } }
                val nm = pendingName.ifEmpty { "Minha lista" }
                Net.ui.post { saveAndOpen(ListInfo(id, nm, "m3u", "", "", "", "file:" + f.absolutePath, pendingAvatar, pendingPhoto)) }
            } catch (e: Exception) {
                Net.ui.post { toast("Não consegui ler o arquivo."); showProfiles(false) }
            }
        }
    }

    // ---------- carregar lista ----------
    private fun openList(info: ListInfo, fresh: Boolean = false) {
        Session.info = info
        Store.setActive(this, info.id)
        showMsg("Carregando…")
        Net.bg.execute {
            var cached: Catalog? = null
            try { if (!fresh) cached = Loader.build(this, info, true) } catch (e: Exception) { }
            val first = cached
            if (first != null) Net.ui.post { Session.catalog = first; showHome() }
            try {
                val net = Loader.build(this, info, false)
                Net.ui.post {
                    if (net != null && Session.info === info) {
                        val old = Session.catalog
                        Session.catalog = net
                        if (first == null) showHome()
                        else if (old != null && (old.live.size != net.live.size || old.movies.size != net.movies.size ||
                                old.series.size != net.series.size) && homeShown && tab != 4 && tab != 5) render()
                    }
                }
            } catch (e: Exception) {
                if (first == null) Net.ui.post { showError(info, e.message ?: "Erro desconhecido") }
            }
        }
    }

    // ---------- tela principal (estilo TV) ----------
    private fun openChannels() {
        if (Session.catalog != null) startActivity(Intent(this, ChannelsActivity::class.java))
    }

    private fun showHome() {
        // Navegação superior estilo Netflix (TopBar) no lugar da Sidebar.
        // Abas: 0 Início | 1 Séries | 2 Filmes | 3 Canais | 4 Minha Netflix | 5 Buscar
        // (no vídeo a aba é "Jogos"; o app IPTV não tem jogos, então "Canais"
        // ocupa esse lugar para a TV ao vivo não ficar sem acesso — ver README.)
        val frame = FrameLayout(this)
        frame.setBackgroundColor(Ui.BG)
        val ct = FrameLayout(this)
        content = ct
        val topH = Ui.dp(this, 64f)
        frame.addView(ct, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH).apply { topMargin = topH })
        val info = Session.info
        val tb = TopBar(this, info?.avatar ?: 0,
            { showProfiles(false) },
            { tab = 5; render(true) },
            listOf("Início", "Séries", "Filmes", "Canais", "Minha Netflix"),
            tab.coerceIn(0, 4),
            { i -> if (i == 3) openChannels() else { tab = i; render(true) } },
            { showSettings() })
        topBar = tb
        frame.addView(tb.view, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))
        setScreen(frame)
        homeShown = true
        render(true)
    }

    private fun render(grab: Boolean = false) {
        val ct = content ?: return
        topBar?.select(if (tab == 5) -1 else tab.coerceIn(0, 4)) // Buscar (5) não é uma aba da TopBar
        ct.removeAllViews()
        ct.setPadding(0, if (tab >= 4) Ui.dp(this, 24f) else 0, 0, 0)
        heroView = null
        val cat = Session.catalog ?: return
        when (tab) {
            4 -> renderMyNetflix(cat, ct)
            5 -> renderSearch(cat, ct)
            else -> {
                val built = buildRows(cat)
                val hero = built.first
                if (built.second.isEmpty() && hero == null) {
                    ct.addView(msg("Nada por aqui. Confira se a lista tem esse tipo de conteúdo."))
                    return
                }
                val heroH = if (hero != null) (resources.displayMetrics.heightPixels * 0.48f).toInt() else 0
                if (hero != null) {
                    val hv = HeroView(this)
                    hv.bind(hero)
                    hv.onPlay = { playHero(hero) }
                    hv.onInfo = { onCard(hero) }
                    heroView = hv
                    ct.addView(hv, FrameLayout.LayoutParams(Ui.MATCH, heroH))
                }
                val rv = rowsView(built.second, hero != null)
                ct.addView(rv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH).apply { topMargin = heroH })
                // baixa de antemão as primeiras capas de cada fila
                val ds = resources.displayMetrics
                for (r in built.second) if (!r.wide) Img.prefetch(this, r.cards.take(10).map { it.poster }, Ui.dp(this, 116f), Ui.dp(this, 174f))
                if (grab) focusFirstCard(rv, 300)
            }
        }
    }

    private fun focusFirstCard(rv: RecyclerView, delay: Long) {
        rv.postDelayed({
            val vh = rv.findViewHolderForAdapterPosition(0)
            if (vh is RowsAdapter.RowVH) {
                val firstCard = vh.list.getChildAt(0)
                if (firstCard != null) firstCard.requestFocus()
                else if (delay < 1000) focusFirstCard(rv, delay + 400)
                else topBar?.focusFirstTab()
            }
        }, delay)
    }

    private fun heroFocus(c: Card) {
        currentHero = c
        heroRun?.let { Net.ui.removeCallbacks(it) }
        val r = Runnable {
            heroView?.bind(c)
            heroView?.onPlay = { playHero(c) }
            heroView?.onInfo = { onCard(c) }
            val itm = c.data as? Item
            val inf = Session.info
            if (itm != null && inf != null && itm.kind == K_MOVIE && !itm.extraLoaded) {
                // busca o banner HD e a sinopse do filme e atualiza o destaque quando chegar
                Loader.ensureExtra(inf, itm) { if (currentHero === c) heroView?.bind(c) }
            }
        }
        heroRun = r
        Net.ui.postDelayed(r, 150)
    }

    /** Botão "Assistir" do herói: filme/canal toca direto; série abre a tela do título. */
    private fun playHero(c: Card) {
        val d = c.data
        if (d is Item) {
            if (d.direct) PlayerActivity.start(this, d.key, d.title, d.poster, d.url, d.kind)
            else startActivity(Intent(this, DetailActivity::class.java).putExtra("key", d.key))
        } else if (d is Hist) PlayerActivity.start(this, d.key, d.title, d.poster, d.url, d.kind)
    }

    private fun card(x: Item): Card = Card(x.title, x.poster, x.kind, x, backdrop = x.backdrop)

    private fun histCard(h: Hist): Card {
        val p = if (h.dur > 0) (h.pos.toFloat() / h.dur.toFloat()).coerceIn(0f, 1f) else 0f
        // no cartão deduplicado aparece o nome da série/filme, não "Série – T2 E5"
        val clean = h.title.substringBefore(" – T").trim()
            .replace(Regex("\\s+[Ss]\\d{1,2}[Ee]\\d{1,2}\\b.*$"), "").trim()
        return Card(if (clean.isEmpty()) h.title else clean, h.poster, h.kind, h, progress = p)
    }

    private fun topRated(list: List<Item>, n: Int): List<Item> =
        list.sortedWith(compareByDescending<Item> { it.rating.toFloatOrNull() ?: 0f }.thenByDescending { it.added }).take(n)

    private fun top10Row(title: String, list: List<Item>): Row =
        Row(title, topRated(list, 10).map { card(it) }, false, top10 = true)

    private fun buildRows(cat: Catalog): Pair<Card?, List<Row>> {
        val rows = ArrayList<Row>()
        var hero: Card? = null
        val info = Session.info
        val recent = (cat.movies + cat.series).sortedByDescending { it.added }.take(40)
        when (tab) {
            0 -> { // Início
                val cw = Store.continueWatching(this, info?.id ?: "")
                if (cw.isNotEmpty()) rows.add(Row("Continuar assistindo", cw.map { histCard(it) }, false))
                if (cat.movies.isNotEmpty() || cat.series.isNotEmpty())
                    rows.add(top10Row("Top 10 hoje", cat.movies + cat.series))
                if (recent.isNotEmpty()) {
                    rows.add(Row("Novidades", recent.map { card(it) }, false))
                    hero = card(recent[0])
                }
                if (cat.movies.isNotEmpty()) rows.add(Row("Filmes", cat.movies.take(40).map { card(it) }, false))
                if (cat.series.isNotEmpty()) rows.add(Row("Séries", cat.series.take(40).map { card(it) }, false))
                if (cat.live.isNotEmpty()) rows.add(Row("Canais ao vivo", cat.live.take(40).map { card(it) }, true))
                if (hero == null && cat.live.isNotEmpty()) hero = card(cat.live[0])
            }
            1 -> { // Séries
                if (cat.series.isNotEmpty()) hero = card(cat.series[0])
                val lastSeriesTitle = Store.continueWatching(this, info?.id ?: "")
                    .firstOrNull { it.kind == K_SERIES }?.title?.substringBefore(" – T")?.trim()
                val lastGroup = cat.series.firstOrNull { it.title == lastSeriesTitle }?.group
                val because = if (lastGroup != null) cat.series.filter { it.group == lastGroup }.take(40) else emptyList()
                if (because.isNotEmpty()) rows.add(Row("Porque você assistiu...", because.map { card(it) }, false))
                if (cat.series.isNotEmpty()) rows.add(Row("Séries em destaque", cat.series.take(40).map { card(it) }, false))
                val groups = LinkedHashMap<String, ArrayList<Item>>()
                for (x in cat.series) groups.getOrPut(x.group) { ArrayList() }.add(x)
                var n = 0
                for ((g, l) in groups) {
                    if (n++ >= 20) break
                    rows.add(Row(g, l.take(40).map { card(it) }, false))
                }
                if (cat.series.isNotEmpty()) rows.add(top10Row("Top 10 séries hoje", cat.series))
                if (cat.series.isNotEmpty()) rows.add(Row("Achamos que você vai gostar", topRated(cat.series, 40).map { card(it) }, false))
            }
            2 -> { // Filmes
                if (cat.movies.isNotEmpty()) hero = card(cat.movies[0])
                if (cat.movies.isNotEmpty()) rows.add(Row("Achamos que você vai gostar", topRated(cat.movies, 40).map { card(it) }, false))
                val groups = LinkedHashMap<String, ArrayList<Item>>()
                for (x in cat.movies) groups.getOrPut(x.group) { ArrayList() }.add(x)
                var n = 0
                for ((g, l) in groups) {
                    if (n++ >= 20) break
                    rows.add(Row(g, l.take(40).map { card(it) }, false))
                }
                if (cat.movies.isNotEmpty()) rows.add(top10Row("Top 10 filmes hoje", cat.movies))
                if (cat.movies.isNotEmpty()) rows.add(Row("Filmes em destaque", cat.movies.take(40).map { card(it) }, false))
            }
            else -> { /* Canais (3) abre ChannelsActivity; Minha Netflix (4) e Buscar (5) têm render próprio */ }
        }
        return Pair(hero, rows)
    }

    private fun rowsView(rows: List<Row>, hasHero: Boolean): RecyclerView {
        val rv = RecyclerView(this)
        rv.layoutManager = LinearLayoutManager(this)
        rv.clipChildren = false
        rv.clipToPadding = false
        rv.setPadding(0, Ui.dp(this, if (hasHero) 0f else 20f), 0, Ui.dp(this, 24f))
        rv.itemAnimator = null
        rv.setItemViewCacheSize(4)
        rv.adapter = RowsAdapter(rows, { onCard(it) }, { if (hasHero) heroFocus(it) })
        return rv
    }

    private fun msg(s: String): View {
        val t = Ui.text(this, s, 16f, false, Ui.DIM)
        t.gravity = Gravity.CENTER
        t.setPadding(Ui.dp(this, Ui.LEFT + 24f), Ui.dp(this, 24f), Ui.dp(this, 24f), Ui.dp(this, 24f))
        return t
    }

    private fun renderMyNetflix(cat: Catalog, ct: FrameLayout) {
        val rows = ArrayList<Row>()
        val cw = Store.continueWatching(this, Session.info?.id ?: "")
        if (cw.isNotEmpty()) rows.add(Row("Continuar assistindo", cw.map { histCard(it) }, false))
        val f = Store.favs(this)
        val names = listOf("Canais favoritos", "Filmes favoritos", "Séries favoritas")
        for (k in 0..2) {
            val l = cat.all(k).filter { it.key in f }
            if (l.isNotEmpty()) rows.add(Row(names[k], l.map { card(it) }, k == K_LIVE))
        }
        if (rows.isEmpty()) ct.addView(msg("Nada em Minha Netflix ainda. Abra um título e toque no coração."))
        else ct.addView(rowsView(rows, false))
    }

    // ---------- busca estilo Netflix: teclado na tela à esquerda, resultados à direita ----------
    private fun renderSearch(cat: Catalog, ct: FrameLayout) {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.HORIZONTAL
        root.setPadding(Ui.dp(this, Ui.LEFT + 16f), Ui.dp(this, 6f), Ui.dp(this, 28f), Ui.dp(this, 16f))

        // ---- coluna da esquerda: campo + teclado + categorias ----
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        root.addView(left, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { rightMargin = Ui.dp(this@MainActivity, 24f) })
        left.addView(Ui.text(this, "Buscar", 26f, true, Color.WHITE))
        val ed = Ui.edit(this, "Buscar filme ou série")
        ed.setText(searchText)
        ed.isFocusable = false
        ed.isFocusableInTouchMode = false
        left.addView(ed, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 10f) })

        // ---- coluna da direita: recomendações / resultados ----
        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        root.addView(right, LinearLayout.LayoutParams(0, Ui.MATCH, 1.3f))
        val resTitle = Ui.text(this, "Recomendações para você", 20f, true, Color.WHITE)
        right.addView(resTitle)
        val cols = ((resources.displayMetrics.widthPixels * 0.55f) / Ui.dp(this, 130f)).toInt().coerceAtLeast(3)
        val res = RecyclerView(this)
        res.layoutManager = GridLayoutManager(this, cols)
        right.addView(res, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f).apply { topMargin = Ui.dp(this@MainActivity, 10f) })
        val recs = (cat.movies + cat.series).sortedByDescending { it.added }.take(60).map { card(it) }

        fun runSearch(q: String) {
            searchText = q
            ed.setText(q)
            if (q.trim().length < 2) {
                resTitle.text = "Recomendações para você"
                res.adapter = CardAdapter(recs, false, { onCard(it) })
                return
            }
            val query = q.trim().lowercase()
            val out = ArrayList<Card>()
            for (k in 1..2) for (x in cat.all(k)) {
                if (x.title.lowercase().contains(query) || x.group.lowercase().contains(query)) {
                    out.add(card(x))
                    if (out.size >= 120) break
                }
            }
            resTitle.text = if (out.isEmpty()) "Nenhum resultado para \"" + q.trim() + "\""
                else "Resultados para \"" + q.trim() + "\""
            res.adapter = CardAdapter(out, false, { onCard(it) })
        }
        res.adapter = CardAdapter(recs, false, { onCard(it) })

        // teclado na tela (a-z, 0-9, espaço, apagar) — navegável com o controle remoto
        var firstKey: View? = null
        fun keyBtn(label: String, value: String): TextView {
            val b = Ui.btn(this, label) {
                val q = if (value == "⌫") searchText.dropLast(1) else searchText + value
                runSearch(q)
            }
            b.setPadding(Ui.dp(this, 10f), Ui.dp(this, 8f), Ui.dp(this, 10f), Ui.dp(this, 8f))
            if (firstKey == null) firstKey = b
            return b
        }
        for (rowKeys in listOf("qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890")) {
            val kr = LinearLayout(this)
            kr.orientation = LinearLayout.HORIZONTAL
            kr.setPadding(0, Ui.dp(this, 10f), 0, 0)
            for (ch in rowKeys) kr.addView(keyBtn(ch.toString(), ch.toString()),
                LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(this@MainActivity, 4f) })
            left.addView(kr)
        }
        val lastRow = LinearLayout(this)
        lastRow.orientation = LinearLayout.HORIZONTAL
        lastRow.setPadding(0, Ui.dp(this, 10f), 0, 0)
        lastRow.addView(keyBtn("Espaço", " "),
            LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(this@MainActivity, 4f) })
        lastRow.addView(keyBtn("⌫ Apagar", "⌫"))
        left.addView(lastRow)

        // categorias clicáveis
        val catTitle = Ui.text(this, "Categorias", 18f, true, Color.WHITE)
        catTitle.setPadding(0, Ui.dp(this, 20f), 0, Ui.dp(this, 6f))
        left.addView(catTitle)
        val categories = listOf(
            "Comédias" to "comédia", "Ação" to "ação", "Infantil e Família" to "infantil",
            "Terror" to "terror", "Documentários" to "document", "Anime" to "anime")
        for ((label, term) in categories) {
            val b = Ui.btn(this, label) { runSearch(term) }
            b.gravity = Gravity.START
            left.addView(b, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 4f) })
        }
        ct.addView(root)
        val fk = firstKey
        fk?.post { fk.requestFocus() }
    }

    private fun onCard(c: Card) {
        val d = c.data
        if (d is Item) startActivity(Intent(this, DetailActivity::class.java).putExtra("key", d.key))
        else if (d is Hist) PlayerActivity.start(this, d.key, d.title, d.poster, d.url, d.kind)
    }

    // ---------- configurações ----------
    private fun showSettings() {
        val tm = Store.trailerMode(this)
        val tl = when (tm) { 1 -> "SEM SOM"; 2 -> "COM SOM"; else -> "DESLIGADO (só banner)" }
        val af = Store.antiFreeze(this)
        val items = arrayOf("Trocar de perfil", "Adicionar perfil", "Atualizar lista agora", "Renomear perfil atual",
            "Remover perfil atual", "Trailer no fundo: $tl", "Controle dos pais", "Limpar histórico",
            "Anti-travamento dos canais: " + (if (af) "LIGADO" else "DESLIGADO"), "Sobre")
        dlg().setTitle("Configurações").setItems(items) { _, w ->
            when (w) {
                0 -> showProfiles(false)
                1 -> showAddList(true, false)
                2 -> Session.info?.let { openList(it, true) }
                3 -> Session.info?.let { renameProfile(it) }
                4 -> Session.info?.let { removeProfile(it) }
                5 -> {
                    val nm = (tm + 1) % 3
                    Store.setTrailerMode(this, nm)
                    toast(when (nm) {
                        1 -> "Trailer ligado SEM SOM no fundo da tela do título (quando a lista trouxer o trailer)."
                        2 -> "Trailer ligado COM SOM no fundo da tela do título (quando a lista trouxer o trailer)."
                        else -> "Trailer desligado: a tela do título mostra só o banner."
                    })
                }
                6 -> parentalMenu()
                7 -> { Store.clearHist(this); if (homeShown) render(); toast("Histórico limpo") }
                8 -> {
                    Store.setAntiFreeze(this, !af)
                    toast(if (!af) "Anti-travamento LIGADO: os canais guardam mais vídeo antes de tocar (abrem um pouco mais devagar, travam menos)."
                    else "Anti-travamento DESLIGADO: os canais abrem o mais rápido possível.")
                }
                else -> dlg().setTitle("StreamHub 1.4")
                    .setMessage("Player de listas IPTV. O app não traz canais nem conteúdo: você adiciona a sua própria lista.")
                    .setPositiveButton("OK", null).show()
            }
        }.show()
    }

    private fun askPin(title: String, ok: (String) -> Unit) {
        val e = EditText(this)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        e.hint = "PIN de 4 dígitos"
        e.setTextColor(Color.WHITE)
        dlg().setTitle(title).setView(e).setPositiveButton("OK") { _, _ -> ok(e.text.toString()) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun parentalMenu() {
        if (!Store.parentalOn(this)) {
            askPin("Crie um PIN (4 dígitos) para ligar") { pin ->
                if (pin.length == 4) {
                    Store.setPin(this, pin)
                    Store.setParental(this, true)
                    toast("Controle dos pais ligado: categorias adultas ficam escondidas")
                    Session.info?.let { openList(it) }
                } else toast("Use exatamente 4 dígitos")
            }
        } else {
            askPin("Digite o PIN para desligar") { pin ->
                if (pin == Store.pin(this)) {
                    Store.setParental(this, false)
                    toast("Controle dos pais desligado")
                    Session.info?.let { openList(it) }
                } else toast("PIN incorreto")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (homeShown && tab != 0) { tab = 0; render(true) }
        else if (!homeShown && Session.catalog != null && Session.info != null) showHome()
        else super.onBackPressed()
    }
}
