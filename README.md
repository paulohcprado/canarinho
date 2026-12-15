# 🐤 Canarinho — Ditado por Voz 100% Offline com *Privacy by Design* / 100% Offline Voice-to-Text Built with *Privacy by Design*

[![Android CI](https://github.com/paulohcprado/canarinho/actions/workflows/android-ci.yml/badge.svg)](https://github.com/paulohcprado/canarinho/actions/workflows/android-ci.yml)
[![CodeQL](https://github.com/paulohcprado/canarinho/actions/workflows/codeql.yml/badge.svg)](https://github.com/paulohcprado/canarinho/actions/workflows/codeql.yml)
[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64)-3DDC84?logo=android&logoColor=white)](https://github.com/paulohcprado/canarinho)
[![Languages](https://img.shields.io/badge/Languages-PT%20%7C%20EN%20%7C%20ES-2196F3)](https://github.com/paulohcprado/canarinho)
[![Privacy by Design](https://img.shields.io/badge/Culture-Privacy%20by%20Design-00C853)](./PRIVACY.md)
[![Security Policy](https://img.shields.io/badge/Security-SECURITY.md-1E88E5)](./SECURITY.md)
[![Pre-release](https://img.shields.io/badge/Pre--release-v0.14--alpha-FFD600)](https://github.com/paulohcprado/canarinho/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](./LICENSE)

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english) | [🔒 Privacy by Design](./PRIVACY.md) | [🛡️ Segurança / Security](./SECURITY.md) | [📖 Wiki](https://github.com/paulohcprado/canarinho/wiki) | [🤝 Contribuir / Contribute](./CONTRIBUTING.md) | [📜 Código de Conduta](./CODE_OF_CONDUCT.md) | [📝 Changelog](./CHANGELOG.md)

---

## 🇧🇷 Português

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

**Canarinho** (`org.canarinho.voice`) é um aplicativo de produtividade e ditado por voz **100% local, offline, multilíngue (PT-BR, EN, ES), gratuito e de código aberto** para Android, projetado desde a sua fundação sob os pilares de **Privacy by Design**. Utiliza modelos abertos **Parakeet TDT 0.6B v3 (Recomendado)** e **Whisper (INT8)** via **Sherpa-ONNX**, além de **Corretor Contextual Offline (`Gemma 4 E2B/E4B` Recomendado ou `Qwen 2.5` via MediaPipe LiteRT)** rodando integralmente no seu aparelho.

> **Status atual: `v0.14-alpha` (Pré-lançamento / Alpha)**

### 🔒 Nossa Cultura e Vanguarda: *Privacy by Design*

**Privacy by Design** (*“privacidade desde a concepção”*), conceito criado na década de 1990 por **Ann Cavoukian** e base da **LGPD** (Brasil) e do **GDPR** (Europa), consiste em incorporar a proteção de dados e a privacidade desde o início de qualquer sistema — e não como ajuste posterior.

No Canarinho, os **7 princípios fundamentais** estão aplicados diretamente na arquitetura e validados automaticamente por CI (veja o manifesto completo em [PRIVACY.md](./PRIVACY.md)):

1. **Proativo e não reativo:** removemos `AccessibilityService`, acesso amplo ao armazenamento e backup em nuvem (`allowBackup="false"`) antes de expor o usuário a riscos ou bloqueios em bancos, aplicativos bancários, carteiras digitais/criptomoedas, sistemas de segurança, ferramentas corporativas de trabalho (e-mail e colaboração) e qualquer sistema pessoal.
2. **Privacidade como padrão (*Privacy by Default*):** tudo funciona 100% offline desde o primeiro uso, sem conta, sem login e sem telemetria.
3. **Privacidade incorporada ao design:** toda a inferência de voz e contexto é local, com modelos isolados em `context.getExternalFilesDir("models")`, tráfego estritamente **HTTPS** (`network_security_config.xml`) e receptores internos não exportados (`RECEIVER_NOT_EXPORTED`).
4. **Funcionalidade total (soma positiva):** alto desempenho em ditado, suporte a **Português, Inglês e Espanhol**, falas longas sem corte e espectro real a 60 FPS **junto** com segurança máxima.
5. **Segurança de ponta a ponta:** áudio mantido apenas em memória RAM durante a captura e descartado logo após a transcrição; regras explícitas de bloqueio de backup e extração (`data_extraction_rules.xml`, `backup_rules.xml`).
6. **Visibilidade e transparência:** código aberto sob Licença MIT, varredura estática contínua (**CodeQL**), **Dependabot**, **Secret Scanning**, **Private Vulnerability Reporting** e guardrails de privacidade automatizados no GitHub Actions.
7. **Respeito pela privacidade do usuário:** você controla idioma, microfone, botão flutuante, modelos, início no boot, IA contextual e nunca consome dados móveis por acidente (aviso em **2 confirmações** + opção **Aguardar Wi-Fi**).

### 💚 A História e por que sempre será Gratuito e Código Aberto

O Canarinho nasceu da inquietação de **um inconformado** com uma dor real: ter que pagar mensalmente por ferramentas que rastreiam você o tempo todo, escutam sua voz continuamente, enriquecem bases de dados externas com seus dados e ainda encerram o seu acesso assim que a assinatura não é renovada.

**A Inteligência Artificial não é a vilã — o que importa é *como* ela é usada.** O próprio Canarinho utiliza IA moderna e aberta, porém rodando **100% no seu aparelho**, a serviço exclusivamente do usuário e sem alimentar bases comerciais de terceiros.

Inspirado pela cultura do **software aberto**, do **Linux** e pela **[Licença MIT](./LICENSE)**, o Canarinho sempre será gratuito e aberto por 4 motivos:
1. **Privacidade exige auditoria pública:** qualquer pessoa pode ler, verificar e compilar o código.
2. **Fim do modelo de pagar para ter seus dados explorados:** sem mensalidades recorrentes, sem rastreadores e sem bloqueio de acesso.
3. **IA a favor das pessoas:** alto desempenho local sem abrir mão da soberania sobre seus próprios dados.
4. **Comunidade aberta:** qualquer pessoa pode usar, traduzir, melhorar e contribuir pelos nossos canais no GitHub ([Issues](https://github.com/paulohcprado/canarinho/issues), [Pull Requests](https://github.com/paulohcprado/canarinho/pulls), [CONTRIBUTING.md](./CONTRIBUTING.md) e [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md)).

### ✨ Principais Funcionalidades (`v0.14-alpha`)

- **🎙️ Stack de Voz & Contexto de Alta Performance (`v0.14-alpha`):**
  - **★ Recomendado (STT): `Parakeet TDT 0.6B v3` (~640 MB) com *Hotwords*:** arquitetura *FastConformer-TDT* via Sherpa-ONNX, **~40% mais rápida e ~29% mais assertiva** em fala real PT-BR, injetando seu vocabulário personalizado direto no decodificador (`modified_beam_search` + `bpe.vocab`). *(Whisper Small/Turbo seguem disponíveis como alternativa caso necessário.)*
  - **★ Recomendado (Corretor IA): `Gemma 4 E2B` (~1,9 GB, 8 GB+ RAM) e `Gemma 4 E4B` (~2,8 GB, 12 GB+ RAM):** **~30% mais rápidos e ~23% mais assertivos** no contexto que gerações anteriores (`Qwen 2.5 0.5B/1.5B` segue como fallback leve).
  - **Prompt "Estilo Wispr" & Limpeza Determinística (0 ms):** suporta autocorreções faladas (*"terça, não, quarta"*), formatação automática de moeda/horários/datas (`R$ 6.000`, `15h`, `12/11`), listas faladas, comandos de pontuação (*"nova linha"*, *"novo parágrafo"*, *"ponto final"*) e blindagem anti-execução de comandos ditados.
  - **Microfone Anti-Atraso Bluetooth & Histórico Local com Re-transcrição:** opção para forçar o microfone embutido do celular (`TYPE_BUILTIN_MIC`, evitando o atraso de 1–2 s do Bluetooth) e histórico privado opcional (até 20 ditados com áudio PCM16 em `filesDir`, favoritos ★ e botão para re-transcrever com outro modelo).

- **🔊 Leitor de Tela 100% Offline (Opcional • OCR + Voz Natural + Auto-Rolagem Assistida) — *Zero Acessibilidade* (`v0.13-alpha`):**
  - **Ativação opcional na aba Modelos:** vem desligado por padrão para você escolher se quer ativar. Com ele desligado, segurar ou arrastar a pílula até o botão **`✕`** embaixo continua fechando a pílula normalmente; com ele ativado, segurar a pílula parada (~0,7 s) abre o leitor enquanto arrastar até o **`✕`** continua fechando.
  - **1 única aprovação por sessão + Captura sempre atualizada:** mantém o `VirtualDisplay` ativo durante a leitura com drenagem contínua do `ImageReader` em segundo plano (nunca trava em tela antiga), respeitando `FLAG_SECURE` de apps bancários e encerrando imediatamente ao fechar `✕`.
  - **Mini-Player Flutuante com `🔄 Auto`, `+ Próx. tela` e `🗣️ Voz`:** **reflow natural de parágrafos OCR** (`reflowOcrParagraphs`), seleção automática da melhor voz offline (`com.google.android.tts` + botão **`🗣️ Voz`**), **Play/Pausar**, **velocidade (`1.0x–2.0x`)**, **Copiar**, **`+ Próx. tela`** direto (sem reabrir o recorte) e modo **`🔄 Auto: ON`** que detecta automaticamente quando você rola a tela para baixo e adiciona os novos parágrafos à fila (com deduplicação `ScreenTextMerger`, sem `AccessibilityService`).
  - **Menu de Seleção de Texto (`Ouvir no Canarinho`) & Compartilhar Prints Longos:** aparece direto no menu `PROCESS_TEXT` e no **Compartilhar** (`text/plain` e `image/*`), fatiando automaticamente *scrolling screenshots* compridos no OCR sem pedir compartilhamento de tela.
- **⚡ Aceleração por Machine Learning Adaptativo Local (`v0.12-alpha`):**
  - **Atalho rápido de correções aprendidas (`< 2 ms`):** banco SQLite local (`canarinho_adaptive_ml.db`) armazena padrões de correção, substituições fonéticas e vocabulário pessoal frequente, evitando acionar o LLM Qwen 2.5 em falas conhecidas/limpas (economia típica de **1,5 s a 5 s** por ditado).
  - **Otimização automática de threads (Multi-Armed Bandit / UCB1):** descobre e fixa a quantidade de threads CPU mais rápida para a topologia ARM *big.LITTLE* do seu aparelho com base no RTF real observado.
  - **Compressão inteligente de pausas longas:** encurta silêncios mortos (`> 1 s`) no meio de gravações longas para acelerar o Whisper sem cortar sílabas.
  - **Controle de crescimento + Priorização LFU com Decaimento Temporal:** botão **Liga/Desliga**, limite máximo configurável (**2 MB, 5 MB, 10 MB, 25 MB ou 50 MB**), poda automática + `VACUUM` preservando sempre o que você mais usa.
  - **Exportação e Importação Criptografada por Senha (`.canarinhodb`):** proteção **AES-256-GCM + PBKDF2-HMAC-SHA256 (100.000 iterações)** via Storage Access Framework (**zero permissão de armazenamento**).
- **🧪 Testes Unitários e Integrados Automatizados (38 testes no CI):**
  - **Testes Unitários:** criptografia AES-256-GCM (`AdaptiveCryptoTest`), scoring LFU + UCB1 Bandit + fast-path (`AdaptiveScoringTest`), trava matemática de fidelidade, autocorreção falada, comandos de voz, Gemma 4 e prompts PT/EN/ES (`TextRefinerEngineTest`), `ParakeetEngine` hotwords e histórico local com retranscrição (`ParakeetAndHistoryTest`), chunking e compressão de silêncio (`WhisperAudioPipelineTest`) e deduplicação de rolagem / fatiamento TTS (`ScreenTextMergerTest`).
  - **Testes Integrados (Robolectric + SQLite real):** ciclo completo de aprendizado até fast-path, poda sob limite máximo preservando itens mais usados, chave liga/desliga e ciclo completo exportar → apagar → importar com senha válida/inválida (`AdaptiveLearningIntegrationTest`).
- **Multi-idioma nativo (`🇧🇷 Português`, `🇺🇸 English`, `🇪🇸 Español`):**
  - Seletor de idioma logo no **primeiro uso**, alinhando interface e idioma inicial de ditado.
  - Botão de troca rápida de idioma (`🌐 PT`/`EN`/`ES`) sempre acessível no cabeçalho da tela inicial e na aba **Modelos**, integrado à API AndroidX Per-App Language (`locales_config.xml`).
  - **Corretor IA local multilíngue:** adapta o prompt determinístico do Qwen 2.5 ao idioma ativo (`pt`, `en`, `es` ou `auto`).
- **Proteção contra Consumo de Dados Móveis (Confirmação 2x + Fila Wi-Fi):**
  - Ao baixar modelos (Whisper Small/Turbo ou Qwen 2.5), detecta se você está em **dados móveis ou rede tarifada**.
  - Exibe **2 etapas explícitas de confirmação** informando o tamanho do download e destaca a opção recomendada **Aguardar Wi-Fi**, que agenda o download para iniciar automaticamente assim que um Wi-Fi ilimitado conectar (com banner de status e botão de cancelamento).
- **Interface em 4 Telas (`Início`, `Modelos`, `Dúvidas`, `Sobre`):** painel inicial com manifesto *Privacy by Design*, configuração de modelos/IA, FAQ + suporte direto para [GitHub Issues](https://github.com/paulohcprado/canarinho/issues) e tela **Sobre** com história e canais de contribuição.
- **Zero Acessibilidade e Compatível com Apps Sensíveis:** sem `BIND_ACCESSIBILITY_SERVICE`, sem `MANAGE_EXTERNAL_STORAGE` e assinado com certificado próprio de release (`v2`/`v3`) — seguro para aplicativos bancários, movimentação financeira, carteiras de criptomoedas, ferramentas corporativas (e-mail, comunicação e colaboração no trabalho) e qualquer app particular.
- **Botão Flutuante Sob Demanda + Início no Boot (`BootReceiver`):** usa apenas `SYSTEM_ALERT_WINDOW` sem interferir no teclado padrão; oculte segurando por ~1 s ou pelo bloco **Pílula Canarinho** nas Configurações Rápidas; reabre automaticamente **1 minuto (60 s)** após reiniciar o celular (opcional).
- **Fluxo Copiar + Enviar:** copia automaticamente para a área de transferência, salva em **Última Transcrição** e exibe um chip flutuante rápido com **Copiar** e **Enviar**.
- **Falas Longas Sem Corte (1 min, 5 min+):** gravação em blocos primitivos (`ShortArray`) e divisão inteligente em pausas naturais de até 26 s (contornando o limite de 30 s do Whisper), com `max_tokens_per_second = 24`.
- **Espectro de Voz Real a 60 FPS & Anel de Progresso (`0%` → `100%`):** 7 bandas Goertzel da voz humana com *noise gate* adaptativo + progresso em porcentagem ao vivo.
- **Corretor Contextual Offline (`Qwen 2.5` + Trava de Fidelidade):** modelos **0.5B (~521 MB)** ou **1.5B (~1.5 GB)** via MediaPipe em sessão determinística (`topK = 1`, `temperature = 0.05`) com trava matemática de fidelidade + campo de **Contexto / Termos Pessoais**.
- **Modelos Whisper INT8 + Modo Híbrido (`Small` + `Turbo`)** e **Teclado de Voz Opcional (`CanarinhoInputMethodService`)**.

### 🛡️ Segurança, Governança e Boas Práticas de Mercado

| Camada | Padrão Aplicado | Detalhes |
|---|---|---|
| **Segurança Android** | `network_security_config.xml` | `cleartextTrafficPermitted="false"` — tráfego 100% HTTPS obrigatório |
| **Proteção contra Backup** | `allowBackup="false"` + `data_extraction_rules.xml` + `backup_rules.xml` | Impede envio de preferências/transcrições para nuvem ou transferência automática |
| **Isolamento de Componentes** | `ContextCompat.RECEIVER_NOT_EXPORTED` + `importantForAutofill="no"` | Broadcasts internos privados e campo de contexto pessoal isolado de autofill |
| **Análise Estática (SAST)** | GitHub **CodeQL** (`.github/workflows/codeql.yml`) | Análise semanal e a cada push/PR em `java-kotlin` com 0 alertas |
| **CI & Guardrails de Privacidade** | GitHub Actions **Android CI** (`.github/workflows/android-ci.yml`) | Compila `assembleDebug`, exige `lintDebug` sem erros e bloqueia permissões proibidas |
| **Dependências & Segredos** | **Dependabot** + **Secret Scanning** | Alertas e atualizações semanais para `gradle` e `github-actions` |
| **Divulgação Responsável** | [SECURITY.md](./SECURITY.md) + **Private Vulnerability Reporting** | Canal privado oficial na aba Security do GitHub |
| **Governança Open-Source** | [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md), [CONTRIBUTING.md](./CONTRIBUTING.md), YAML Issue Forms, PR Template, `.editorconfig` | Padrão de comunidades abertas de alta confiabilidade |

### 📲 Instalação (`v0.13-alpha`)

1. Baixe **`Canarinho-v0.13-alpha-arm64.apk`** na aba **[Releases](https://github.com/paulohcprado/canarinho/releases)**.
2. Instale no seu aparelho Android (`arm64-v8a`, Android 8.0+).
3. Escolha seu idioma (**Português**, **English** ou **Español**) na tela de boas-vindas.
4. Na aba **Modelos**, conceda apenas **Microfone** e **Sobreposição**, baixe o **Whisper Turbo INT8** (com proteção automática de Wi-Fi/dados móveis), ajuste se desejar o **Aprendizado Adaptativo Local (ML)** e ative o **Botão Flutuante** na aba **Início**.

### 🛠️ Compilação e Testes a partir do Código-Fonte

**Pré-requisitos:** JDK 17+ e Android SDK (`compileSdk 35`, `minSdk 26`). O projeto já inclui o **Gradle Wrapper (`./gradlew`)** oficial na raiz.

```bash
git clone https://github.com/paulohcprado/canarinho.git
cd canarinho
# Executa os 23 testes unitários e integrados + Android Lint + APK debug
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

### 📂 Mapa do Código-Fonte (Auditoria Rápida)

Todo o código do **Canarinho** é aberto em Kotlin na branch `main`:

- **Interface & Ciclo de Vida:** [`app/src/main/java/org/canarinho/voice/MainActivity.kt`](./app/src/main/java/org/canarinho/voice/MainActivity.kt) e layouts XML em [`app/src/main/res/layout/`](./app/src/main/res/layout/)
- **Motores de IA Offline:** [`ParakeetEngine.kt`](./app/src/main/java/org/canarinho/voice/ai/ParakeetEngine.kt), [`WhisperEngine.kt`](./app/src/main/java/org/canarinho/voice/ai/WhisperEngine.kt), [`TextRefinerEngine.kt`](./app/src/main/java/org/canarinho/voice/ai/TextRefinerEngine.kt), [`CanarinhoEngineManager.kt`](./app/src/main/java/org/canarinho/voice/ai/CanarinhoEngineManager.kt)
- **ML Adaptativo Local & Criptografia:** [`AdaptiveAccelerator.kt`](./app/src/main/java/org/canarinho/voice/ml/AdaptiveAccelerator.kt), [`AdaptiveLearningDb.kt`](./app/src/main/java/org/canarinho/voice/ml/AdaptiveLearningDb.kt), [`AdaptiveScoring.kt`](./app/src/main/java/org/canarinho/voice/ml/AdaptiveScoring.kt), [`AdaptiveCrypto.kt`](./app/src/main/java/org/canarinho/voice/ml/AdaptiveCrypto.kt)
- **Serviços & Áudio:** [`FloatingPillService.kt`](./app/src/main/java/org/canarinho/voice/service/FloatingPillService.kt), [`CanarinhoInputMethodService.kt`](./app/src/main/java/org/canarinho/voice/service/CanarinhoInputMethodService.kt), [`CanarinhoTileService.kt`](./app/src/main/java/org/canarinho/voice/service/CanarinhoTileService.kt), [`BootReceiver.kt`](./app/src/main/java/org/canarinho/voice/service/BootReceiver.kt), [`PcmAudioRecorder.kt`](./app/src/main/java/org/canarinho/voice/audio/PcmAudioRecorder.kt)
- **Segurança & Configuração Android:** [`AndroidManifest.xml`](./app/src/main/AndroidManifest.xml), [`network_security_config.xml`](./app/src/main/res/xml/network_security_config.xml), [`data_extraction_rules.xml`](./app/src/main/res/xml/data_extraction_rules.xml)
- **Leitor de Tela Offline (OCR + TTS):** [`app/src/main/java/org/canarinho/voice/reader/`](./app/src/main/java/org/canarinho/voice/reader/) (`ScreenReaderService.kt`, `ScreenOcrEngine.kt`, `ScreenTextMerger.kt`, `OfflineTtsReader.kt`, `RegionSelectActivity.kt`, `ReadAloudReceiverActivity.kt`)
- **Testes Unitários & Integrados (38 testes):** [`app/src/test/java/org/canarinho/voice/`](./app/src/test/java/org/canarinho/voice/)
- **Bibliotecas Nativas (`jniLibs`):** os binários `arm64-v8a` em [`app/src/main/jniLibs/arm64-v8a/`](./app/src/main/jniLibs/arm64-v8a/) são compilações oficiais dos projetos open-source [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache-2.0) e [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT).

---

## 🇺🇸 English

> **“No high-performance application should ever come above security. That is our culture and our vanguard.”**

**Canarinho** (`org.canarinho.voice`) is a **100% local, offline, multilingual (PT-BR, EN, ES), free, and open-source** voice-to-text productivity app for Android, engineered from day one around **Privacy by Design**. It runs open **Parakeet TDT 0.6B v3 (Recommended)** and **Whisper (INT8)** models via **Sherpa-ONNX**, plus an optional on-device **Contextual AI Refiner (`Gemma 4 E2B/E4B` Recommended or `Qwen 2.5` via MediaPipe LiteRT)** completely on your phone.

> **Current status: `v0.14-alpha` (Pre-release / Alpha)**

### 🔒 Our Culture & Vanguard: *Privacy by Design*

**Privacy by Design** — coined in the 1990s by **Ann Cavoukian** and the foundation of modern data protection frameworks such as **LGPD** (Brazil) and **GDPR** (Europe) — embeds data protection into the core architecture of a system from inception rather than bolting it on afterward.

All **7 foundational principles** are enforced in Canarinho's architecture and verified automatically in CI (full manifesto in [PRIVACY.md](./PRIVACY.md)):

1. **Proactive not reactive:** `AccessibilityService`, broad external storage permissions, and Android cloud backup (`allowBackup="false"`) are completely removed, preventing screen-reading risks and restrictions on banking apps, financial/crypto wallets, security-sensitive apps, corporate work & collaboration tools (email, enterprise messaging), and personal apps.
2. **Privacy as the default (*Privacy by Default*):** 100% offline out of the box — no account, no login, no telemetry.
3. **Privacy embedded into design:** all speech and contextual AI inference runs natively on-device, with models isolated in `context.getExternalFilesDir("models")`, strict **HTTPS-only** networking (`network_security_config.xml`), and non-exported internal receivers (`RECEIVER_NOT_EXPORTED`).
4. **Full functionality (positive-sum):** high-accuracy dictation in **Portuguese, English, and Spanish**, unlimited-length recording, and a real 60 FPS audio spectrum **without** sacrificing security.
5. **End-to-end security:** PCM audio lives strictly in volatile RAM during capture and is discarded immediately after transcription; explicit cloud-backup and device-transfer exclusion rules (`data_extraction_rules.xml`, `backup_rules.xml`).
6. **Visibility and transparency:** 100% open-source under the MIT License, continuously verified with **CodeQL**, **Dependabot**, **Secret Scanning**, **Private Vulnerability Reporting**, and automated CI privacy guardrails.
7. **Respect for user privacy:** you retain full control over language, microphone, floating pill, models, boot auto-start, optional AI refiner, and mobile data usage (**2-step mobile-data confirmation** + **Wait for Wi-Fi** queue).

### 💚 Our Story & Why Canarinho Will Always Be Free and Open Source

Canarinho was born from refusing to accept a broken status quo: **paying monthly subscriptions** for tools that track you constantly, listen to your voice, harvest and enrich external commercial databases with what you say — and **cut off your access** the moment you stop renewing.

**Artificial Intelligence is not the villain — what matters is *how* it is used.** Canarinho itself embraces modern open-source AI, running **100% locally on your device**, solely serving you rather than feeding third-party data pipelines.

Inspired by **open-source software**, **Linux**, and the **[MIT License](./LICENSE)**, Canarinho will always remain free and open for four core reasons:
1. **Real privacy requires auditable code:** anyone can inspect, verify, and build the app themselves.
2. **Born from a real pain point:** no recurring subscriptions, no tracking, no data harvesting, and no lock-out.
3. **AI serving people:** powerful local AI under full user sovereignty.
4. **Open community:** everyone is welcome to use, improve, translate, and contribute through our GitHub channels ([Issues](https://github.com/paulohcprado/canarinho/issues), [Pull Requests](https://github.com/paulohcprado/canarinho/pulls), [CONTRIBUTING.md](./CONTRIBUTING.md), and [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md)).

### ✨ Key Features (`v0.14-alpha`)

- **🎙️ Next-Gen On-Device Speech & Context Stack (`v0.14-alpha`):**
  - **★ Recommended (STT): `Parakeet TDT 0.6B v3` (~640 MB) with Hotwords:** FastConformer-TDT architecture via Sherpa-ONNX — **~40% faster & ~29% fewer errors** on real speech, injecting your personal vocabulary straight into the decoder (`modified_beam_search` + `bpe.vocab`). *(Whisper Small/Turbo remain available as fallback.)*
  - **★ Recommended (AI Refiner): `Gemma 4 E2B` (~1.9 GB, 8 GB+ RAM) & `Gemma 4 E4B` (~2.8 GB, 12 GB+ RAM):** **~30% faster & ~23% more accurate** contextual correction (`Qwen 2.5 0.5B/1.5B` remains available for lighter phones).
  - **Smart Self-Correction & Deterministic Cleanup (0 ms):** handles spoken self-corrections (*"tuesday, no, wednesday"*), currency/time/dates, spoken lists, voice punctuation/newline commands, and strict anti-command-execution guardrails.
  - **Anti-Bluetooth Lag Mic & Local History Re-transcription:** toggle to prefer the phone's built-in microphone (`TYPE_BUILTIN_MIC`) and optional private history (up to 20 dictations with local PCM16 audio in `filesDir`, ★ favorites, and 1-tap re-transcription with another model).

- **🔊 100% Offline Screen Reader (Optional • OCR + Natural Voice + Auto-Follow Scroll) — *Zero Accessibility* (`v0.13-alpha`):**
  - **Opt-in toggle in Models tab:** disabled by default so you decide when to enable it. When OFF, holding or dragging the pill to the bottom **`✕`** button closes the pill cleanly; when ON, holding the pill still (~0.7s) launches the screen reader while dragging to **`✕`** still closes it.
  - **One approval per session + live fresh frames:** keeps `VirtualDisplay` active with continuous background `ImageReader` draining (never freezes on stale frames), respects banking `FLAG_SECURE`, and releases immediately when you tap `✕`.
  - **Floating Mini-Player with `🔄 Auto`, `+ Next screen`, and `🗣️ Voice`:** natural OCR paragraph reflow (`reflowOcrParagraphs`), automatic high-quality offline voice selection (`com.google.android.tts` + 1-tap voice switcher), Play/Pause, speed (`1.0x–2.0x`), Copy, direct **`+ Next screen`** capture (without repetitive crop popups), and **`🔄 Auto: ON`** scroll-follow mode that automatically queues new paragraphs whenever you scroll down (with `ScreenTextMerger` deduplication, zero `AccessibilityService`).
  - **System Text Menu (`Read with Canarinho`) & Long Scrolling Screenshots:** registers `PROCESS_TEXT` and `ACTION_SEND` (`text/plain` & `image/*`), automatically slicing tall scrolling screenshots for crisp offline OCR without needing screen capture permission.
- **⚡ On-Device Adaptive Machine Learning Acceleration (`v0.12-alpha`):**
  - **Learned Fast-Path Refiner (`< 2 ms`):** local SQLite database (`canarinho_adaptive_ml.db`) stores recurring corrections, phonetic substitutions, and frequent personal vocabulary — bypassing the heavy Qwen 2.5 LLM on known/clean speech (**1.5s–5s faster** per dictation).
  - **Automatic CPU Thread Optimization (UCB1 Multi-Armed Bandit):** learns the fastest CPU thread count for your phone's exact ARM *big.LITTLE* topology from real observed RTF.
  - **Long-Pause Silence Compression:** trims dead mid-utterance pauses (`> 1s`) down to `0.35s` so Whisper decodes faster without clipping speech.
  - **Bounded Storage + LFU Time-Decay Pruning:** dedicated **ON/OFF switch**, configurable **Max DB Size** (**2 MB, 5 MB, 10 MB, 25 MB, or 50 MB**), and automatic lowest-priority pruning + `VACUUM` so frequently used patterns stay prioritized forever.
  - **Password-Encrypted Export & Import (`.canarinhodb`):** authenticated **AES-256-GCM + PBKDF2-HMAC-SHA256 (100,000 iterations)** via Storage Access Framework (**zero storage permissions**).
- **🧪 Automated Unit & Integration Tests (38 tests in CI):**
  - **Unit tests:** `AdaptiveCryptoTest`, `AdaptiveScoringTest`, `TextRefinerEngineTest`, `ParakeetAndHistoryTest`, `WhisperAudioPipelineTest`, `ScreenTextMergerTest`.
  - **Integration tests (Robolectric + real SQLite):** `AdaptiveLearningIntegrationTest` validating end-to-end learning → fast-path speedup, LFU pruning under size caps, ON/OFF toggle, and encrypted export/import round-trip.
- **Native Multi-Language Support (`🇧🇷 Português`, `🇺🇸 English`, `🇪🇸 Español`):**
  - First-launch language selector aligning both UI and default speech dictation language.
  - Always-accessible language switcher (`🌐 PT`/`EN`/`ES`) in the Home header and Models screen, powered by AndroidX Per-App Language (`locales_config.xml`).
  - **Multilingual On-Device AI Refiner:** dynamically adapts Qwen 2.5 deterministic prompts to `pt`, `en`, `es`, or `auto`.
- **Mobile Data Guard (2x Confirmation + Automatic Wait-for-Wi-Fi Queue):**
  - Inspects `ConnectivityManager` (`ACCESS_NETWORK_STATE`) before every model download (Whisper Small/Turbo or Qwen 2.5).
  - On cellular/metered networks, requires **2 explicit confirmations** displaying approximate size and highlights **Wait for Wi-Fi**, which queues downloads to start automatically as soon as unmetered Wi-Fi connects (with a status banner and cancel button).
- **4-Screen Material 3 UI (`Home`, `Models`, `Help`, `About`):** Privacy by Design dashboard, model/AI manager, FAQ + direct [GitHub Issues](https://github.com/paulohcprado/canarinho/issues) support, and About/Manifesto screen.
- **Zero Accessibility & Safe for Sensitive Apps:** no `BIND_ACCESSIBILITY_SERVICE`, no `MANAGE_EXTERNAL_STORAGE`, signed release APK (`v2`/`v3`) — fully compatible with banking apps, financial/crypto wallets, enterprise work/email/collaboration apps, and personal apps.
- **On-Demand Floating Pill + 1-Minute Boot Auto-Start (`BootReceiver`), Copy + Send Chip, Unlimited-Length Speech (1 min, 5 min+), Real 60 FPS Goertzel Spectrum & Live Progress Ring (`0%` → `100%`), Hybrid Auto Mode (`Small` + `Turbo`), and optional Voice Keyboard IME (`CanarinhoInputMethodService`).**

### 🛡️ Security, Governance & Industry Best Practices

- **Android Hardening:** `allowBackup="false"`, `data_extraction_rules.xml`, `backup_rules.xml`, HTTPS-only `network_security_config.xml` (`cleartextTrafficPermitted="false"`), `ContextCompat.RECEIVER_NOT_EXPORTED`, `importantForAutofill="no"`, HTTP status validation + atomic `.tmp` cleanup.
- **GitHub Security & CI:** [SECURITY.md](./SECURITY.md), Private Vulnerability Reporting, **CodeQL** SAST (`java-kotlin`, 0 alerts), **Dependabot** alerts & updates, **Secret Scanning**, and **Android CI** (`assembleDebug` + `lintDebug` + automated Privacy by Design manifest guardrails).
- **Community Standards:** [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md) (Contributor Covenant v2.1), [CONTRIBUTING.md](./CONTRIBUTING.md), structured YAML Issue Forms + `config.yml`, bilingual PR template, and `.editorconfig`.

### 📲 Installation, Testing & Building from Source

1. Download **`Canarinho-v0.13-alpha-arm64.apk`** from **[Releases](https://github.com/paulohcprado/canarinho/releases)** (`arm64-v8a`, Android 8.0+).
2. Or test and build from source with JDK 17+ and Android SDK (`compileSdk 35`, `minSdk 26`) using the bundled **Gradle Wrapper (`./gradlew`)**:

```bash
git clone https://github.com/paulohcprado/canarinho.git
cd canarinho
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

### 📂 Source Code Map (Quick Audit)

All **Canarinho** application code is open-source Kotlin on `main`:

- **UI & Entry Point:** [`MainActivity.kt`](./app/src/main/java/org/canarinho/voice/MainActivity.kt) & XML layouts in [`app/src/main/res/layout/`](./app/src/main/res/layout/)
- **On-Device AI Engines:** [`ParakeetEngine.kt`](./app/src/main/java/org/canarinho/voice/ai/ParakeetEngine.kt), [`WhisperEngine.kt`](./app/src/main/java/org/canarinho/voice/ai/WhisperEngine.kt), [`TextRefinerEngine.kt`](./app/src/main/java/org/canarinho/voice/ai/TextRefinerEngine.kt), [`CanarinhoEngineManager.kt`](./app/src/main/java/org/canarinho/voice/ai/CanarinhoEngineManager.kt)
- **Adaptive ML & AES-256-GCM Encryption:** [`app/src/main/java/org/canarinho/voice/ml/`](./app/src/main/java/org/canarinho/voice/ml/)
- **Services & Audio Pipeline:** [`app/src/main/java/org/canarinho/voice/service/`](./app/src/main/java/org/canarinho/voice/service/) & [`PcmAudioRecorder.kt`](./app/src/main/java/org/canarinho/voice/audio/PcmAudioRecorder.kt)
- **Android Security Manifest & Configs:** [`AndroidManifest.xml`](./app/src/main/AndroidManifest.xml), [`network_security_config.xml`](./app/src/main/res/xml/network_security_config.xml), [`data_extraction_rules.xml`](./app/src/main/res/xml/data_extraction_rules.xml)
- **Offline Screen Reader (OCR + TTS):** [`app/src/main/java/org/canarinho/voice/reader/`](./app/src/main/java/org/canarinho/voice/reader/)
- **Unit & Integration Tests (38 tests):** [`app/src/test/java/org/canarinho/voice/`](./app/src/test/java/org/canarinho/voice/)
- **Native Runtime Libraries:** prebuilt `arm64-v8a` `.so` libraries in [`app/src/main/jniLibs/arm64-v8a/`](./app/src/main/jniLibs/arm64-v8a/) come from upstream open-source [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache-2.0) and [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT).
