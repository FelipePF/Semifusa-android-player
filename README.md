<p align="center">
  <img src="assets/logo.png" alt="Semifusa" width="128" />
</p>

# Semifusa

_Cada nota, otimizada._

Um reprodutor de música local audiófilo, rápido e extremamente otimizado para **Android** (`.apk`) — focado em velocidade, precisão sonora e leveza (~4,0 MB).

### Download e Instalação no Android

Baixe o arquivo instalável **`.apk`** na aba [Releases](https://github.com/FelipePF/Semifusa-android-player/releases) (ou diretamente pelo arquivo [`semifusa-android.apk`](semifusa-android.apk) na raiz do repositório) e instale no seu dispositivo Android (compatível com Android 8.0 / API 26 ou superior).

<p align="center">
  <img src="screenshots/celular_dobravel_tela_aberta.jpg" alt="Semifusa em celular dobrável desdobrado (Biblioteca em grade + Player)" width="680" />
</p>

---

## 📱 Experiência Fluida em Smartphones e Celulares Dobráveis (Foldables)

Esta versão para Android foi projetada e otimizada tanto para **smartphones convencionais** quanto para **celulares dobráveis (Foldables)** e tablets:

- **Modo Imersivo Nativo (Tela Cheia):** A barra de status do Android fica oculta nativamente para oferecer uma experiência limpa de ponta a ponta (basta deslizar de cima para baixo no topo quando quiser ver a hora ou notificações).
- **Transição por Gestos de Arrasto Lateral (Swipe Horizontal Pager):** Nos modos smartphone e dobrado, deslize horizontalmente para transitar de forma contínua entre as 4 áreas principais: **Home ⇄ Biblioteca ⇄ Player ⇄ Fila**.
- **Barra Inferior Flutuante Translúcida com Expansão Fluida (`SemifusaBottomBar`):**
  - **Cápsula Flutuante Unificada:** Todos os botões inferiores (**Home**, **Biblioteca**, **Player**, **Fila** e **Configurações**, com indicador de cronômetro quando o Sleep Timer está ativo) ficam acomodados em uma barra flutuante translúcida com cantos arredondados e fundo desfocado na paleta da capa atual — ou adaptado automaticamente às cores do **Wallpaper Pessoal** quando esse tema está ativo (preto puro no modo AMOLED e verde-pinheiro com borda dourada no tema Natal). Em aparelhos dobráveis desdobrados, a barra permanece fixa na base do Player mesmo sem música tocando.
  - **Mini-Player Expansível (Estilo Ilha Dinâmica):** Quando uma música está tocando e você navega pelo Home, Biblioteca ou Fila, a própria cápsula flutuante se expande suavemente para cima com animação `spring` mantendo a mesma largura, revelando a capa do álbum, título com *marquee*, artista e controle de Play/Pause — retraindo fluidamente ao entrar na tela do Player.
- **Divisão Automática 50/50 (Tela Aberta / Foldable):** Ao abrir o dispositivo dobrável, a interface divide-se automaticamente em dois painéis simultâneos lado a lado (**Home/Biblioteca/Fila** + **Player**), sem recarregar o app nem interromper o áudio.
- **Modo Flex / Tabletop em 4 Quadrantes (Dobrável Parcialmente Dobrado):** Reconhecimento universal de dobra parcial via **Jetpack WindowManager** (`FoldingFeature`) combinado ao sensor físico de ângulo da dobradiça (`Sensor.TYPE_HINGE_ANGLE`):
  - **Tela inteira parcialmente dobrada em paisagem (4 Quadrantes):** divide a interface exatamente na linha da dobradiça com **Capa do Álbum** (`ARGB_8888`) no quadrante superior esquerdo, **Letras Sincronizadas** com ajuste `±0.5s` no superior direito, **Lab de Áudio embutido** (com seletor persistente entre Espectrograma, Osciloscópio, Waveform Split, Goniômetro e Quad View) no inferior esquerdo e **Controles completos do Player** (barra de progresso, specs Hi-Res, reprodução e volume adaptativo) no inferior direito.
  - **Painel Flex da Samsung ativo:** quando o sistema ocupa a metade inferior com os controles de mídia da Samsung, a metade superior exibe um layout limpo exclusivamente com a **Capa do Álbum à esquerda** e a **Letra Sincronizada à direita**.

---

## ✨ Funcionalidades

### 🏠 Nova Tela Inicial (Home)
- **Abertura Direta no Home:** Tela inicial padrão em *cold boot*, reunindo sua música e descobertas em um único lugar.
- **Saudação Estilo Terminal:** O cumprimento dinâmico do horário (*Bom dia*, *Boa tarde*, *Boa noite*, *Boa madrugada*) é digitado e apagado letra por letra com cursor piscante (`_`), alternando continuamente com o seu nome personalizado.
- **Mais de 150 Frases Diárias Inspiradoras:** Curadoria de citações autênticas de grandes nomes do áudio, música, livros, games e tecnologia, renovadas automaticamente todo dia e alternando entre os temas.
- **Ações Rápidas e Descoberta:** Atalhos de **Sleep Timer** e **Configurações** no topo, botões **Aleatório**, **Surpresa** e **Playlists**, card **Seu ritmo este mês** (atalho direto para estatísticas), **Tocados recentemente**, **Álbuns mais ouvidos**, **Redescobrir** e **Suas playlists**.

### 🎵 Biblioteca Física, Fila e Playlists Instantâneas
- **5 Modos de Visualização Persistentes na Biblioteca + Playlists:** Seletor dedicado no cabeçalho (com atalho rápido de **Playlists** ao lado da ordenação por faixa):
  - **Lista agrupada**, **Músicas individuais**, **Grade de álbuns** (decodificada na resolução exata da tela em `ARGB_8888`), **Artistas** e **Pastas**.
- **Efeito de Capa Física e Voo Fluido (Android 8+):** Capas com brilho ambiente colorido, sombra direcional em 3 camadas, espessura de luva de vinil, selo técnico abaixo do título (`Artista • Ano` + badge `FLAC`/`ALAC`/`WAV`/`MP3`/`OPUS`) e animação suave em GPU da capa voando ao abrir e voltar do álbum (mantendo a posição de rolagem).
- **Cabeçalho Retrátil e Rolagem de Ponta a Ponta:** Ao rolar para baixo, a barra superior recolhe 1:1 com o dedo para dar ainda mais espaço às capas (que passam por trás da barra inferior flutuante), reaparecendo imediatamente ao rolar para cima.
- **Destaque do Álbum em Reprodução:** Opções em **Configurações → Aparência** para destacar o álbum tocando com título colorido + barrinhas animadas e um **disco de vinil girando** atrás da capa física.
- **Especificações e Tags ao Pressionar e Segurar a Capa:** Pressione e segure qualquer capa de álbum para abrir uma janela completa com formato, bits/kHz, bitrate, canais, tamanho em disco, resolução da capa, tags/metadados, proporção de letras embutidas e botões rápidos de **Reproduzir** e **Aleatório**.
- **Fila Interativa (Drag & Drop) e Playlists `.m3u` Instantâneas:** Reordenação livre por arraste em $O(1)$, edição completa de playlists (renomear, escolher capa personalizada entre as músicas da playlist salva no `#SEMIFUSA-COVER:`, remover faixas e botão Aleatório) e gravação assíncrona.
- **Notas e Descrições de Álbuns com Cache Offline:** Ao abrir um álbum, consulta automaticamente **MusicBrainz**, **Wikidata**, **Wikipédia**, **TheAudioDB** e **Deezer/iTunes** para exibir avaliação e descrição em um cartão semi-transparente (ativável/desativável em **Configurações → Biblioteca** e no **Tour**).
- **Navegação Rápida pelo Player:** Toque no título da música no Player para ir diretamente ao álbum na Biblioteca.
- **Backup e Restauração (`.json`):** Dentro de **Configurações → Biblioteca**, exporte e importe todas as configurações do app junto com o histórico completo de estatísticas de audição (com opção de substituir ou mesclar sem duplicatas).

### 📺 Transmissão Wi-Fi Local (Chromecast TV & Google Home)
- **Streaming Direto Sem Perdas na Rede Local:** Toque no ícone de **Cast** no topo da Biblioteca (ao lado de Playlists) para descobrir e conectar a dispositivos **Chromecast**, **Google TV** e **Google Home / Nest Audio** via servidor HTTP local embarcado (com suporte a `Range`/seek e zero nuvem intermediária).
- **Player 100% Sincronizado:** Ao conectar, o áudio do celular pausa automaticamente e todos os controles do Semifusa (Play/Pause, seek, Próxima/Anterior, troca de faixa, mini-player e **botões físicos de volume**) controlam o dispositivo Cast em tempo real.
- **Interface Própria para Chromecast TV (60 FPS em GPU):** Tela widescreen dedicada exibindo **capa em alta resolução (até 1080×1080)** com fundo ambiente pré-desfocado leve, selo de codec/formato (`FLAC • Lossless Wi-Fi`), barra de progresso suave e **letras sincronizadas em fonte grande** (começando no topo e travando no centro conforme a música avança, inclusive buscando letras online automaticamente e enviando ao vivo para a TV), com transições suaves de capa (quando muda de álbum) e de letras ao trocar de faixa.

### 🎤 Letras Sincronizadas Multi-Provedor, Vínculo por ID e "Letras em Foco"
- **Botões de Letra e Lab de Áudio no Player:** Bolhas dedicadas lado a lado dentro do Player (a bolha do Lab de Áudio se oculta automaticamente quando **Letras em Foco** está ativo).
- **Sincronização em Tempo Real:** Destaque e centralização automática (`O(log N)` a 20 Hz), com toque em qualquer verso para pular para aquele instante.
- **Cadeia Automática Multi-Provedor (Gratuita e sem Chave de API):** Verifica primeiro tags embutidas e arquivos `.lrc` locais; depois consulta automaticamente **LRCLIB** → **SimpMusic** → **NetEase** → **KuGou** e **Lyrics.ovh**, salvando em cache offline (`lyrics_cache/`).
- **Busca Manual em Paralelo, Vínculo por ID e Offset `±0.5s`:** Pesquise em múltiplos provedores simultaneamente, vincule por ID da LRCLIB e ajuste a sincronia em tempo real.
- **Modo "Letras em Foco":** Reduz a capa suavemente para o canto superior direito (`64.dp`) enquanto a letra aumenta de tamanho e ocupa quase toda a tela.

### 🎨 Aparência, Blur Giratório, Fontes e Assistente de Boas-Vindas (Tour)
- **7 Temas Visuais + Alto Contraste no Modo Claro:** **Automático**, **Claro** (revisado em alto contraste WCAG AA+), **Escuro**, **Vinho**, **Preto AMOLED Puro**, **Natal** (fundo festivo animado em GPU com neve a 30 FPS) e **Imagem Personalizada (Wallpaper Pessoal)** com controles ao vivo de **Blur** e **Escurecer**.
- **Fundo com Blur Temático Giratório (Estilo Vinil):** Textura pré-borrada `48×48` girando muito lentamente em GPU (1 volta a cada 72s, 0 recomposições/frame), com leve escurecimento adicional no modo escuro para máxima legibilidade.
- **Reação da Capa à Música:** Respiração suave + pulso nos graves em tempo real + brilho radial na cor da capa via GPU (100% offline).
- **Tipografia Open-Source e Escala Global:** Alterne entre **Space Grotesk** (padrão), **Inter**, **Silkscreen** (estilo pixel retrô) ou a fonte do sistema — com escala de tamanho aplicada em tempo real inclusive em Configurações, Lab de Áudio, Estatísticas e Tour.
- **Assistente de Primeira Abertura e Tour Interativo (8 Passos):** Configure ao vivo **Idioma**, **Tema/Fonte/Estilo de Capa**, **Modo da Biblioteca**, **Letras e Barra de Progresso**, **Áudio Espacial/Pop-up**, **Seu Nome e Perfil AutoEq do seu Fone** e faça um tour rápido (acessível novamente em **Configurações → Sobre**).
- **Configurações Condensadas:** Cartões alinhados ao visual do Home com seletores expansíveis inline (abrem e recolhem no próprio local sem abrir janelas extras).

### 🎧 Áudio Audiófilo, DSP 64-bit, AutoEq Online, Dolby Atmos & In-Ear/TWS
- **Especificações, Codec e Áudio Espacial ao Vivo no Player:** Exibe profundidade de bits, taxa de amostragem e formato (`⚪ Lossy`, `🔵 Lossless`, `🟡 Hi-Res`), o codec ativo (**PCM Direto (bit-perfect)**, **LDAC**, **aptX HD**, **Analógico** — ou o **nome do perfil AutoEq do fone** quando ativo) e o motor espacial ativo (**Dolby Atmos** ou **Steam Audio**).
- **6 Estilos de Barra de Progresso (Configurações → Áudio):** **Espectrograma**, **Onda Fluida**, **Barras de Estúdio**, **Minimalista Luminosa**, **Fita Magnética** e **Pontos Rítmicos** (com prévia ao vivo e 0 recomposições/s durante a reprodução).
- **Equalizador Paramétrico 64-bit com Busca Online no AutoEq e Vínculo Automático por Fone:**
  - Filtros RBJ Biquad Direct Form II Transposed (até 12 bandas, 20 Hz – 20 kHz, ±15 dB, Q 0.20–10.00, 5 tipos de filtro, preamp, limitador de *true-overs* -0.13 dBFS e *TPDF dither*).
  - **Catálogo Online AutoEq (+5.000 fones):** pesquise fones Bluetooth/TWS, Over-ear e IEMs diretamente dentro do Equalizador Paramétrico, baixe localmente quantos perfis quiser e remova quando desejar.
  - **Vínculo Automático por Dispositivo:** cada fone Bluetooth (via endereço MAC), DAC USB-C ou fone P2 memoriza seu próprio perfil AutoEq. Troque de fone e o equalizador acompanha automaticamente; ao desconectar (ou conectar um fone sem perfil), volta para **Flat** e restaura ao reconectar.
- **Dolby Atmos (Pass-Through & Detecção ao Vivo) + Steam Audio HRTF:**
  - Detecta em tempo real suporte e status do **Dolby Atmos** / Spatializer do sistema (com bloqueio anti-colisão dos modos internos quando o Dolby Atmos está ligado) ou aplica **Steam Audio HRTF** (3 modos binaurais KEMAR com controle de intensidade).
- **Bolha Flutuante ao Conectar Fones & Controles In-Ear/TWS:**
  - Bolha inteligente no topo ao conectar fones exibindo nome, tipo de conexão, selo **HI-RES**, codec, taxa/bits e **bateria Bluetooth** (total, E/D e estojo).
  - Remapeamento de botões do fone/TWS (10 ações), ações independentes ao conectar/desconectar para Bluetooth e USB/P2, **Fade-in** ao retomar e **Volume seguro (20%–100%)** para IEMs sensíveis.
- **Intervalo entre Faixas (1s–15s), Transição Gradual 60 dB (1s–5s) e Mixagem Mono.**

### 🔬 Lab de Áudio, Estatísticas, Widgets Niagara-Ready e Pop-ups
- **Lab de Áudio a 60 FPS (Zero-Allocation):** **Osciloscópio**, **Espectrograma FFT 1024-pt**, **Waveform Split 4 bandas** e **Goniômetro Lissajous** em Quad View ou tela cheia, acessível direto da bolha no Player.
- **Estatísticas de Audição em Tela Cheia:** Filtros **Hoje**, **Semanal**, **Mensal** e **Anual**, gráfico de atividade, *streak*, horário de pico e rankings de artistas, músicas e álbuns (100% local em `listening_stats.tsv`).
- **Widgets Otimizados para Niagara Launcher & Tema 100% Transparente:**
  - **Widget do Player** (6 temas incluindo **100% Transparente**, 3 formatos de capa, modo só texto e selo de codec) e novo **Widget "Frase do Dia"** (`4x1`) sincronizado com a frase diária do Home (no tema transparente, mantém apenas a barra vertical lateral e o texto sombreado sobre o wallpaper).
- **Pop-up Flutuante de Troca de Música (Estilo Linux Desktop):** Em **Configurações → Widgets e pop-ups**, exibe um cartão limpo e personalizável (opacidade, duração, cantos, posição Topo/Base e cor da capa) ao mudar de faixa em segundo plano.
- **Atualizações Integradas com Notas em Markdown Formatado:** Verificação manual, semanal ou mensal no GitHub Releases com renderização rica de títulos, listas, negrito e código.

---

### 🎯 Princípios do Projeto

- **Offline-first e Privacidade Total:** Sem contas, sem anúncios e sem telemetria. A rede é usada apenas quando solicitada para letras sincronizadas, busca de perfis AutoEq e verificação opcional de atualizações no GitHub Releases.
- **Somente Leitura:** Sua coleção de músicas é acessada de forma não destrutiva, sem modificar tags ou arquivos originais.
- **Leveza Extrema:** Zero frameworks de rede/JSON pesados; o APK universal final mantém-se em torno de **~4,0 MB**.

---

## ⚡ Otimizações e Desempenho ("Escovação de Bits")

O projeto passa continuamente por auditorias de CPU, RAM, GPU, I/O e bytecode, mantendo compatibilidade total desde o **Android 8.0 (API 26)**:

- **Compilação AOT Automática (`ProfileInstaller` + Baseline Profile):** Perfil cirúrgico aplicado automaticamente em cada instalação ou atualização para reduzir *page faults* no cold start.
- **Pipeline DSP Unificado em 64-bit:** Blocos de 512 frames com inversão de laço, *denormal flush*, instruções nativas `FMA` (Android 13+), limitador de *true-overs* (-0.13 dBFS), *TPDF dither* e zero alocações no thread de áudio.
- **GPU & Renderização a 60/120 Hz:** Blur de fundo com textura pré-processada `48×48` girando em `graphicsLayer` (0 FBOs/shaders de blur, 0 recomposições/frame), sombra física de capa via `drawWithCache`, `Seeker` e barras de progresso atualizados 100% na fase de desenho (**0 recomposições/s**) e tema de Natal com gradientes pré-renderizados e neve a 30 FPS.
- **Audio Lab Zero-Allocation & WaveformCache V2 (`uint16`):** Pool *triple-buffered* a 60 FPS e cache binário compacto (~980 bytes/faixa).
- **Playlists $O(1)$ & Cache de Capas Adaptativo:** Edição instantânea de playlists sem reescaneamento da biblioteca, hardware bitmaps (`ALLOCATOR_HARDWARE`) no Android 9+, busca/ordenação em `Dispatchers.Default` com debounce e preferências reativas sem coroutines extras por leitura.

---

## 📸 Capturas de Tela

### Modo Smartphone (Tela Compacta)

| Home | Player | Biblioteca | Letras em Foco | Fila |
| :---: | :---: | :---: | :---: | :---: |
| <img src="screenshots/home_tela_inicial.jpg" alt="Tela inicial Home do Semifusa com saudação estilo terminal, frase diária e descoberta" width="175" /> | <img src="screenshots/player_tela_principal.jpg" alt="Player principal do Semifusa com capa, barra de progresso, selo Hi-Res, codec e bolha do Lab de Áudio" width="175" /> | <img src="screenshots/biblioteca_grade_albuns.jpg" alt="Biblioteca em grade de álbuns com efeito de capa física, selo técnico e mini-player flutuante" width="175" /> | <img src="screenshots/letras_em_foco.jpg" alt="Letras sincronizadas em foco com capa reduzida no canto superior direito e ajuste de sincronia" width="175" /> | <img src="screenshots/fila_reproducao.jpg" alt="Fila de reprodução com reordenação por arraste e mini-player flutuante" width="175" /> |
| Saudação estilo terminal, frase diária, atalhos rápidos e descoberta | Barra de progresso, specs Hi-Res, codec/AutoEq, áudio espacial e bolhas de Letra & Lab | Efeito de capa física, selo técnico (`FLAC`), cabeçalho retrátil e atalho de Playlists | **Letras em foco** com capa reduzida no canto superior direito e ajuste `±0.5s` | Reordenação livre por arraste (*drag & drop*) e mini-player flutuante |

### Modo Celular Dobrável (Tela Aberta 50/50)

<p align="center">
  <img src="screenshots/celular_dobravel_tela_aberta.jpg" alt="Divisão 50/50 em celular dobrável com Biblioteca em grade à esquerda e Player à direita" width="680" />
</p>

*Divisão automática lado a lado em dispositivos dobráveis e tablets: Biblioteca à esquerda e Player completo à direita.*

### Modo Flex / Tabletop (Dobrável Parcialmente Dobrado — 4 Quadrantes)

<p align="center">
  <img src="screenshots/celular_dobravel_modo_flex.jpg" alt="Modo Flex 4 Quadrantes em celular dobrável parcialmente dobrado: capa e letras em cima, Lab de Áudio e controles do player embaixo" width="680" />
</p>

*Reconhecimento automático de dobra parcial em modo paisagem: capa do álbum e letras sincronizadas na metade superior; Lab de Áudio e controles completos do player na metade inferior.*

---

## Traduções

O aplicativo está traduzido 100% em 8 idiomas:

- Português Brasileiro (`pt-rBR`)
- Inglês (`en`)
- Espanhol (`es`)
- Alemão (`de`)
- Croata (`hr`)
- Francês (`fr`)
- Italiano (`it`)
- Russo (`ru`)

Para adicionar ou editar uma tradução, edite o arquivo `strings.xml` na pasta correspondente dentro dos [recursos do app](src/main/res), como o arquivo em [Português Brasileiro](src/main/res/values-pt-rBR/strings.xml).

---

## ☕ Apoie o Projeto

Se o **Semifusa** faz diferença na sua rotina musical e você quiser apoiar o desenvolvimento independente e futuras atualizações, considere pagar um café no Ko-fi:

- **Ko-fi:** [https://ko-fi.com/felipelodbrock](https://ko-fi.com/felipelodbrock)

---

## Licenças e Créditos de Terceiros

- **Código-fonte do Semifusa:** Licenciado sob a [GNU General Public License v3.0](LICENSE).
- **Tipografias Open-Source (SIL OFL 1.1):** **Space Grotesk** (Florian Karsten), **Inter** (Rasmus Andersson — [LICENSE-INTER.txt](LICENSE-INTER.txt)) e **Silkscreen** (Jason Kottke).
- **Perfis de Equalização Paramétrica:** Catálogo open-source [AutoEq](https://github.com/jaakkopasanen/AutoEq) (Jaakko Pasanen, licença MIT).
- **Letras Sincronizadas Online:** Consultadas via APIs públicas/gratuitas [LRCLIB](https://lrclib.net), SimpMusic Lyrics, NetEase, KuGou e [Lyrics.ovh](https://lyrics.ovh).

---

## Atribuição de Código-Base (GPL v3.0)

O **Semifusa** é um projeto independente desenvolvido para Android por [FelipePF](https://github.com/FelipePF). Em conformidade com a licença aberta GNU GPL v3.0, registra-se que parte da base inicial de código-fonte publicada por [MMarco94](https://github.com/MMarco94) ([repositório de referência](https://github.com/MMarco94/tambourine-music-player)) foi utilizada como ponto de partida técnico para estruturas iniciais de leitura de biblioteca e cores adaptativas, evoluindo desde então de forma autônoma em arquitetura, motor de DSP 64-bit, interface e recursos exclusivos.
