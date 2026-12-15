# 📝 Changelog

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

### [0.14-alpha] — Pré-release (2026-12-14 • `versionCode 13`)

#### Adicionado & Melhorado
- **🎙️ Novo Motor Recomendado STT (`Parakeet TDT 0.6B v3` + Hotwords, `ParakeetEngine.kt`):**
  - Arquitetura *FastConformer-TDT* INT8 (~640 MB) via `sherpa-onnx` (**~40% mais rápida e ~29% mais assertiva** em fala real PT-BR), com injeção nativa das *Palavras Personalizadas* direto no decodificador (`modified_beam_search` + `bpe.vocab`). *Whisper Small/Turbo permanecem como alternativa.*
- **🧠 Novos Modelos Recomendados de Contexto (`Gemma 4 E2B` & `Gemma 4 E4B`):**
  - Suporte às variantes móveis `Gemma 4 E2B` (~1,9 GB, 8 GB+ RAM — **~30% mais rápido e ~23% mais assertivo**) e `Gemma 4 E4B` (~2,8 GB, 12 GB+ RAM) via `tasks-genai:0.10.35`, mantendo `Qwen 2.5 (0.5B/1.5B)` como alternativa leve.
- **✍️ Prompt "Estilo Wispr" + Limpeza Determinística (`TextRefinerEngine.kt`):**
  - Autocorreções faladas (*"terça, não, quarta"*), formatação de valores/horas/datas (`R$ 6.000`, `15h`, `12/11`), listas faladas, blindagem anti-execução de pedidos ditados e comandos de voz em 0 ms (*"nova linha"*, *"novo parágrafo"*, *"ponto final"*, *"ponto de interrogação"*).
- **🎧 Microfone Anti-Atraso Bluetooth & Histórico Local (`DictationHistoryStore.kt`):**
  - Opção para fixar `AudioDeviceInfo.TYPE_BUILTIN_MIC` em `PcmAudioRecorder.kt` + histórico local opcional (até 20 ditados com áudio PCM16 em `filesDir`, favoritos ★ e **Re-transcrever com outro modelo**).
- **🧪 +7 Testes Unitários (`38` testes totais no CI):** novos testes em `TextRefinerEngineTest` e `ParakeetAndHistoryTest`.

### [0.13-alpha] — Pré-release (2026-12-05 • `versionCode 12`)

#### Adicionado
- **🔊 Leitor de Tela 100% Offline (Opcional • `org.canarinho.voice.reader`) — Zero Acessibilidade:**
  - **Chave opcional na aba Modelos (`switch_screen_reader`, padrão desativado):** permite ligar ou desligar a leitura de tela quando quiser; o gesto de segurar/arrastar a pílula até o alvo **`✕`** na base da tela para fechar funciona sempre.
  - **Segurar a pílula (~0,7 s, quando ativado) → Selecionar Área ou Tela Inteira (`RegionSelectActivity` + `CropSelectionView`):** captura em RAM volátil via `MediaProjection` (nunca grava print em disco e respeita `FLAG_SECURE` de apps bancários), extrai texto **100% offline** via ML Kit Text Recognition bundled (`ScreenOcrEngine`) e lê em voz alta com o TTS offline (`OfflineTtsReader`, PT-BR / EN / ES).
  - **Mini-Player Flutuante com `🔄 Auto`, `+ Próx. tela` e `🗣️ Voz` (`ScreenReaderService`):** sessão `MediaProjection` persistente durante a leitura (1 única aprovação por sessão no Android 14+ com `MediaProjectionConfig.createConfigForDefaultDisplay()`), drenagem contínua do `ImageReader` em `HandlerThread` (capturas sempre novas), **reflow natural de parágrafos OCR** (`reflowOcrParagraphs`), seleção automática da melhor voz offline (`com.google.android.tts` + botão **`🗣️ Voz`**), Play/Pausar, velocidade (`1.0x–2.0x`), Copiar, **`+ Próx. tela`** direto (sem reabrir a tela de recorte) e **`🔄 Auto: ON`** (detecta automaticamente quando você rola a página para baixo e adiciona os novos parágrafos à fila com deduplicação `ScreenTextMerger`).
  - **Integração global (`ReadAloudReceiverActivity`):** aparece no menu de seleção de texto do Android (`PROCESS_TEXT` → *"Ouvir no Canarinho"*) e no menu **Compartilhar** (`ACTION_SEND` para textos e imagens/prints longos com rolagem, fatiados automaticamente no OCR para máxima nitidez).
- **🧪 +8 Testes Unitários (`ScreenTextMergerTest` — total de 31 testes no CI):** valida deduplicação exata e tolerante a ruído de OCR após rolagem, cabeçalhos fixos, junção de fatias de prints longos, reflow natural de parágrafos/hifenizações, fatiamento TTS e detecção visual de mudança de rolagem.

### [0.12-alpha] — Pré-release (2026-12-01 • `versionCode 9`)

#### Adicionado
- **⚡ Aceleração por Machine Learning Adaptativo Local (`org.canarinho.voice.ml`):**
  - **Banco SQLite local (`canarinho_adaptive_ml.db`):** armazena exclusivamente padrões de correção, vocabulário frequente e perfis numéricos de desempenho (nunca áudio), isolado do backup em nuvem.
  - **Fast-Path de Correções Aprendidas (`< 2 ms`):** evita acionar o LLM local Qwen 2.5 em frases/padrões já aprendidos ou falas limpas com vocabulário conhecido, economizando tipicamente **1,5 s a 5 s** por ditado (selo `TURBO+ML` / `SMALL+ML`).
  - **Otimizador de Threads por Multi-Armed Bandit (UCB1):** aprende automaticamente a quantidade de threads CPU mais rápida para o chip ARM *big.LITTLE* do dispositivo com base no RTF real observado.
  - **Compressão de Pausas Longas (`WhisperEngine.compressLongSilences`):** encurta silêncios mortos (`> 1,0 s`) durante a fala para `0,35 s`, reduzindo a carga do Whisper sem cortar palavras.
  - **Controle de Tamanho + Priorização LFU com Decaimento Temporal:** chave **Liga/Desliga**, limite máximo configurável (**2 MB, 5 MB, 10 MB, 25 MB, 50 MB**), poda automática das entradas menos usadas/mais antigas + `VACUUM`, preservando sempre o que o usuário mais utiliza.
  - **Exportar / Importar Criptografado por Senha (`.canarinhodb`):** criptografia autenticada **AES-256-GCM + PBKDF2-HMAC-SHA256 (100.000 iterações)** via Storage Access Framework (zero permissão de armazenamento), nos 3 idiomas (`PT-BR`, `EN`, `ES`).
- **🧪 Suíte de 23 Testes Unitários e Integrados + CI Automatizado:**
  - `AdaptiveCryptoTest` (7 testes unitários de criptografia AES-256-GCM / PBKDF2).
  - `AdaptiveScoringTest` (4 testes unitários de LFU+decay, UCB1 Bandit, fast-path e extração fonética).
  - `TextRefinerEngineTest` (4 testes unitários de trava de fidelidade, limpeza leve e prompts PT/EN/ES/AUTO).
  - `WhisperAudioPipelineTest` (4 testes unitários de chunking > 26s, compressão de silêncio e deduplicação).
  - `AdaptiveLearningIntegrationTest` (4 testes integrados com Robolectric + SQLite real + poda LFU + backup/restore criptografado).
  - Workflow `.github/workflows/android-ci.yml` atualizado para executar `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` em todo push/PR.

### [0.11-alpha] — Pré-release (2026-12-01 • `versionCode 8`)

#### Adicionado
- **Suporte nativo Multi-idioma (`PT-BR`, `EN`, `ES`):**
  - Localização completa de todas as 4 abas, pílula flutuante, chip de transcrição, bloco de Configurações Rápidas e teclado de voz (`values`, `values-en`, `values-es`).
  - Seletor obrigatório de idioma no **1º uso** + botão de troca rápida (`🌐 PT`/`EN`/`ES`) na tela inicial e na aba **Modelos**, com `AppCompatDelegate.setApplicationLocales` e `locales_config.xml`.
  - **Corretor IA (`TextRefinerEngine`) multilíngue:** prompt determinístico adaptado a `pt`, `en`, `es` e `auto`.
- **Proteção de Dados Móveis (Confirmação 2x + Fila de Espera por Wi-Fi):**
  - Detecção via `ConnectivityManager` (`ACCESS_NETWORK_STATE`) antes de baixar modelos Whisper ou Qwen.
  - Exige **2 confirmações explícitas** em dados móveis/rede tarifada e oferece **Aguardar Wi-Fi**, agendando downloads com disparo automático assim que um Wi-Fi ilimitado conecta (com banner de status e cancelamento).
- **Endurecimento de Segurança Android & Padrões GitHub (*DevSecOps*):**
  - `android:allowBackup="false"`, `data_extraction_rules.xml`, `backup_rules.xml` e `network_security_config.xml` (HTTPS-only, `cleartextTrafficPermitted="false"`).
  - `ContextCompat.RECEIVER_NOT_EXPORTED`, `importantForAutofill="no"`, validação HTTP `200..299`, limpeza automática de `.tmp` e `lintDebug` com **0 erros**.
  - **GitHub Security Overview 100% ativo:** `SECURITY.md` bilíngue, Private Vulnerability Reporting, Dependabot Alerts/Updates (`.github/dependabot.yml`), **CodeQL** SAST (`.github/workflows/codeql.yml`, 0 alertas) e Secret Scanning.
  - **Governança e CI:** `.github/workflows/android-ci.yml` (build + lint + guardrails automáticos de *Privacy by Design*), `CODE_OF_CONDUCT.md`, `.editorconfig`, formulários YAML de Issue + `config.yml` e PR template bilíngue.
- **Identificador de pacote padrão open-source (`org.canarinho.voice`):** desvinculado de qualquer nome pessoal, seguindo a convenção de mercado de projetos abertos Android.
- **Interface em 4 abas (`Início`, `Modelos`, `Dúvidas`, `Sobre`):** manifesto *Privacy by Design*, história de um inconformado, FAQ + suporte via GitHub Issues e canais abertos de contribuição.
- **Botão Flutuante Sob Demanda (`FloatingPillService` + `CanarinhoTileService`)**, **início após boot com atraso de 1 min (`BootReceiver`)**, **fluxo Copiar + Enviar**, **falas longas sem corte (1 min, 5 min+)**, **espectro real 60 FPS**, **anel de progresso `0%` → `100%`**, **Corretor Contextual Qwen 2.5 + trava de fidelidade**, **Modo Híbrido (`Small` + `Turbo`)** e **Teclado de Voz opcional (`CanarinhoInputMethodService`)**.

#### Removido
- `FlowAccessibilityService` e permissão `BIND_ACCESSIBILITY_SERVICE` (compatibilidade total com bancos, carteiras financeiras/cripto, ferramentas corporativas de trabalho e qualquer app pessoal).
- `MANAGE_EXTERNAL_STORAGE` e `READ_EXTERNAL_STORAGE` (modelos migrados para `context.getExternalFilesDir("models")`).

---

## 🇺🇸 English

### [0.14-alpha] — Pre-release (2026-12-14 • `versionCode 13`)

#### Added & Improved
- **🎙️ New Recommended STT Engine (`Parakeet TDT 0.6B v3` + Hotwords, `ParakeetEngine.kt`):**
  - FastConformer-TDT INT8 (~640 MB) via `sherpa-onnx` (**~40% faster & ~29% fewer errors** on real speech), feeding Personal Vocabulary hotwords directly into `modified_beam_search` + `bpe.vocab`. *Whisper Small/Turbo remain available as fallback.*
- **🧠 New Recommended Contextual Refiners (`Gemma 4 E2B` & `Gemma 4 E4B`):**
  - Added `Gemma 4 E2B` (~1.9 GB, 8 GB+ RAM — **~30% faster & ~23% more accurate**) and `Gemma 4 E4B` (~2.8 GB, 12 GB+ RAM) via `tasks-genai:0.10.35`, keeping `Qwen 2.5 (0.5B/1.5B)` as lightweight fallback.
- **✍️ Smart Self-Correction Prompt & 0 ms Deterministic Cleanup (`TextRefinerEngine.kt`):**
  - Handles spoken self-corrections, currency/time/dates, spoken lists, anti-command-execution guardrails, and zero-latency voice commands (*"new line"*, *"new paragraph"*, *"period"*).
- **🎧 Anti-Bluetooth Lag Mic & Local Audio History (`DictationHistoryStore.kt`):**
  - Toggle to prefer built-in microphone (`TYPE_BUILTIN_MIC`) + optional private history (up to 20 dictations with PCM16 audio in `filesDir`, ★ favorites, and 1-tap **Re-transcribe**).
- **🧪 +7 Unit Tests (`38` total automated tests in CI):** added coverage in `TextRefinerEngineTest` and `ParakeetAndHistoryTest`.

### [0.13-alpha] — Pre-release (2026-12-05 • `versionCode 12`)

#### Added
- **🔊 100% Offline Screen Reader (Optional • `org.canarinho.voice.reader`) — Zero Accessibility:**
  - **Opt-in toggle in Models tab (`switch_screen_reader`, OFF by default):** enable or disable screen reading anytime while keeping hold/drag-to-bottom-`✕` pill dismiss always available.
  - **Hold Pill (~0.7s, when enabled) → Select Area or Full Screen (`RegionSelectActivity` + `CropSelectionView`):** captures volatile RAM-only frames via `MediaProjection` (never saved to disk, respects banking `FLAG_SECURE`), runs bundled **100% offline OCR** (`ScreenOcrEngine`), and reads aloud via native offline Android TTS (`OfflineTtsReader`, PT-BR / EN / ES).
  - **Floating Mini-Player with `🔄 Auto`, `+ Next screen`, & `🗣️ Voice` (`ScreenReaderService`):** persistent `MediaProjection` session while reading (`MediaProjectionConfig.createConfigForDefaultDisplay()` on Android 14+ — approve once per session), continuous background `ImageReader` draining (always live frames), **OCR paragraph reflow** (`reflowOcrParagraphs`), automatic high-quality offline voice selection (`com.google.android.tts` + 1-tap voice switcher), Play/Pause, speed (`1.0x–2.0x`), Copy, direct **`+ Next screen`** capture (no repeat crop popup), and **`🔄 Auto: ON`** scroll-follow mode (automatically detects when you scroll down and appends new paragraphs with `ScreenTextMerger` deduplication).
  - **System-Wide Share & Text Menu (`ReadAloudReceiverActivity`):** registers `PROCESS_TEXT` (*"Read with Canarinho"*) and `ACTION_SEND` (`text/plain` and `image/*` including tall native scrolling screenshots sliced automatically for crisp OCR).
- **🧪 +8 Unit Tests (`ScreenTextMergerTest` — 31 total automated tests in CI):** verifies exact/fuzzy scroll overlap deduplication, sticky headers, multi-slice scrolling screenshot merging, OCR paragraph reflow/de-hyphenation, TTS sentence chunking, and visual scroll-change detection.

### [0.12-alpha] — Pre-release (2026-12-01 • `versionCode 9`)

#### Added
- **⚡ On-Device Adaptive Machine Learning Acceleration (`org.canarinho.voice.ml`):**
  - **Local SQLite database (`canarinho_adaptive_ml.db`):** stores only compact correction patterns, frequent personal vocabulary, and numeric performance profiles (never audio), excluded from cloud backups.
  - **Learned Correction Fast-Path (`< 2 ms`):** bypasses the heavy Qwen 2.5 LLM pass on recurring learned phrases or clean high-vocabulary speech, typically saving **1.5s–5s** per utterance (`TURBO+ML` / `SMALL+ML` badge).
  - **UCB1 Multi-Armed Bandit CPU Thread Optimizer:** automatically discovers and locks onto the fastest thread count for the device's ARM *big.LITTLE* topology using observed RTF.
  - **Long-Pause Silence Compression (`WhisperEngine.compressLongSilences`):** trims dead mid-utterance pauses (`> 1.0s`) down to `0.35s` to accelerate Whisper without clipping words.
  - **Bounded Storage + LFU Time-Decay Pruning:** master **ON/OFF toggle**, configurable **Max DB Size** (**2 MB, 5 MB, 10 MB, 25 MB, 50 MB**), and automatic eviction of stale/rare entries + `VACUUM` while keeping frequent patterns prioritized.
  - **Password-Encrypted Export & Import (`.canarinhodb`):** authenticated **AES-256-GCM + PBKDF2-HMAC-SHA256 (100,000 iterations)** via Storage Access Framework (zero storage permissions), fully localized (`PT-BR`, `EN`, `ES`).
- **🧪 23 Automated Unit & Integration Tests + CI Execution:**
  - `AdaptiveCryptoTest`, `AdaptiveScoringTest`, `TextRefinerEngineTest`, `WhisperAudioPipelineTest`, and Robolectric SQLite `AdaptiveLearningIntegrationTest`.
  - `.github/workflows/android-ci.yml` updated to run `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` on every push and PR.

### [0.11-alpha] — Pre-release (2026-12-01 • `versionCode 8`)

#### Added
- **Native Multi-Language Support (`PT-BR`, `EN`, `ES`):**
  - Full localization across all 4 tabs, floating pill, transcript chip, Quick Settings tile, and voice IME (`values`, `values-en`, `values-es`).
  - First-launch language selector + always-accessible switcher (`🌐 PT`/`EN`/`ES`) in the Home header and Models screen, powered by `AppCompatDelegate.setApplicationLocales` and `locales_config.xml`.
  - **Multilingual AI Refiner (`TextRefinerEngine`):** adapts deterministic Qwen 2.5 prompts for `pt`, `en`, `es`, and `auto`.
- **Mobile Data Guard (2x Confirmation + Automatic Wait-for-Wi-Fi Queue):**
  - Detects cellular/metered networks via `ConnectivityManager` (`ACCESS_NETWORK_STATE`) before every Whisper or Qwen download.
  - Requires **2 explicit confirmations** on mobile data and provides **Wait for Wi-Fi**, persisting queued downloads and auto-starting them once unmetered Wi-Fi connects (with a status banner and cancel option).
- **Android Security Hardening & GitHub Best Practices (*DevSecOps*):**
  - `android:allowBackup="false"`, `data_extraction_rules.xml`, `backup_rules.xml`, and HTTPS-only `network_security_config.xml` (`cleartextTrafficPermitted="false"`).
  - `ContextCompat.RECEIVER_NOT_EXPORTED`, `importantForAutofill="no"`, HTTP `200..299` validation, `.tmp` cleanup on failure, and **0 errors** in `lintDebug`.
  - **GitHub Security Overview 100% enabled:** bilingual `SECURITY.md`, Private Vulnerability Reporting, Dependabot Alerts/Updates (`.github/dependabot.yml`), **CodeQL** SAST (`.github/workflows/codeql.yml`, 0 alerts), and Secret Scanning.
  - **Governance & CI:** `.github/workflows/android-ci.yml` (build + lint + automated *Privacy by Design* manifest guardrails), `CODE_OF_CONDUCT.md`, `.editorconfig`, structured YAML Issue Forms + `config.yml`, and bilingual PR template.
- **Open-source standard package ID (`org.canarinho.voice`)**, **4-Tab Material 3 UI (`Home`, `Models`, `Help`, `About`)**, **On-Demand Floating Pill + 1-Minute Boot Auto-Start**, **Copy + Send Workflow**, **Unlimited-Length Speech (1 min, 5 min+)**, **Real 60 FPS Goertzel Spectrum**, **Live `0%` → `100%` Progress Ring**, **On-Device Qwen 2.5 Contextual Refiner + Faithfulness Guard**, **Hybrid Auto Mode (`Small` + `Turbo`)**, and optional **Voice Keyboard IME**.

#### Removed
- `FlowAccessibilityService` and `BIND_ACCESSIBILITY_SERVICE` (full compatibility with banking apps, financial/crypto wallets, enterprise work/collaboration suites, and personal apps).
- `MANAGE_EXTERNAL_STORAGE` and `READ_EXTERNAL_STORAGE` (models migrated to app-scoped `context.getExternalFilesDir("models")`).
