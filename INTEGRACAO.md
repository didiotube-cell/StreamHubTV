# Assistindo agora — integração

## 1. O que já existia nos arquivos enviados

| Arquivo | O que oferece | Uso aqui |
|---|---|---|
| `License.kt` | ID do aparelho `DNET-XXXXXXXX` (`deviceId`), licença salva com `cliente` (`entry`), `LicenseGuard.blocked` | identifica cliente/código |
| `Models.kt` | `ListInfo` (id/nome do perfil em `Session.info`), `Item`, `Episode`, `K_LIVE/K_MOVIE/K_SERIES` | perfil, título e tipo |
| `Net.kt` | `Net.ui` (Handler principal) e executores | heartbeat |
| `Cloud.kt` | Firebase Auth + Firestore via REST (`FIREBASE_API_KEY`, `FIREBASE_PROJECT_ID`) | destino dos dados |
| Gist `clientes.json` | **somente leitura** (licenças) | não serve para receber dados |

Não existe nenhuma rota de "assistindo agora". O Gist é público e só lido; o Firestore atual só aceita `users/{uid}` do próprio usuário. Nenhuma API do gestor aparece nos arquivos: o `gerador-codigos-dnet.html` é uma página estática (localStorage).

## 2. O que falta criar (backend)

1. **Firebase Console → Authentication → Sign-in method:** ativar **Anônimo** (E-mail/senha já está ativo).
2. **Authentication → Users → Add user:** criar o e-mail/senha do administrador (para o painel).
3. **Firestore → Regras:** colar `firebase/firestore.rules` (troque `SEU_EMAIL_ADMIN@exemplo.com`) e Publicar.
4. Publicar `manager/painel-assistindo-agora.html` (GitHub Pages ou abrir local) e entrar com o e-mail do admin.

Coleção/documento criado automaticamente pelo app: `nowWatching/{DNET-XXXXXXXX}` (um por aparelho).

### Payload (campos do documento)

| Campo | Tipo | Exemplo |
|---|---|---|
| `clientId` | string | `DNET-1A2B3C4D` |
| `clientName` | string | nome em `clientes.json` |
| `profileId` / `profileName` | string | `ListInfo.id` / `ListInfo.name` |
| `type` | string | `live`, `movie`, `series`, `trailer` |
| `itemKey` | string | `Item.key` / `Episode.key` |
| `title` / `subtitle` | string | série + `T1 E3 · nome` |
| `status` | string | `playing`, `paused`, `stopped` |
| `startedAt` / `clientAt` | inteiro (ms) | início e hora do aparelho |
| `serverAt` | timestamp | hora do servidor (fonte para online/offline) |

Online = `status` ≠ `stopped` e `serverAt` com menos de 90 s. Nunca são enviados servidor, usuário ou senha da lista.

## 3. Integração no app

Copie `NowWatchingTracker.kt` para `app/src/main/java/br/com/streamhub/`. Nenhuma dependência nova; `INTERNET` já é usada pelo app.

Os arquivos do player/Activities não foram enviados, então os pontos abaixo usam nomes genéricos. Aplique onde a reprodução realmente começa e termina.

```diff
 // onde a reprodução inicia (ex.: após prepare / quando começa a tocar)
+NowWatchingTracker.startItem(this, item)                 // canal ou filme
+NowWatchingTracker.startEpisode(this, seriesTitle, ep)   // episódio de série
+NowWatchingTracker.start(this, NowWatchingTracker.TRAILER, key, title)  // trailer

 // quando pausar/retomar
+NowWatchingTracker.setPaused(!isPlaying)

 // fim do vídeo ou ao sair do player
+NowWatchingTracker.stop()
```

Exemplo com Media3/ExoPlayer (ajuste ao seu player):

```kotlin
player.addListener(object : Player.Listener {
    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) NowWatchingTracker.startItem(this@PlayerActivity, item)  // ignora se já é o mesmo
        else NowWatchingTracker.setPaused(true)
    }
    override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_ENDED) NowWatchingTracker.stop()
    }
})
```

`onStop`/`onDestroy` da Activity que iniciou a reprodução param o rastreador automaticamente (ActivityLifecycleCallbacks). Se o app voltar a tocar após `onStart`, chame `start...` de novo.

Sem coroutines: o projeto usa `Executors` + `Handler`, e o módulo segue esse padrão. Só guarda o `Application` e uma `WeakReference` da Activity, então não há vazamento.

## 4. Limitações

- Qualquer aparelho com login anônimo consegue gravar no documento de um ID válido (formato `DNET-XXXXXXXX`). Para impedir falsificação seria preciso uma Cloud Function que confira o ID no `clientes.json`.
- Aparelhos sem licença salva (`License.entry`) não enviam nada.
