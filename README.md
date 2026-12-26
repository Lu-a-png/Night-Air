<p align="center">
  <img src="docs/logo.svg" width="160" alt="Night Air">
</p>

<h1 align="center">Night Air</h1>

<p align="center">
  Player IPTV para Android celular e Android TV — leve, rápido e feito
  tanto para o toque quanto para o controle remoto.
</p>

O Night Air não vem com listas nem conteúdo: você cadastra as suas listas,
com o nome que quiser, e o aplicativo organiza tudo em seções próprias.

## Recursos

- **TV ao vivo, filmes e séries** em seções separadas, cada uma com as
  categorias da lista — deitado, as categorias ficam numa coluna lateral e
  a grade ocupa o resto da tela.
- **Dois motores de reprodução**: Media3 como principal e mpv de reserva
  automática quando o principal não abre a fonte.
- **Fontes alternativas por título**, com escolha de áudio
  (dublado/legendado/outras), teste de fontes e troca dentro do player.
  Se a fonte escolhida falhar, o player gira pelas outras do mesmo áudio
  até uma tocar.
- **Guia de programação (EPG)** opcional, com o programa de agora e o
  próximo em cada canal.
- **Continuar assistindo** de onde parou, favoritos e recentes.
- **Janelinha (PiP)**, faixas de áudio e legenda, proporção de tela e
  atalho de canais em tela cheia.
- **Navegação por controle remoto** de verdade: foco sempre visível, um
  OK ativa, e as opções do player navegáveis com o vídeo rolando.
- **Abertura segura**: se algo falhar ao abrir, uma tela de recuperação
  mostra o motivo sem apagar listas, favoritos ou recentes.

## Compilar

Requer **JDK 17** e o **Android SDK**. O projeto usa Gradle 9.8.2,
Kotlin 2.4.20 e Android Gradle Plugin 9.4.0.

```bash
# Celular e TV 64-bit
./gradlew :app:assembleArm64Debug

# Aparelhos 32-bit (projetores e celulares antigos)
./gradlew :app:assembleV7aDebug

# Testes unitários
./gradlew :app:testArm64DebugUnitTest
```

- `minSdk 24` — Android 7 ou mais novo.
- O motor de reserva (mpv) requer Android 8 ou mais novo; em aparelhos
  mais antigos o app usa somente o motor principal e avisa na tela.
- Um APK por arquitetura, para ninguém carregar a biblioteca do outro.

> O `gradle-wrapper.jar` não está no repositório. Se o `./gradlew` não
> rodar, gere o wrapper com um Gradle instalado (`gradle wrapper`) ou
> abra o projeto no Android Studio.

## Estrutura

```
app/src/main/java/br/night/proto/
├── MainActivity.kt     entrada do app (celular + TV)
├── data/               listas, catálogo, guia, estado e resolução de fontes
├── player/             motores de reprodução
└── ui/                 telas, player, tema e ícones
app/src/main/assets/    receitas declarativas de resolução
app/src/test/           testes unitários
```

## Licença

Este projeto é distribuído sob a **GNU Affero General Public License
v3.0 (AGPL-3.0)**. Veja o arquivo [LICENSE](LICENSE) para o texto
completo.
