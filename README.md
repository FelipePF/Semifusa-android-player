# Tambourine Music Player (Port para Android)

_Sua música, sem distrações._

Um reprodutor de música simples, rápido e direto ao ponto para a sua biblioteca local — agora portado nativamente para **Android** (`.apk`).

### 📥 Download e Instalação no Android

Baixe o arquivo instalável **`.apk`** na aba [Releases](https://github.com/FelipePF/Tambourine-android-port/releases) (ou diretamente o arquivo [`tambourine-android.apk`](tambourine-android.apk) na raiz do repositório) e instale no seu dispositivo Android (Android 8.0 / API 26 ou superior).

![Tela principal](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/main_window.png)

---

## 📱 Pensado para Celulares Dobráveis (Foldables)

Esta versão para Android foi projetada e otimizada especialmente para **celulares dobráveis (Foldables)**, além de smartphones convencionais e tablets:

- **Divisão Automática 50/50 (Tela Aberta):** Ao abrir o celular dobrável, o Tambourine divide automaticamente a tela ao meio com **dois painéis simultâneos lado a lado** — exibindo a **Biblioteca** (ou **Fila de Reprodução**) de um lado e o **Player** do outro, mesmo que você estivesse na aba do Player com o aparelho fechado.
- **Navegação Superior Alinhada no Player:** Com o aparelho aberto, os botões de **Biblioteca (Home)** e **Fila** ficam dispostos lado a lado na horizontal no canto superior esquerdo do Player, sem cobrir ou sobrepor a capa do álbum.
- **Modo Compacto Inteligente (Tela Externa / Fechado):** Com o aparelho fechado (ou em telas tradicionais), a interface se adapta automaticamente para coluna única com **barra de navegação inferior (`BottomBar`)** transparente, integrada ao desfoque de fundo da capa.
- **Continuidade sem Interrupções:** Ao abrir ou fechar o celular dobrável, a transição entre os modos acontece em tempo real sem reiniciar o aplicativo e sem interromper a música em reprodução.

---

### ✨ Funcionalidades

- **Indicador de Qualidade de Áudio (Lossless & Hi-Res) por Cores:** Exibe de forma fixa no centro do Player (acima do botão de Play/Pause, entre os tempos da faixa) a **profundidade de bits**, **taxa de amostragem** e **formato** da música atual (ex.: `24-bit • 96 kHz • FLAC`), classificados por cor:
  - ⚪ **Branco (Básico / Com perdas):** Faixas em formatos com perdas (`MP3`, `AAC`, `M4A`, `OGG`, `OPUS`, `WMA`).
  - 🔵 **Azul (Lossless Padrão / Qualidade CD):** `16-bit` e taxas de `44.1 kHz` / `48 kHz` em arquivos sem perdas.
  - 🟡 **Dourado (Hi-Res / Sem perdas):** Formatos sem perdas (`FLAC`, `ALAC`, `WAV`, `AIFF`), profundidades de `24-bit` / `32-bit` e amostragens Hi-Res (`88.2 kHz`, `96 kHz`, `176.4 kHz`, `192 kHz+`).
- **Reprodução Nativa Sem Recompressão:** Toca diretamente o arquivo de áudio original (`FLAC`, `ALAC`, `WAV`, `AIFF`, `MP3`, `AAC`, `OGG`, `OPUS`) sem recomprimir ou alterar o sinal da faixa.
- **Capas de Álbum em Alta Nitidez (Supersampling 2×):** Extrai a capa original diretamente das tags embutidas no arquivo de áudio ou da pasta do álbum (evitando miniaturas comprimidas do sistema) e renderiza com **supersampling 2×** (até `3072px`) em passe único pela GPU (`FilterQuality.High`).
- **4 Temas Visuais (incluindo Preto AMOLED Puro):**
  - **Automático**, **Claro** e **Escuro:** A paleta de cores e o plano de fundo desfocado se adaptam dinamicamente às cores da capa do álbum (incluindo a barra inferior transparente).
  - **Preto AMOLED:** Fundo `#000000` puro sem desfoque de capa, ideal para telas AMOLED/OLED e economia de bateria.
- **Cache Instantâneo da Biblioteca:** Sua coleção de músicas, capas e paletas de cores ficam salvas em cache binário local de alta velocidade. O app abre instantaneamente sem reescanear as músicas ao minimizar ou fechar, atualizando apenas quando você clica em **"Recarregar biblioteca"** ou altera as pastas nas configurações.
- **Reprodução Contínua em Segundo Plano:** Serviço de mídia em primeiro plano (`Foreground Service` + `MediaSession`) que garante reprodução sem cortes com o app minimizado ou tela bloqueada, integrado à barra de notificações, tela de bloqueio e controles Bluetooth.
- **Escaneamento automático (`MediaStore`) + Seletor de Pastas/Arquivos:** Carrega automaticamente as músicas do dispositivo ou permite escolher pastas e arquivos manualmente.
- **Forma de onda interativa:** Barra de progresso em formato de onda estéreo para navegação rápida na faixa.
- **Filtros e ordenação avançados:** Filtre e ordene rapidamente por artista, álbum, faixa, data, listas de reprodução (`.m3u`) ou busca textual.

### 🎯 Princípios do Projeto

- **100% Local e Offline:** Nenhuma conexão com a internet é estabelecida; suas músicas permanecem apenas no seu dispositivo.
- **Somente Leitura:** Sua coleção de músicas é acessada apenas em modo de leitura, sem alterar seus arquivos originais.
- **Leve e Direto:** Os próprios metadados das suas músicas são a fonte da verdade, sem bancos de dados pesados ou rastreadores.

---

## ⚡ Otimizações e Desempenho

O projeto recebeu otimizações profundas de compilação, memória, CPU e GPU para extrair o máximo de desempenho e eficiência energética nos aparelhos Android modernos (mantendo compatibilidade desde o Android 8.0 / API 26):

- **APK Ultra-Enxuto (~1,8 MB) com Otimização de Programa Inteiro (R8):** Otimização agressiva de bytecode (`minifyReleaseWithR8` + `shrinkReleaseRes` + `proguard-android-optimize`), removendo milhares de classes e ícones não utilizados das bibliotecas (*Tree Shaking*), aplicando *inlining* de funções curtas e fusão de classes para que o executável caiba integralmente no cache L2/L3 do processador.
- **Hardware Bitmaps Direto na VRAM (`ImageDecoder` + `ALLOCATOR_HARDWARE`):** No Android 9+ (API 28+), as capas em alta resolução do Player são decodificadas e dimensionadas em passe único diretamente para a memória de vídeo da GPU (`GraphicBuffer`), sem ocupar o heap de RAM da CPU e com zero cópia CPU→GPU ao desenhar na tela.
- **Cálculos de Cor Zero-Alocação (Sem JNI):** Conversões de espaço de cor (`Color.hsb()`) reescritas em matemática pura de ponto flutuante (`Float`) diretamente nos registradores da CPU, eliminando alocações de arrays temporários no heap e chamadas JNI (`RGBToHSV`).
- **Isolamento de Camadas Gráficas e Recomposição de 1 Hz:**
  - O indicador de tempo da música (`SeekerTime`) unifica os cálculos de tempo decorrido e restante para recompor apenas **1 vez por segundo** (em vez de 20 vezes por segundo).
  - A forma de onda interativa (`WaveformUI`) roda isolada em uma `graphicsLayer()` própria na GPU, evitando invalidações de layout no restante do Player.
  - Eliminado o passe redundante de *fragment shader* AGSL (`paperNoise`) antes do desfoque de fundo de `64.dp`, economizando milhões de operações de GPU por quadro em telas grandes de celulares dobráveis.
- **Cache Binário Persistente (`LibraryCache`):** Serialização binária compacta da biblioteca com miniaturas WebP e paletas pré-computadas para abertura instantânea do app.
- **Port de Espectrograma Real com Pré-Processamento Assíncrono e Cache SHA-256 (`WaveformExtractor` & `WaveformCache`):**
  - Decodificação de hardware nativa (`MediaExtractor` + `MediaCodec`) analisando amostras PCM puras de 16-bit e float (estéreo e mono) em 240 bandas de resolução acústica real, substituindo curvas simuladas.
  - Pré-processamento assíncrono em segundo plano durante a leitura da biblioteca (`WaveformPreloader`) com verificação criptográfica SHA-256 (`caminho_tamanho_modificação`).
  - Cache binário persistente ultraleve de ~1,9 KB por faixa em armazenamento interno (`filesDir/waveform_cache/`). Músicas já analisadas são verificadas e ignoradas em 0,001 ms, eliminando qualquer reprocessamento em recarregamentos futuros e permitindo carregamento instantâneo (< 1 ms) no Player sem transições no meio da faixa. Opção dedicada na aba de Aparência com barra de progresso em tempo real.

---

## 📸 Capturas de Tela

![Fila de reprodução atual](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/queue.png)
![Tema claro](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/7b7280ba2f4faf6f379e5c49545549a8c17f6f6b/screenshots/light_theme.png)
![Filtro de artistas e opções de ordenação](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/filters.png)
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
