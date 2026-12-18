<p align="center">
  <img src="assets/logo.png" alt="Semifusa" width="128" />
</p>

# Semifusa

_Cada nota, otimizada._

Um reprodutor de música local audiófilo, rápido e extremamente otimizado para **Android** (`.apk`) — focado em velocidade, precisão sonora e leveza abaixo de 3 MB.

### Download e Instalação no Android

Baixe o arquivo instalável **`.apk`** na aba [Releases](https://github.com/FelipePF/Semifusa-android-player/releases) (ou diretamente pelo arquivo [`semifusa-android.apk`](semifusa-android.apk) na raiz do repositório) e instale no seu dispositivo Android (compatível com Android 8.0 / API 26 ou superior).

<p align="center">
  <img src="screenshots/celular_dobravel_tela_aberta.jpg" alt="Semifusa em celular dobrável desdobrado (Biblioteca em grade + Player)" width="680" />
</p>

---

## 📱 Experiência Fluida em Smartphones e Celulares Dobráveis (Foldables)

Esta versão para Android foi projetada e otimizada tanto para **smartphones convencionais** quanto para **celulares dobráveis (Foldables)** e tablets:

- **Transição por Gestos de Arrasto Lateral (Swipe Horizontal Pager):** Nos modos smartphone e dobrado, deslize horizontalmente para transitar de forma contínua entre as 4 áreas principais: **Playlists ⇄ Biblioteca ⇄ Player ⇄ Fila**.
- **Barra Inferior Flutuante Translúcida com Expansão Fluida (`SemifusaBottomBar`):**
  - **Cápsula Flutuante Unificada:** Todos os botões inferiores (**Playlists**, **Biblioteca**, **Player**, **Fila** e **Configurações**, com indicador de cronômetro quando o Sleep Timer está ativo) ficam acomodados em uma barra flutuante translúcida com cantos arredondados e fundo desfocado na paleta da capa atual — ou adaptado automaticamente às cores do **Wallpaper Pessoal** quando esse tema está ativo (e preto puro com borda sutil no modo AMOLED).
  - **Mini-Player Expansível (Estilo Ilha Dinâmica):** Quando uma música está tocando e você navega pela Biblioteca, Playlists ou Fila, a própria cápsula flutuante se expande suavemente para cima com animação `spring` mantendo a mesma largura, revelando a capa do álbum, título com *marquee*, artista e controle de Play/Pause — retraindo fluidamente ao entrar na tela do Player.
- **Divisão Automática 50/50 (Tela Aberta / Foldable):** Ao abrir o dispositivo dobrável, a interface divide-se automaticamente em dois painéis simultâneos lado a lado (**Biblioteca/Fila** + **Player**), sem recarregar o app nem interromper o áudio.
- **Modo Flex / Tabletop em 4 Quadrantes (Dobrável Parcialmente Dobrado):** Reconhecimento universal de dobra parcial via **Jetpack WindowManager** (`FoldingFeature`) combinado ao sensor físico de ângulo da dobradiça (`Sensor.TYPE_HINGE_ANGLE`):
  - **Tela inteira parcialmente dobrada em paisagem (4 Quadrantes):** divide a interface exatamente na linha da dobradiça com **Capa do Álbum** (`ARGB_8888`) no quadrante superior esquerdo, **Letras Sincronizadas** com ajuste `±0.5s` no superior direito, **Lab de Áudio embutido** (com seletor persistente entre Espectrograma, Osciloscópio, Waveform Split, Goniômetro e Quad View) no inferior esquerdo e **Controles completos do Player** (waveform, specs Hi-Res, reprodução e volume adaptativo) no inferior direito.
  - **Painel Flex da Samsung ativo:** quando o sistema ocupa a metade inferior com os controles de mídia da Samsung, a metade superior exibe um layout limpo exclusivamente com a **Capa do Álbum à esquerda** e a **Letra Sincronizada à direita**.

---

## ✨ Funcionalidades

### 🎵 Biblioteca, Fila e Playlists
- **5 Modos de Visualização Persistentes na Biblioteca:** Menu seletor dedicado no cabeçalho da Biblioteca (ao lado da busca) com o modo salvo entre sessões:
  - **Lista agrupada:** visualização clássica organizada por artista e álbum.
  - **Músicas individuais:** todas as faixas misturadas entre álbuns (no estilo de playlists), com capa, artista, álbum, duração, menu de contexto completo e botão rápido **Aleatório**.
  - **Grade de álbuns:** grade adaptativa exibindo as capas e títulos dos álbuns decodificadas assincronamente na **resolução exata de pixels ocupados na tela** (`ARGB_8888`, `LruCache` adaptativo); tocar abre o álbum e **Voltar** retorna na mesma posição de rolagem.
  - **Artistas:** grade de cards circulares de artistas com contagem de álbuns e músicas; tocar entra no artista e **Voltar** retorna à grade.
  - **Pastas:** navegação pelas pastas reais do armazenamento com prévia de capa, contagem de faixas e botões diretos de Tocar/Aleatório dentro da pasta.
- **Fila Interativa com Reordenação Livre (Drag & Drop):** Toque e segure qualquer faixa na Fila para arrastá-la livremente sobre as demais com animações fluidas e soltar na nova posição desejada.
- **Área Dedicada e Gerenciamento Nativo de Playlists:** Crie e gerencie playlists persistidas em formato `.m3u` padrão, adicione músicas pelo menu de contexto e reproduza em 1 toque.
- **Filtros e Busca Instantânea sem Acentos:** Filtragem e ordenação por artistas, álbuns, títulos, data e playlists com busca normalizada insensível a acentos e maiúsculas.
- **Aba "Biblioteca" nas Configurações:** Controle a exibição do número da faixa, duração da faixa, busca automática de letras sincronizadas online, escaneamento do `MediaStore`, pastas personalizadas e abertura direta de arquivos de áudio.

### 🎤 Letras Sincronizadas Multi-Provedor, Vínculo por ID e "Letras em Foco"
- **Botão de Letras no Player:** Alterna suavemente (`Crossfade`) a área inferior do Player — substituindo o espectrograma de tempo, especificações e botões de reprodução pelas letras sincronizadas — até clicar novamente.
- **Sincronização em Tempo Real:** Destaca e centraliza automaticamente a linha atual conforme o tempo da faixa (busca binária `O(log N)` a 20 Hz), permitindo tocar em qualquer verso para pular para aquele instante.
- **Cadeia Automática Multi-Provedor (Gratuita e sem Chave de API):** Sempre priorizando letras sincronizadas, verifica primeiro tags embutidas e arquivos `.lrc` locais na pasta da música; se não houver, consulta automaticamente **LRCLIB** → **SimpMusic** → **NetEase** → **KuGou** e, como último recurso para texto simples, **Lyrics.ovh**, salvando o resultado em cache offline (`lyrics_cache/`).
- **Parser LRC Aprimorado:** Suporte preciso a milissegundos de 1, 2 ou 3 dígitos (`[mm:ss.xxx]`), múltiplos timestamps na mesma linha e filtragem de metadados extras.
- **Busca Manual em Paralelo, Vínculo por ID e Indicação da Fonte:** Pesquise manualmente em múltiplos provedores simultaneamente, vincule diretamente por **ID numérico da LRCLIB**, ajuste o offset em passos de **`-0.5s` / `+0.5s`** e veja de qual provedor a letra veio (exibido no modo padrão e na janela de busca).
- **Modo "Letras em Foco" (Configurações → Aparência):** Ao abrir as letras com esta opção ativada, a capa do álbum reduz suavemente para o canto superior direito (`64.dp`) ao lado das informações compactas da música, enquanto o texto da letra aumenta de tamanho e ocupa quase toda a tela de forma limpa.

### 🎨 Aparência, Temas, Wallpaper Pessoal e Reação da Capa
- **6 Temas Visuais:** **Automático**, **Claro**, **Escuro**, **Vinho** (*Burgundy*), **Preto AMOLED Puro** (`#000000` sem desfoque para máxima economia em telas OLED) e **Imagem Personalizada (Wallpaper Pessoal)** com controles ao vivo de **Desfoque (Blur)** e **Escurecer (0%–100%)** e adaptação automática da barra flutuante às cores da imagem escolhida.
- **Reação da Capa à Música (Configurações → Aparência):** Movimento orgânico local (efeito *Ken Burns* / respiração suave) combinado a um pulso nos graves em tempo real e um brilho radial sutil na cor dominante da capa — 100% offline, acelerado por GPU e sem depender de servidores externos.
- **Capas em Alta Nitidez (`ARGB_8888`):** Decodificação adaptativa à resolução real da tela (com margem `1.15×` para o zoom da reação à música) em 32-bit completo via GPU (`FilterQuality.Medium`), com opção de estilo **Padrão** (cartão centralizado) ou **Expandida (Full)**.
- **Tempo Total no Player (Configurações → Aparência):** Opção **Exibir tempo total no player** para alternar o contador direito entre tempo restante e duração total da faixa.
- **Tipografia com Fonte Inter:** Alterne instantaneamente entre a fonte padrão do sistema e a família tipográfica **Inter** (Rasmus Andersson), com *subset* otimizado para tamanho mínimo.

### 📊 Estatísticas de Audição (Tela Cheia)
- Acessível pelo menu principal (junto com Configurações, Lab de áudio e Sleep timer), em janela dedicada de tela cheia:
  - **4 Filtros de Período:** **Hoje**, **Semanal** (últimos 7 dias), **Mensal** (mês atual) e **Anual**.
  - **Métricas Principais:** Tempo total ouvido atualizado em tempo real, total de reproduções, faixas únicas e artistas únicos.
  - **Gráfico de Atividade Musical:** Distribuição visual do tempo ouvido por faixas de horário, dias da semana, dias do mês ou meses do ano.
  - **Destaques:** Sequência ativa de dias ouvindo (*streak*), média diária, horário de pico e período favorito do dia (Manhã, Tarde, Noite ou Madrugada).
  - **Rankings:** **Artistas mais ouvidos** (com barra proporcional), **Músicas mais ouvidas** (com quantidade exata de vezes e tempo) e **Álbuns mais ouvidos** em carrossel com capas.
  - Armazenamento 100% local em log compacto (`listening_stats.tsv`) com opção para limpar o histórico.

### 🎧 Áudio Audiófilo, DSP 64-bit, In-Ear & TWS
- **Indicador de Qualidade de Áudio por Cores:** Exibe profundidade de bits, taxa de amostragem e formato no Player (`⚪ Lossy`, `🔵 Lossless CD 16-bit`, `🟡 Hi-Res 24/32-bit ≥ 88.2 kHz`).
- **Pipeline DSP Unificado em 64 bits (`ParametricEqAudioProcessor`):**
  - Processa Equalizador Paramétrico, Áudio Espacial Binaural e Mixagem Mono em um único estágio flutuante de dupla precisão (`Double`, blocos de 512 frames) com limitador transparente de *true-overs* (-0.13 dBFS) e *TPDF dither*. Quando todos os efeitos estão desligados, opera em **pass-through bit-perfect**.
- **Equalizador Paramétrico de 8 Bandas (RBJ Biquad Direct Form II Transposed):**
  - Frequência logarítmica (20 Hz – 20 kHz), ganho (-15 a +15 dB em passos de 0.1 dB), fator Q (0.20 – 10.00), 5 tipos de filtro (**Peak**, **Low Shelf**, **High Shelf**, **Low Pass**, **High Pass**), pré-amplificador de headroom, gráfico interativo arrastável e 9 predefinições audiófilas (incluindo **Harman Target IEM**).
- **Aba "In-Ear e TWS":**
  - **Detecção Real de Dispositivo e Codec:** Identifica fones Bluetooth A2DP/LE, fones cabeados 3.5mm e DACs USB-C, mostrando modelo, codec real (**LDAC**, **aptX HD**, **aptX**, **AAC**, **LC3**, **SBC** ou **PCM Bit-Perfect**), taxa de amostragem, bits e selo **HI-RES AUDIO WIRELESS**.
  - **Áudio Espacial Binaural HRTF (Modelo Steam Audio / Valve KEMAR):** 3 modos (**Steam Audio HRTF ±30° ITD/ILD**, **Palco Amplo**, **Monitores de Estúdio / Crossfeed**) com controle de intensidade (20%–100%).
  - **Controles Personalizáveis do Fone e TWS:** Remapeie 1, 2 e 3 toques no botão Play/Pause e os comandos Avançar/Voltar (AVRCP de fones TWS) para 10 ações diferentes, incluindo **Tocar/Pausar**, **Próxima**, **Anterior**, **Recomeçar faixa (anterior nos primeiros 3s)**, **Avançar/Voltar 10s**, **Aleatório**, **Repetir**, **Silenciar** ou **Nenhuma ação**.
  - **Conexão e Desconexão de Fones:** Configure de forma independente para **Bluetooth / TWS** e **Cabeado / USB-C DAC** o que fazer ao desconectar (**Pausar**, **Pausar e voltar 5 segundos**, **Continuar tocando** ou **Continuar com volume reduzido para 30%**), o que fazer ao conectar (**Não fazer nada**, **Retomar se pausou ao desconectar** ou **Sempre retomar**), **Entrada suave (Fade-in)** ao retomar e **Volume seguro ao conectar (20%–100%)** para proteção auditiva em IEMs sensíveis.
- **Intervalo entre Faixas e Transição Gradual (Configurações → Áudio):**
  - **Intervalo entre faixas:** Pausa de silêncio configurável de **1s a 15s** entre músicas.
  - **Transição gradual:** Fade-out no fim da faixa e fade-in no início da próxima configurável de **1s a 5s**, utilizando curva exponencial perceptual de **60 dB** (-60 dB a 0 dB) em passos de 10 ms com interpolação monotônica de tempo.
- **Mixagem Mono / Estéreo:** Mixagem L+R limpa integrada ao pipeline de 64 bits.

### 🔬 Lab de Áudio, Sleep Timer e Widget
- **"Lab de áudio" — 4 Instrumentos em Tempo Real a 60 FPS:**
  - **Osciloscópio** estéreo com trigger de cruzamento por zero, **Espectrograma FFT Radix-2 (1024 pontos, 64 bandas log)** com rastreamento de pico, **Waveform Split** em 4 bandas (Butterworth 2ª ordem: Master, Low, Mid, High) e **Goniômetro Lissajous** com medidor de correlação de fase — disponíveis em **Quad View** ou tela cheia, com 0% de uso de CPU quando fechado.
- **Sleep Timer Aprimorado:**
  - Opções rápidas de **15, 30, 45 e 60 minutos** mais **barra deslizante manual de 5 a 120 minutos**, baseado em `SystemClock.elapsedRealtime()` com cronômetro regressivo em tempo real no menu e selo na barra inferior.
- **Widget Nativo Personalizável para a Tela Inicial:**
  - Prévia ao vivo nas configurações com **5 temas** (Translúcido, AMOLED, Escuro, Claro, Preto Fosco), **3 formatos de capa** (Arredondada, Circular, Quadrada), opção somente texto, selo de formato de áudio e controles configuráveis.
- **Espectrograma Real de Áudio (Waveform):**
  - Decodificação assíncrona via `MediaExtractor` + `MediaCodec` (240 bandas reais por canal) com pré-carregamento consciente do modo de economia de bateria (`WaveformPreloader`) e cache binário V2 em `uint16` (~980 bytes/faixa).
- **Atualizações Integradas (GitHub Releases):**
  - Verificação manual, semanal ou mensal em **Configurações → Sobre**, com download e instalação direta do APK e visualizador ampliado de notas de versão (exibindo também as novidades da versão atual quando já estiver atualizado).

---

### 🎯 Princípios do Projeto

- **Offline-first e Privacidade Total:** Sem contas, sem anúncios e sem telemetria. Seus arquivos e estatísticas ficam exclusivamente no seu dispositivo. A rede é usada apenas para a busca opcional de letras sincronizadas (LRCLIB, SimpMusic, NetEase, KuGou e Lyrics.ovh) e verificação opcional de atualizações no GitHub Releases — ambas desativáveis nas configurações.
- **Somente Leitura:** Sua coleção de músicas é acessada de forma não destrutiva, sem modificar tags ou arquivos originais.
- **Leveza Extrema:** Zero frameworks de rede/JSON pesados; o APK universal final mantém-se em torno de **~2,5 MB** (abaixo do teto de 3 MB).

---

## ⚡ Otimizações e Desempenho ("Escovação de Bits")

O projeto passa continuamente por auditorias de CPU, RAM, GPU, I/O e bytecode, mantendo compatibilidade total desde o **Android 8.0 (API 26)**:

- **Compilação AOT Automática (`ProfileInstaller` + Baseline Profile):** Perfil cirúrgico aplicado automaticamente em cada instalação ou atualização (incluindo sideload de APK), separando classes críticas de abertura (`HSPL` com DEX Layout Optimization) das telas secundárias (`HPL`) para reduzir *page faults* no cold start.
- **Cold & Hot Start Acelerados:** Decodificação paralela das capas do cache em `ARGB_8888` em todos os núcleos da CPU (buffer de 64 KB + scratch reutilizável), temas de capa (`colorScheme`), índice de busca e buffers/tabelas FFT do Lab de Áudio inicializados sob demanda, I/O de playlists/estatísticas e IPC de áudio/atualizações fora da Main Thread, e composição das abas adjacentes do `HorizontalPager` adiada para após o 1º frame.
- **APK Ultra-Enxuto (~2,5 MB) com R8 + Subset de Fontes:** `minifyReleaseWithR8`, `shrinkReleaseRes`, `localeFilters` restrito aos 8 idiomas suportados, regras ProGuard cirúrgicas para o Jaudiotagger, remoção de metadados desnecessários e *subsetting* da família Inter via `tools/subset-fonts.sh`.
- **Pipeline DSP Unificado em 64-bit:** Processamento em blocos de 512 frames com inversão de laço, transferência em bloco (*bulk copy*) inclusive no modo Mono, rampa suave de parâmetros, *denormal flush*, instruções nativas `FMA` (`FMADD`, Android 13+) no Equalizador e no Áudio Espacial, limitador de *true-overs* (-0.13 dBFS) fundido na saída, *TPDF dither* otimizado, arredondamento PCM16 *branchless* e zero alocações no thread de áudio.
- **GPU & Renderização a 60/120 Hz:** Fundo desfocado com textura pré-processada `48×48` (0 FBOs/shaders de blur por frame), fast-path direto para miniaturas de capa sem `BoxWithConstraints`/`FadeIn`, `Seeker` atualizado 100% na fase de desenho (**0 recomposições/s** durante a reprodução), `sideOffset` adiado para a fase de layout (0 recomposições por pixel de scroll na Biblioteca) e remoção de recortes (`clip`) redundantes em `SongRow` e `LyricsComposable`.
- **Detector de Graves Decimado para Reação da Capa:** Quando o Lab de áudio está fechado e apenas a *Reação da capa à música* está ativa, o filtro passa-baixas de 140 Hz roda decimado (~12 kHz efetivos — redução de **4× a 16×** em CPU) e o brilho radial usa `drawWithCache` com shader pré-alocado (**0 alocações por quadro** a 60/120 FPS).
- **Audio Lab Zero-Allocation:** Pool *triple-buffered* de `AudioLabSnapshot` com warmup de filtros pré-estabilizados, eliminando pausas de GC a 60 FPS.
- **WaveformCache V2 (`uint16`) & Índice em Memória:** Redução de ~49,5% no tamanho em disco (~980 bytes por faixa), laço inteiro otimizado no `WaveformExtractor`, consulta O(1) via índice em memória e pausa automática em modo de economia de bateria.
- **Letras com Busca Binária e Cache SHA-256 Bitwise:** Busca binária `O(log N)` a 20 Hz no `LyricsComposable`, hashing SHA-256 com tabela hexadecimal estática e operações *bitwise* (zero objetos `Formatter`), e cache negativo em memória para evitar chamadas repetidas ao sistema de arquivos.
- **Listas e Estatísticas Sem Alocações Redundantes:**
  - Eliminação de cópias `O(N)` na Fila (`SongQueueController` / `SongQueueUI`).
  - Chaves de itens memoizadas em `SongListUI` / `AlbumGridUI` e `derivedStateOf` por faixa em `SongRow` (recompondo apenas as 2 linhas alteradas ao trocar de música).
  - `ListeningStatsManager` com agregação em passo único, cache de resumos por `(período, versão, dia)` e resolução de capas em `O(1)` direto de `Library.songsByKey`.
- **Cache de Capas Adaptativo & Hardware Bitmaps (`ALLOCATOR_HARDWARE`):** Decodificação direta para a VRAM da GPU no Android 9+, quantização de 16 px no cache da grade (`screenCoverCache`) para maximizar acertos entre colunas e teto dinâmico de RAM (8 MB a 32 MB conforme o heap do aparelho).
- **Isolamento de Camadas e Recomposição de 1 Hz:** `SeekerTime` recompõe apenas 1 vez por segundo; `WaveformUI` roda isolada em `graphicsLayer()`; transições graduais de volume usam `exp()` direto sobre curva perceptual de 60 dB.

---

## 📸 Capturas de Tela

### Modo Smartphone (Tela Compacta)

| Player | Biblioteca (Grade de Álbuns) | Letras em Foco | Fila de Reprodução |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/player_tela_principal.jpg" alt="Player principal com capa expandida, waveform real, selo Hi-Res e barra flutuante" width="210" /> | <img src="screenshots/biblioteca_grade_albuns.jpg" alt="Biblioteca em grade de álbuns com mini-player expansível na barra inferior" width="210" /> | <img src="screenshots/letras_em_foco.jpg" alt="Letras sincronizadas em foco com capa reduzida no canto superior direito e ajuste de sincronia" width="210" /> | <img src="screenshots/fila_reproducao.jpg" alt="Fila de reprodução com reordenação por arraste e mini-player flutuante" width="210" /> |
| Capa expandida, espectrograma real, selo Hi-Res (`24-bit • 48 kHz • FLAC`), tempo total, botão **Letra** e barra flutuante | Grade persistente com capas na resolução nativa da tela e barra inferior expandida com mini-player | **Letras em foco** com capa reduzida no canto superior direito, destaque sincronizado e ajuste `±0.5s` | Reordenação livre por arraste (*drag & drop*) e mini-player flutuante translúcido |

### Modo Celular Dobrável (Tela Aberta 50/50)

<p align="center">
  <img src="screenshots/celular_dobravel_tela_aberta.jpg" alt="Divisão 50/50 em celular dobrável com Biblioteca em grade à esquerda e Player à direita" width="680" />
</p>

*Divisão automática lado a lado em dispositivos dobráveis e tablets: grade de álbuns à esquerda e Player completo à direita.*

### Modo Flex / Tabletop (Dobrável Parcialmente Dobrado — 4 Quadrantes)

<p align="center">
  <img src="screenshots/celular_dobravel_modo_flex.jpg" alt="Modo Flex 4 Quadrantes em celular dobrável parcialmente dobrado: capa e letras em cima, Lab de Áudio e controles do player embaixo" width="680" />
</p>

*Reconhecimento automático de dobra parcial em modo paisagem: capa do álbum e letras sincronizadas na metade superior; Lab de Áudio (Espectrograma, Osciloscópio, Waveform Split e Goniômetro) e controles completos do player na metade inferior.*

---

## Traduções

O aplicativo está traduzido para:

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
- **Família Tipográfica Inter:** Copyright (c) 2016 The Inter Project Authors (Rasmus Andersson). Distribuída e licenciada sob a [SIL Open Font License 1.1](LICENSE-INTER.txt).
- **Letras Sincronizadas Online:** Consultadas via APIs públicas/gratuitas [LRCLIB](https://lrclib.net), SimpMusic Lyrics, NetEase, KuGou e [Lyrics.ovh](https://lyrics.ovh).

---

## Atribuição de Código-Base (GPL v3.0)

O **Semifusa** é um projeto independente desenvolvido para Android por [FelipePF](https://github.com/FelipePF). Em conformidade com a licença aberta GNU GPL v3.0, registra-se que parte da base inicial de código-fonte publicada por [MMarco94](https://github.com/MMarco94) ([repositório de referência](https://github.com/MMarco94/tambourine-music-player)) foi utilizada como ponto de partida técnico para estruturas iniciais de leitura de biblioteca e cores adaptativas, evoluindo desde então de forma autônoma em arquitetura, motor de DSP 64-bit, interface e recursos exclusivos.
