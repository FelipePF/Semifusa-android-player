# Tambo Music Player (Port para Android)

_Sua música, sem distrações._

Um reprodutor de música simples, rápido e direto ao ponto para a sua biblioteca local — agora portado nativamente para **Android** (`.apk`) com o nome **Tambo**.

### 📥 Download e Instalação no Android

Baixe o arquivo instalável **`.apk`** na aba [Releases](https://github.com/FelipePF/Tambourine-android-port/releases) (ou diretamente pelo arquivo [`tambo-android.apk`](tambo-android.apk) na raiz do repositório) e instale no seu dispositivo Android (compatível com Android 8.0 / API 26 ou superior).

![Tela principal](https://raw.githubusercontent.com/MMarco94/tambourine-music-player/2e6970c977d941db62e6b58d3a73d82e308bf86c/screenshots/main_window.png)

---

## 📱 Experiência Fluida em Celulares Dobráveis (Foldables) e Smartphones

Esta versão para Android foi projetada e otimizada especialmente tanto para **smartphones convencionais** quanto para **celulares dobráveis (Foldables)** e tablets:

- **Transição por Gestos de Arrasto Lateral (Swipe Horizontal Pager):** Nos modos smartphone e dobrado, deslize o dedo horizontalmente para os lados para transitar de forma suave e contínua entre as 4 áreas principais: **Playlists (0) ⇄ Biblioteca (1) ⇄ Player (2) ⇄ Fila (3)**, sem a necessidade de tocar nos botões.
- **Barra de Navegação Inferior Circular Ergonômica (`TambourineBottomBar`):**
  - Botões circulares amplos e confortáveis ao toque (`54.dp`) com ícones nítidos de `28.dp`.
  - **Trio Centralizado:** Botões de Biblioteca, Player e Fila perfeitamente centralizados na tela, com o botão do Player exatamente no meio e indicador visual em pílula sincronizado com a tela ativa.
  - **Extremidades Funcionais:** Botão de acesso rápido à área de **Playlists** na ponta esquerda e botão de **Configurações / Menu** na ponta direita (com indicador visual de cronômetro ativo quando o Sleep Timer estiver em execução). O volume é gerenciado de forma nativa e bit-perfect pelos botões físicos e mixer do celular.
  - Fundo translúcido integrado organicamente ao desfoque da capa do álbum em reprodução.
- **Divisão Automática 50/50 (Tela Aberta / Foldable):** Ao abrir o celular dobrável, a interface se divide automaticamente ao meio com **dois painéis simultâneos lado a lado** — exibindo a **Biblioteca** (ou **Fila**) de um lado e o **Player** do outro.
- **Navegação Superior Alinhada no Player:** No modo aberto, os botões de **Biblioteca (Home)** e **Fila** ficam alinhados na horizontal no topo do Player, preservando a área nobre da capa do álbum.
- **Continuidade sem Interrupções:** Ao abrir ou fechar o dispositivo dobrável, o layout se adapta instantaneamente sem recarregar o app ou pausar o áudio.

---

## ✨ Funcionalidades

- **Indicador de Qualidade de Áudio (Lossless & Hi-Res) por Cores:** Exibe de forma fixa no centro do Player (entre os tempos da faixa) a **profundidade de bits**, **taxa de amostragem** e **formato** da música atual (ex.: `24-bit • 96 kHz • FLAC`), classificados por cor:
  - ⚪ **Branco (Básico / Com perdas):** Faixas em formatos com perdas (`MP3`, `AAC`, `M4A`, `OGG`, `OPUS`, `WMA`).
  - 🔵 **Azul (Lossless Padrão / Qualidade CD):** `16-bit` e taxas de `44.1 kHz` / `48 kHz` em arquivos sem perdas.
  - 🟡 **Dourado (Hi-Res / Sem perdas):** Formatos sem perdas (`FLAC`, `ALAC`, `WAV`, `AIFF`), profundidades de `24-bit` / `32-bit` e amostragens Hi-Res (`88.2 kHz`, `96 kHz`, `176.4 kHz`, `192 kHz+`).
- **Motor de Áudio Media3 com Mixagem Mono e Estéreo:**
  - Suporte ao novo motor de áudio Media3 ExoPlayer com processamento de sinal em tempo real.
  - **Processador Mono Otimizado (`MonoAudioProcessor`):** Opção direta nas configurações de Áudio para alternar entre Estéreo e Mono, mixando canais L+R a nível de bit sem distorção — perfeito para audição com um único fone de ouvido ou caixas de som mono.
- **Aba "In-Ear e TWS" e Áudio Espacial (Binaural HRTF - Modelo Steam Audio):**
  - **Identificação de Fone, Codec e Especificações Reais:** Detecta automaticamente o dispositivo conectado (Bluetooth A2DP/LE, Fone Cabeado P2/P3 3.5mm ou USB-C DAC/IEM), consultando diretamente a pilha de áudio do Android (`BluetoothA2dp` / `BluetoothCodecStatus`). Exibe o nome exato do modelo (ex.: *KZ Castor*, *Moondrop Space Travel*, *Galaxy Buds*, *Sony WH-1000XM4*), o codec ativo real (**LDAC**, **aptX HD**, **aptX**, **AAC**, **LC3**, **SBC** ou **PCM Bit-Perfect**), a taxa de amostragem (`96.0 kHz`, `48.0 kHz`), resolução em bits (`24 bits`, `16 bits`) e o selo dourado **HI-RES AUDIO WIRELESS**. Inclui botão de atalho direto para as configurações de Bluetooth do sistema.
  - **Áudio Espacial Binaural HRTF (Modelo Valve Corporation / Steam Audio):**
    - **O Problema Acústico em Fones:** Em fones intra-auriculares (IEMs) e TWS normais, a música estéreo soa isolada em cada ouvido (som "preso dentro do crânio" ou *in-head localization*), causando desconforto e fadiga auditiva prolongada por não reproduzir como os ouvidos humanos interagem com o som no mundo real.
    - **Como Funciona o Processador:** O motor de DSP do aplicativo implementa o modelo binaural HRTF da **Valve Corporation (Steam Audio)**: simula caixas acústicas de estúdio posicionadas a ±30° à frente do ouvinte, calculando o **ITD** (atraso interaural de ~0.28ms via *ring-buffer* circular de baixa latência), a atenuação de sombra acústica da cabeça (**ILD**) e a sutil reflexão da concha da orelha (*pinna spectral cue*). O som deixa de parecer que está saindo de dentro da sua cabeça e se transforma em um palco sonoro holográfico 3D natural e aberto.
    - **3 Modos de Espacialização:**
      1. **Steam Audio (Binaural HRTF):** Calibrado com o modelo KEMAR da Valve Corporation, posicionando caixas virtuais a ±30° com atraso interaural preciso.
      2. **Palco Amplo (Wide Soundstage):** Abertura acústica e separação tridimensional estendida (processamento M/S + delay), ideal para IEMs fechados.
      3. **Monitores de Estúdio (Crossfeed):** Campo sonoro frontal de referência para mixagens clássicas e audição relaxada.
    - **Controle de Intensidade do Palco:** Barra deslizante de 20% a 100% (*Sutil*, *Equilibrado* e *Imersivo*).
    - **Desempenho Escovado no Bit:** Processamento em tempo real direto nas amostras PCM 16-bit e Float de áudio do ExoPlayer, com coeficientes pré-calculados em cache, latência zero, consumo desprezível de CPU (< 0.01%) e limitador suave cúbico para prevenir qualquer distorção harmônica. Quando desativado, opera em modo *bit-perfect pass-through*.
- **Aba "Equalizador Paramétrico" de Nível Audiófilo (PEQ):**
  - **Filtros IIR Biquad RBJ em Topologia Transposta Direta II:** Processador DSP de precisão (`ParametricEqAudioProcessor`) calibrado segundo as fórmulas do Cookbook de Robert Bristow-Johnson em formato Transposto Direto II (Direct Form II Transposed). Garante distorção de fase mínima, zero oscilações de ciclo limite e preservação dinâmica total para audiófilos.
  - **8 Bandas Paramétricas Totalmente Configuráveis (20 Hz a 20.000 Hz):**
    - **Frequência Central:** Ajuste contínuo com slider em escala logarítmica (20 Hz a 20 kHz).
    - **Ganho:** Controle fino de -15.0 dB a +15.0 dB com passos de 0.1 dB.
    - **Fator Q (Largura de Banda):** De 0.20 (banda ampla) a 10.00 (ajuste cirúrgico).
    - **Tipo de Filtro por Banda:** Alternância instantânea entre **Peak (Bell)**, **Low Shelf**, **High Shelf**, **Low Pass** e **High Pass**.
    - **Chave Liga/Desliga Individual:** Permite bypassar ou ativar bandas isoladamente para audição A/B.
  - **Controle de Pré-amplificador (Preamp Gain):** Controle dedicado de ganho de -15.0 dB a +15.0 dB para compensar picos positivos (*headroom*) e garantir ausência absoluta de saturação digital (*clipping* 0 dBFS).
  - **Gráfico Interativo de Resposta de Frequência:** Canvas interativo com renderização da curva matemática combinada em tempo real sobre grade logarítmica (50Hz a 20kHz, -12dB a +12dB). Cada banda exibe um nó numerado que pode ser tocado ou arrastado diretamente com o dedo (horizontalmente para frequência e verticalmente para ganho).
  - **Predefinições Audiófilas Calibradas:**
    - **Flat (Neutro):** Resposta linear pura (0 dB).
    - **Harman Target (IEM/In-Ear):** Curva de compensação acústica da indústria para fones intra-auriculares (graves profundos e limpos, médios abertos e extensão de ar).
    - **Bass Boost:** Reforço substancial de sub-graves sem mascarar os médios.
    - **Treble Boost:** Ênfase em microdetalhes, ar e brilho.
    - **Voz & Claridade:** Destaque para médios vocais e clareza acústica.
    - **Acústico / Clássico:** Textura natural e espacialidade para cordas e orquestras.
    - **Rock & Metal:** Graves com ataque rápido e guitarras presentes.
    - **Eletrônica & Hip-Hop:** Sub-graves viscerais e agudos cristalinos.
    - **Personalizado (Custom):** Memorização automática das suas preferências com salvamento persistente.
  - **Pass-through Bit-Perfect:** Quando desativado ou zerado, o processamento é ignorado a nível de bit sem alterar as amostras de áudio.
- **"Lab de áudio" — Visualizadores de Sinal em Tempo Real (Escovado no Bit):**
  - Acessível diretamente pelo menu de opções (junto com Configurações, Recarregar biblioteca e Sleep timer).
  - **4 Instrumentos de Análise em Tempo Real:**
    1. **Osciloscópio (Oscilloscope):** Traço duplo estéreo tempo-domínio (Canal L em Ciano e Canal R em Magenta) com estabilização por detecção de cruzamento por zero (*zero-crossing trigger*) e retículo de tensão em dB.
    2. **Espectrograma / Analisador de Espectro (Spectrogram):** 64 bandas logarítmicas calculadas via transformada rápida de Fourier (**FFT Radix-2 Cooley-Tukey de 1024 pontos**) com janelamento Hanning, balística analógica de queda suave, escala de 30 Hz a 20 kHz e rastreador contínuo de frequência de pico dominante (Hz e dB).
    3. **Waveform Split (Separação Multibanda):** 4 faixas oscilográficas empilhadas em tempo real através de filtros digitais IIR Butterworth de 2ª ordem: **Master (Banda Total)**, **Low (< 250 Hz - Graves/Sub-graves)**, **Mid (250 Hz a 4 kHz - Médios/Vozes)** e **High (> 4 kHz - Agudos/Ar)**.
    4. **Goniômetro & Medidor de Correlação de Fase (Goniometer):** Vetorscópio Lissajous Mid/Side (polar scope) que projeta a largura estéreo espacial e o campo de fase, acompanhado de barra analógica linear de **Correlação de Fase** (-1.0 em contra-fase a +1.0 em mono puro).
  - **Visualização Quádrupla (Quad View):** Painel multi-monitor 2x2 com todos os 4 visualizadores rodando simultaneamente a 60 FPS, permitindo tocar em qualquer um deles para expandir em tela cheia com detalhes avançados.
  - **Zero Consumo em Segundo Plano (Escovado no Bit):** Ciclo de vida estrito via `AudioLabAudioProcessor` e `DisposableEffect`. Quando a tela do Lab de áudio é fechada, a derivação de áudio (*audio tap*) e os cálculos matemáticos param imediatamente (0% de CPU, 0% de bateria consumida em segundo plano e *pass-through bit-perfect* O(1)).
- **Sleep Timer (Temporizador de Sono com Cronômetro):**
  - Acessível diretamente pelo botão de configurações (menu de 3 pontos).
  - **Temporizador Preciso sem Desvio:** Construído sobre `SystemClock.elapsedRealtime()`, pausando a música com exatidão ao término, mesmo com o dispositivo em repouso profundo (*doze mode*) e tela desligada.
  - **Mini Janela Rápida de Seleção:** Opções diretas de **5, 10, 15, 30, 45 e 60 minutos**, além de visualização do tempo restante e botão para desativar.
  - **Cronômetro Regressivo em Tempo Real (`MM:SS`):** Exibição do tempo restante diretamente no botão do menu com badge destacado e ícone de ampulheta, além de indicador em miniatura (ex.: `15m`) no botão externo da barra inferior.
- **Área Dedicada e Gerenciamento Nativo de Playlists:**
  - Nova aba principal **Playlists** integrada organicamente ao fluxo de navegação por swipe horizontal (**Playlists ⇄ Biblioteca ⇄ Player ⇄ Fila**).
  - **Criação e Persistência:** Crie playlists com qualquer nome personalizado; salvas nativamente em formato `.m3u` padrão na pasta do aplicativo.
  - **Adição Fácil via Menu de Contexto:** Ao tocar e segurar em qualquer faixa na Biblioteca ou na Fila, acesse a opção **"Adicionar à playlist"**, que abre um diálogo limpo para selecionar uma playlist existente ou criar uma nova instantaneamente.
  - **Reprodução em 1 Toque:** Toque no botão de reproduzir de qualquer playlist para colocá-la na fila instantaneamente.
- **Widget Nativo Compacto para a Tela Inicial do Android com Personalização Completa:**
  - **Aba "Widgets" nas Configurações:** Posicionada estrategicamente entre "Equalizador paramétrico" e "Biblioteca", oferece uma **prévia interativa em tempo real** do widget sobre o papel de parede com controles funcionais, refletindo qualquer ajuste instantaneamente nos widgets da tela inicial do celular.
  - **5 Temas de Fundo:**
    1. **Semi-transparente com desfoque (Frosted Glass):** Efeito vidro translúcido integrado organicamente ao papel de parede do sistema.
    2. **Preto AMOLED:** Fundo `#000000` absoluto para máxima economia de bateria em telas OLED.
    3. **Escuro clássico:** Tom ardósia refinado com bordas sutis.
    4. **Claro (Light):** Superfície clara e limpa com tipografia e controles escuros de alto contraste.
    5. **Preto fosco:** Acabamento carvão profundo.
  - **Personalização da Capa do Álbum:**
    - Alternância entre exibir ou ocultar a capa (modo ultra-compacto somente com texto).
    - **3 Formatos de Capa:** Bordas Arredondadas (Rounded), Circular (Circle) e Quadrada (Square).
  - **Selo Audiófilo de Formato de Áudio:** Opção de exibir ou ocultar a insígnia dourada com o formato do codec em reprodução (`FLAC`, `MP3`, `WAV`, `AAC`, `OGG`, `OPUS`, etc.).
  - **Controles Configuráveis:** Opção de exibir ou ocultar os botões Anterior e Próxima para um widget compacto focado no essencial.
  - **Sincronização Instantânea:** Atualização imediata em segundo plano via `CompactPlayerWidgetProvider` e `PlaybackService` com baixíssimo consumo de bateria.
- **Reprodução Nativa Sem Recompressão:** Toca diretamente o arquivo de áudio original (`FLAC`, `ALAC`, `WAV`, `AIFF`, `MP3`, `AAC`, `OGG`, `OPUS`) sem recomprimir ou degradar o sinal sonoro.
- **Capas de Álbum em Alta Nitidez (Supersampling 2×):** Extrai a capa original diretamente dos metadados do arquivo ou da pasta do álbum e renderiza com **supersampling 2×** (até `3072px`) em passe único via GPU (`FilterQuality.High`).
- **5 Temas Visuais Modernos:**
  - **Automático**, **Claro**, **Escuro** e **Vinho:** Paletas de cores e fundos desfocados que se adaptam dinamicamente às tonalidades da capa em reprodução, incluindo a elegante tonalidade **Vinho** (*Burgundy* `#800020`).
  - **Preto AMOLED Puro:** Fundo `#000000` absoluto sem renderização de desfoque, ideal para máxima economia de energia em telas OLED/AMOLED.
- **Tipografia Refinada com a Fonte Inter:**
  - Além da fonte padrão do sistema, o aplicativo oferece suporte completo à família tipográfica **Inter** — uma aclamada fonte de tipografia *neo-grotesque* criada por Rasmus Andersson (Ramos Anderson) para interfaces digitais e leitura em telas, escolhida a dedo por mim para oferecer máxima legibilidade, clareza e elegância aos títulos e elementos visuais em celulares e dobráveis. Permite alternar instantaneamente entre a fonte do sistema e a Inter nas configurações de Aparência.
- **Nova Aba "Biblioteca" nas Configurações:**
  - **Ocultar Número da Faixa:** Ganhe espaço horizontal ao ocultar a numeração das faixas, permitindo que títulos longos caibam na primeira linha.
  - **Ocultar Duração da Faixa:** Oculte o tempo de duração para expandir ainda mais a visibilidade dos nomes das músicas.
  - **Gerenciamento de Pastas:** Controle centralizado para escaneamento automático do Android (`MediaStore`), pastas manuais personalizadas e abertura de arquivos individuais.
- **Cache Instantâneo da Biblioteca:** Metadados, capas e paletas de cores salvos em cache binário de alta performance. O aplicativo abre instantaneamente sem reescanear a biblioteca ao minimizar ou fechar.
- **Reprodução Contínua em Segundo Plano:** Serviço de primeiro plano (`PlaybackService` + `MediaSession`) compatível com Android 8 a 15, garantindo reprodução estável com tela desligada, controles na tela de bloqueio e comandos Bluetooth/fone.
- **Forma de Onda Interativa (Waveform):** Linha de tempo em formato de onda estéreo real para busca e navegação rápida pela faixa musical.
- **Filtros e Busca Instantânea:** Filtragem e ordenação por artistas, álbuns, títulos, data e arquivos de listas de reprodução (`.m3u`).
- **Aba "Sobre" com Créditos Transparentes:** Detalhes de versão, link para o código-fonte do port Android desenvolvido por **FelipePF** e créditos ao criador do projeto original para Linux Desktop, **MMarco94**.

---

### 🎯 Princípios do Projeto

- **100% Local e Offline:** Nenhuma conexão com a internet é estabelecida; seus arquivos permanecem estritamente no seu dispositivo.
- **Somente Leitura:** Sua coleção de músicas é acessada de forma não destrutiva, sem alterar tags ou arquivos de áudio originais.
- **Leveza Extrema:** Zero frameworks pesados ou telemetria; os próprios metadados das suas faixas são a fonte da verdade.

---

## ⚡ Otimizações e Desempenho

O projeto recebeu otimizações profundas de compilação, memória, CPU e GPU para extrair o máximo de desempenho e eficiência energética nos aparelhos Android modernos (mantendo compatibilidade desde o Android 8.0 / API 26):

- **APK Ultra-Enxuto (< 3,0 MB) com Otimização de Programa Inteiro (R8):** Otimização agressiva de bytecode (`minifyReleaseWithR8` + `shrinkReleaseRes` + `proguard-android-optimize`), achatamento de pacotes (`-repackageclasses ''`), remoção de classes e ícones não utilizados das bibliotecas (*Tree Shaking*), aplicando *inlining* de funções curtas e fusão de classes para que o executável caiba integralmente no cache L2/L3 do processador.
- **Processamento DSP Pré-calculado com Zero-Overhead:** No `SpatialAudioProcessor` e no `ParametricEqAudioProcessor`, coeficientes de filtros biquad RBJ, curvas e atrasos interaurais são pré-calculados sob demanda e mantidos em cache. O laço de áudio do ExoPlayer não realiza divisões nem trigonometria redundantes a cada buffer, utilizando multiplicação recíproca em instruções de ciclo único no processador ARM.
- **Escovação de Bits em Memória, I/O e Compose:**
  - Leitura de arquivos `.m3u` em fluxo direto via `useLines`, eliminando cópias intermediárias de listas de strings.
  - Conversão de digests SHA-256 via tabela estática e operações bitwise (`ushr 4` e `and 0x0F`), eliminando a criação de dezenas de objetos `Formatter` por música.
  - Cache de bitmaps arredondados no Widget para evitar alocações repetidas de 1 MB ao alternar play/pause.
  - Eliminação de recomposições e observadores fantasmas em listas de músicas longas (coletas de StateFlow e menus suspensos alocados sob demanda apenas quando ativados).
  - Remoção de dezenas de arquivos de metadados inúteis do APK (`.version`, `DebugProbesKt.bin`, `*.kotlin_builtins`), reduzindo o número de arquivos internos empacotados pela metade.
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
  - Cache binário persistente ultraleve de ~1,9 KB por faixa em armazenamento interno (`filesDir/waveform_cache/`). Músicas já analisadas são verificadas e ignoradas em 0,001 ms, eliminando qualquer reprocessamento em recarregamentos futuros e permitindo carregamento instantâneo (< 1 ms) no Player sem transições no meio da faixa.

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
- Espanhol (`es`)
- Alemão (`de`)
- Croata (`hr`)
- Francês (`fr`)
- Italiano (`it`)
- Russo (`ru`)

Para adicionar ou editar uma tradução, adicione um arquivo `strings.xml` na pasta correspondente dentro dos [recursos do app](src/main/res), como o arquivo em [Português Brasileiro](src/main/res/values-pt-rBR/strings.xml).

---

## 📄 Licenças e Créditos de Terceiros

- **Código-fonte do Tambo:** Licenciado sob a [GNU General Public License v3.0](LICENSE).
- **Família Tipográfica Inter:** Copyright (c) 2016 The Inter Project Authors (Rasmus Andersson). Distribuída e licenciada sob a [SIL Open Font License 1.1](LICENSE-INTER.txt).

---

## 💻 Projeto Original (Linux Desktop)

Este repositório é um projeto para Android baseado no projeto original [Tambourine Music Player](https://github.com/MMarco94/tambourine-music-player) desenvolvido por [MMarco94](https://github.com/MMarco94) para Linux Desktop. Caso procure a versão original de Desktop para Linux, ela está disponível no Flathub:

<a href='https://flathub.org/apps/io.github.mmarco94.tambourine'><img width='160' alt='Baixar no Flathub' src='https://dl.flathub.org/assets/badges/flathub-badge-en.png'/></a>
