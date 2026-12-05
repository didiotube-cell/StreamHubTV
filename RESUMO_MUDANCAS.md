# StreamHubTV v2 (1.4) — resumo das mudanças

Cópia do projeto original (`streamhub-original`, sem alterações) para `streamhub-v2`, com o visual refeito igual ao vídeo de referência da Netflix, tudo em português.

## Arquivo por arquivo

### `app/build.gradle.kts`
- `versionCode` 6 → **7**, `versionName` "1.3" → **"1.4"**. Nada mais mudou.

### `app/src/main/java/br/com/streamhub/Store.kt`
- Novo `continueGroupKey(h: Hist)`: normaliza o título para a chave do grupo — episódios Xtream ("Série – T2 E5") viram o nome da série; episódios M3U ("Série S01E01") também; episódios pela key (`|ep|`) perdem sufixos de episódio; filmes/itens diretos usam a própria key.
- Novo `continueWatching(c, listId)`: recebe `Store.history()` (já ordenado por tempo desc), filtra pelo perfil e agrupa por título, ficando só com o **primeiro (mais recente) de cada grupo**, no máximo 30, mantendo o progresso (pos/dur) desse episódio mais recente.
- O salvamento do histórico (`putHist`) **não mudou**: cada episódio continua gravado separado; só a exibição deduplica.

### `app/src/main/java/br/com/streamhub/MainActivity.kt`
- **TopBar no lugar da Sidebar**: `showHome()` monta a barra superior (avatar do perfil → trocar de perfil; ícone de busca; abas Início, Séries, Filmes, Canais, Minha Netflix; engrenagem de configurações; STREAMHUB em vermelho à direita). Índices internos: 0 Início, 1 Séries, 2 Filmes, 3 Canais (abre `ChannelsActivity`), 4 Minha Netflix, 5 Buscar. `onResume` atualizado (Canais = 3).
- **Tela de perfis vertical**: "STREAMHUB" vermelho, "Escolha um perfil", lista vertical à esquerda com avatar + nome ao lado e "✎ Editar" ao focar (novo `profileRow()`); "Gerenciar perfis"/"Concluído" mantidos.
- **`buildRows()`**: Início = Continuar assistindo (deduplicado) + Top 10 hoje + Novidades + Filmes + Séries + Canais ao vivo. Séries = herói da 1ª série + "Porque você assistiu..." + "Séries em destaque" + grupos + "Top 10 séries hoje" + "Achamos que você vai gostar". Filmes = herói do 1º filme + "Achamos que você vai gostar" + grupos + "Top 10 filmes hoje" + "Filmes em destaque". Novos helpers `topRated()` e `top10Row()`.
- **Herói funcional**: novo `playHero()` (filme/canal toca direto; série abre a tela do título); botões Assistir/Mais informações do `HeroView` ligados ao cartão focado (atualizados em `heroFocus()`).
- **`histCard()`**: o cartão deduplicado mostra o nome da série/filme, não "Série – T2 E5".
- **`renderFavs()` → `renderMyNetflix()`**: Continuar assistindo (deduplicado) + favoritos; mensagem em pt-BR.
- **`renderSearch()` refeito**: teclado na tela à esquerda (a–z, 0–9, Espaço, ⌫ Apagar, navegável por D-pad), categorias clicáveis (Comédias, Ação, Infantil e Família, Terror, Documentários, Anime) e, à direita, grade "Recomendações para você" antes de digitar e resultados depois. O campo mostra o texto digitado.
- "Sobre" agora diz StreamHub 1.4. Nenhuma string em inglês na UI.

### `app/src/main/java/br/com/streamhub/Adapters.kt`
- **Cartão focado expande para ~420×236 dp (16:9)**: novo `animSize()` (largura + altura), `expH` no `VH`, banner carregado no tamanho expandido; ao perder o foco volta a 116×174 (e `onBindViewHolder` agora restaura a altura ao reciclar).
- **Top 10**: `Row` ganhou `top10: Boolean = false`; `CardAdapter` ganhou o parâmetro `top10` e mostra o número gigante (1..10) à esquerda do pôster; `RowsAdapter` repassa o flag.
- **HeroView**: botões "▶ Assistir" e "ⓘ Mais informações" (callbacks `onPlay`/`onInfo`), selo "★ Achamos que você vai gostar!" para títulos com avaliação ≥ 6,5, e cantos arredondados (`clipToOutline`).
- Preservados: progresso vermelho embaixo, selo ✓ de assistido, pré-carregamento das próximas capas.

### `app/src/main/java/br/com/streamhub/DetailActivity.kt`
- **Sidebar removida**: no lugar, botão "‹ Voltar" no topo esquerdo e engrenagem de configurações no topo direito (mantém `Session.pendingTab = -2`).
- Novos botões **"Episódios e mais"** (séries) e **"Mais parecidos"** abaixo dos botões principais.
- **`showEpisodes()` refeito**: lista **vertical** de episódios — miniatura paisagem (200×112) à esquerda, título "Ep. n – ...", sinopse, duração, barra de progresso e "✓ Assistido"; pílulas de temporada no topo mantidas.
- `playBtn` já dizia "Continuar T<n> Ep. <n>" quando há progresso (mantido); lógica de `playEpisode`/`nextEp`/fila não mudou.

### `app/src/main/java/br/com/streamhub/Ui.kt`
- Nova classe **`TopBar`** (avatar, busca, abas, configurações, marca STREAMHUB; `select()` destaca a aba ativa).
- `LEFT` 76 dp → **28 dp** (sem barra lateral, o conteúdo começa com margem esquerda de ~28 dp).
- Cores mantidas (fundo #141414, vermelho #E31B23).
- Classe `Sidebar` **mantida sem uso** (sem erro de compilação) para não quebrar nada que ainda a referencie.

### `README.md` (raiz da v2)
- Reescrito em pt-BR documentando a 1.4 (visual Netflix, pt-BR total, Continuar assistindo deduplicado, Top 10, busca com teclado, episódios em lista vertical), a troca **Jogos → Canais** (o app IPTV não tem jogos) e como gerar o APK pelo GitHub Actions (mesmo fluxo do original).

### `RESUMO_MUDANCAS.md` (este arquivo)
- Lista arquivo por arquivo o que mudou.

## Arquivos NÃO alterados
`App.kt`, `ChannelsActivity.kt`, `Img.kt`, `Loader.kt`, `Models.kt`, `Net.kt`, `PlayerActivity.kt`, `TrailerActivity.kt`, `AndroidManifest.xml`, `res/*`, `.github/*`, `streamhub.jks`, `build.gradle.kts` (raiz), `settings.gradle.kts`, `gradle.properties` — Xtream/M3U, perfis, canais ao vivo, player, detalhes, favoritos, trailer e controle dos pais continuam como no original.

## Verificação feita
- `grep` nas telas principais: não restam "Choose a Profile", "Continue Watching", "Top 10 TV Shows", "We think you'll love this", "Because you watched", "My Netflix", "Games", "More Info", "Episodes & More", "Home"/"Shows"/"Movies"/"Search"/"Play" como texto de UI.
- Referências à Sidebar removidas de `MainActivity` e `DetailActivity` (só restam comentários e a classe sem uso em `Ui.kt`).
- Contagem de chaves/parênteses/colchetes balanceada em todos os 13 arquivos `.kt` (checagem por script Python).
- **Não foi compilado com Gradle** (não há JDK neste ambiente) — gerar o APK pelo GitHub Actions antes de instalar.
