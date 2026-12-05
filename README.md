# StreamHub — versão 1.4 (visual Netflix)

Player de listas IPTV feito **só para Android TV** (TV Box, Chromecast com Google TV, TVs com Android TV), com visual de catálogo e controle remoto. Sem cadastro e sem pagamento:
o usuário abre, adiciona a própria lista e assiste. O app **não traz canais nem conteúdo**.

## O que mudou na 1.4
- **Visual estilo Netflix, tudo em português**: barra superior com avatar do perfil, busca e abas **Início | Séries | Filmes | Canais | Minha Netflix**, marca STREAMHUB em vermelho à direita. A barra lateral de ícones da 1.3 saiu (o código dela ficou em `Ui.kt`, sem uso).
- **Tela de perfil**: "Escolha um perfil", com a lista de perfis em **vertical à esquerda**, o nome do perfil ao lado do avatar e **✎ Editar** ao focar (gerenciar perfis continua disponível).
- **Herói de largura total com cantos arredondados**, que acompanha o cartão focado, com botões **Assistir** e **Mais informações** e o selo **"Achamos que você vai gostar!"** nos títulos bem avaliados.
- **Cartão focado expande para paisagem larga (~420×236 dp, 16:9)** mostrando o banner; ao perder o foco volta a 116×174.
- **Top 10**: fileiras "Top 10 hoje", "Top 10 séries hoje" e "Top 10 filmes hoje" com o número gigante (1 a 10) à esquerda do pôster.
- **Continuar assistindo sem episódios duplicados**: agora aparece **só um cartão por filme ou série** — o mais recente, com o progresso de onde você parou. Se você assistiu aos episódios 1, 2 e 3 de uma série, só o episódio 3 aparece; outra série diferente aparece como outro cartão, também só um. O histórico continua guardando cada episódio separado; só a exibição deduplica (ver `Store.continueWatching`).
- **Busca com teclado na tela**: letras a–z, números 0–9, espaço e apagar, navegável com o controle remoto; categorias clicáveis (**Comédias, Ação, Infantil e Família, Terror, Documentários, Anime**) e, à direita, **"Recomendações para você"** antes de digitar e os resultados depois.
- **Tela do título**: botões **"Assistir ao episódio 1"** / **"Continuar T<n> Ep. <n>"** (quando há progresso), **"Episódios e mais"** e **"Mais parecidos"**; episódios em **lista vertical** (miniatura paisagem, título, sinopse, duração, barra de progresso e ✓ se assistido), com pílulas de temporada no topo.
- **Abas por conteúdo**: Início (Continuar assistindo, Top 10 hoje, Novidades, Filmes, Séries, Canais ao vivo), Séries (Porque você assistiu..., Séries em destaque, grupos, Top 10 séries hoje, Achamos que você vai gostar), Filmes (Achamos que você vai gostar, grupos, Top 10 filmes hoje) e Minha Netflix (Continuar assistindo + favoritos).

### Sobre a aba "Jogos" do vídeo
O vídeo de referência mostra uma aba **Jogos**, mas o StreamHub é um player de IPTV e **não tem jogos**. Para a TV ao vivo não ficar sem acesso, a aba no lugar de Jogos é **Canais** (abre a tela de canais ao vivo, como antes). Nada mais muda por causa disso.

## Listas aceitas
- **Xtream Codes**: servidor, usuário e senha (separa TV ao vivo, filmes e séries).
- **M3U/M3U8**: por link ou arquivo do aparelho.
- Várias listas salvas; trocar, renomear, remover e atualizar em Configurações.

## Versão 1.3 (correções)
- Capas: downloads em paralelo, imagens do tamanho certo (TMDB) e banners em HD; o cartão aberto não dá mais zoom (usa o banner paisagem ou só a borda).
- Séries: episódios numa faixa só (o foco não pula mais para o botão Assistir); próximo episódio na ordem certa e "Pular para a Temporada N" no último episódio.
- Menu lateral não vai mais para Buscar sozinho; busca do início só de filmes e séries (canais têm busca própria na aba Canais).
- Canais abrem mais rápido (.ts primeiro, buffer menor) com opção Anti-travamento e reconexão automática.
- Foto do perfil por link.

## Versão 1.2
- Banner de destaque fixo no alto; o cartão selecionado se expande (como no catálogo de TV).
- Capas com cache grande e carregamento antecipado.
- Perfis ("Quem está assistindo?") com botão +; cada perfil é uma fonte (Xtream, M3U, arquivo ou P2P Binstream por link).
- Canais: grade com categorias, canais, prévia e programação; no canal ao vivo, OK abre a lista e ▲▼ trocam de canal.
- Player: ◀ ▶ = 10s, ▲ abre opções (qualidade, legendas, áudio, velocidade, proporção), próximo episódio, barra vermelha de progresso e marca de assistido.
- Trailer dentro do app (com som) e no fundo (sem som ou com som), em Configurações.

## Recursos
- Início com destaque, Continuar assistindo, Top 10, Novidades, Canais, Filmes e Séries; filas por categoria.
- Detalhes com sinopse, temporadas e episódios (Xtream) e guia de programação curto dos canais (Xtream).
- Busca, favoritos, histórico (continua de onde parou) e controle dos pais com PIN (esconde categorias adultas).
- Player com barra de progresso, legenda, troca de áudio, qualidade e proporção da imagem.
- Atualiza a lista sozinho ao abrir (mostra a salva na hora e atualiza em segundo plano).

## Como gerar o APK (GitHub)
1. Crie um repositório e envie **todo o conteúdo** desta pasta (inclusive `.github`).
2. Aba **Actions > Gerar APK > Run workflow** (ou rode a cada envio).
3. Baixe `StreamHubTV-Netflix-v3-apk` em Artifacts (uns 3 a 6 minutos). Para link direto, crie uma tag `v1.4`: o APK vai para Releases.

## Instalar
- **Android TV / TV Box**: app Downloader com o link do APK, ou `adb install app-release.apk`.

## Importante
- A senha da chave de assinatura (`streamhub.jks`) está no `app/build.gradle.kts`. Deixe o repositório **privado**.
- P2P Binstream: não está incluído (veja a conversa com o desenvolvedor).
- Este projeto **não foi compilado aqui** (não há JDK neste ambiente): as chaves/parênteses foram conferidos e as strings em inglês da UI foram revisadas, mas compile pelo GitHub Actions antes de instalar.
