# Tambourine Music Player (Port para Android)

_Sua música, sem distrações._

Um reprodutor de música simples, rápido e direto ao ponto para a sua biblioteca local — agora portado nativamente para **Android** (`.apk`).

### 📥 Download e Instalação no Android

Baixe o arquivo instalável **`.apk`** na aba [Releases](https://github.com/FelipePF/Tambourine-android-port/releases) (ou diretamente o arquivo [`tambourine-android.apk`](tambourine-android.apk) na raiz do repositório) e instale no seu dispositivo Android (Android 8.0 / API 26 ou superior).

![Tela principal](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/main_window.png)

---

## 📱 Pensado para Celulares Dobráveis (Foldables)

Esta versão para Android foi projetada e otimizada especialmente para **celulares dobráveis (Foldables)**, além de smartphones convencionais e tablets:

- **Layout Responsivo em Duas Colunas (Tela Aberta):** Quando o celular dobrável está aberto, o Tambourine aproveita toda a tela interna exibindo **dois painéis simultâneos lado a lado** — mantendo o **Player** sempre visível de um lado enquanto você navega pela **Biblioteca** ou pela **Fila de Reprodução** do outro, com barra lateral (`NavigationRail`).
- **Modo Compacto Inteligente (Tela Externa / Fechado):** Com o aparelho fechado (ou em telas tradicionais), a interface se adapta automaticamente para o layout compacto de coluna única com **barra de navegação inferior (`BottomBar`)**.
- **Continuidade sem Interrupções:** Ao abrir ou fechar o celular dobrável, o layout e os painéis fazem a transição em tempo real sem reiniciar a atividade e sem interromper a música em reprodução.

---

### ✨ Funcionalidades

- **Escaneamento automático (`MediaStore`) + Seletor de Pastas/Arquivos:** Carrega automaticamente as músicas do aparelho ou permite escolher pastas e arquivos manualmente.
- **Cores dinâmicas por álbum:** A paleta de cores de toda a interface se adapta suavemente à capa da música em reprodução (com suporte a tema Claro, Escuro e Automático).
- **Forma de onda interativa:** Barra de progresso em formato de onda estéreo gerada a partir do áudio da faixa.
- **Letras sincronizadas (`.lrc` e embutidas):** Acompanhe a letra em tempo real com rolagem automática e toque no verso para avançar/retroceder.
- **Controles de mídia do Android (`MediaSession`):** Integração com controles na tela de bloqueio, barra de notificações e fones Bluetooth.
- **Filtros e ordenação avançados:** Filtre e ordene rapidamente por artista, álbum, faixa, data, listas de reprodução (`.m3u`) ou busca textual.

### 🎯 Princípios do Projeto

- **100% Local e Offline:** Nenhuma conexão com a internet é estabelecida; suas músicas permanecem apenas no seu dispositivo.
- **Somente Leitura:** Sua coleção de músicas é acessada apenas em modo de leitura, sem alterar seus arquivos originais.
- **Leve e Direto:** Os próprios metadados das suas músicas são a fonte da verdade, sem bancos de dados pesados ou rastreadores.

---

## 📸 Capturas de Tela

![Fila de reprodução atual](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/queue.png)
![Tema claro](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/7b7280ba2f4faf6f379e5c49545549a8c17f6f6b/screenshots/light_theme.png)
![Filtro de artistas e opções de ordenação](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/filters.png)
![Filtro de artista com letras](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/filter_lyrics.png)
![Interface de busca](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/search.png)
![Formato compacto (tela externa / smartphone)](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/small.png)

---

## 🌍 Traduções

O aplicativo está traduzido para:

- Português Brasileiro (`pt-rBR`)
- Inglês (`en`)
- Alemão (`de`)
- Croata (`hr`)
- Francês (`fr`)
- Italiano (`it`)
- Russo (`ru`)

Para adicionar ou editar uma tradução, adicione um arquivo `strings.xml` na pasta correspondente dentro dos [recursos do app](src/main/res), como o arquivo em [Português Brasileiro](src/main/res/values-pt-rBR/strings.xml).

---

## 🛠️ Compilando o APK a partir do código-fonte

Para gerar o `.apk` localmente via linha de comando:

```bash
./gradlew assembleRelease
```

O pacote assinado será gerado em `build/outputs/apk/release/tambourine-release.apk`.

---

## 💻 Projeto Original (Linux Desktop)

Este repositório é um port para Android baseado no projeto original [Tambourine Music Player](https://github.com/MMarco94/tambourine-music-player) desenvolvido por [MMarco94](https://github.com/MMarco94) para Linux Desktop. Caso procure a versão original de Desktop para Linux, ela está disponível no Flathub:

<a href='https://flathub.org/apps/io.github.mmarco94.tambourine'><img width='160' alt='Baixar no Flathub' src='https://dl.flathub.org/assets/badges/flathub-badge-en.png'/></a>
