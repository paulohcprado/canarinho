# 🐤 Canarinho — Ditado por Voz 100% Offline com *Privacy by Design* / 100% Offline Voice-to-Text Built with *Privacy by Design*

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64)-3DDC84?logo=android&logoColor=white)](https://github.com/paulohcprado/canarinho)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Privacy by Design](https://img.shields.io/badge/Culture-Privacy%20by%20Design-00C853)](./PRIVACY.md)
[![Sherpa-ONNX](https://img.shields.io/badge/Engine-Sherpa--ONNX%20%2B%20Whisper-FF6D00)](https://github.com/k2-fsa/sherpa-onnx)
[![MediaPipe](https://img.shields.io/badge/Context%20AI-Qwen%202.5%20%2B%20MediaPipe-4285F4)](https://huggingface.co/litert-community)
[![Pre-release](https://img.shields.io/badge/Pre--release-v0.11--alpha-FFD600)](https://github.com/paulohcprado/canarinho/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](./LICENSE)

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english) | [🔒 Privacy by Design](./PRIVACY.md) | [📖 Wiki](https://github.com/paulohcprado/canarinho/wiki) | [🤝 Contribuir / Contribute](./CONTRIBUTING.md) | [📝 Changelog](./CHANGELOG.md)

---

## 🇧🇷 Português

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

**Canarinho** é um aplicativo de produtividade e ditado por voz **100% local, offline, gratuito e de código aberto** para Android, projetado desde a sua fundação sob os pilares de **Privacy by Design**. Utiliza modelos abertos **Whisper (INT8)** via **Sherpa-ONNX** e um **Corretor Contextual Offline (Qwen 2.5 via MediaPipe LiteRT)** rodando integralmente no seu celular.

> **Status atual: `v0.11-alpha` (Pré-lançamento / Alpha)**

### 🔒 Nossa Cultura e Vanguarda: *Privacy by Design*

**Privacy by Design** (*“privacidade desde a concepção”*), conceito criado na década de 1990 por **Ann Cavoukian** e base da **LGPD** (Brasil) e do **GDPR** (Europa), consiste em incorporar a proteção de dados e a privacidade desde o início de qualquer sistema — e não como ajuste posterior.

No Canarinho, os **7 princípios fundamentais** estão aplicados diretamente na arquitetura (veja o manifesto completo em [PRIVACY.md](./PRIVACY.md)):

1. **Proativo e não reativo:** removemos `AccessibilityService` e acesso amplo ao armazenamento antes de expor o usuário a riscos ou bloqueios em bancos, aplicativos bancários, carteiras digitais/criptomoedas, sistemas de segurança, ferramentas corporativas de trabalho (e-mail e colaboração) e qualquer sistema pessoal.
2. **Privacidade como padrão (*Privacy by Default*):** tudo funciona 100% offline desde o primeiro uso, sem conta, sem login e sem telemetria.
3. **Privacidade incorporada ao design:** toda a inferência de voz e contexto é local, com modelos isolados em `context.getExternalFilesDir("models")`.
4. **Funcionalidade total (soma positiva):** alto desempenho em português, falas longas sem corte e espectro real a 60 FPS **junto** com segurança máxima.
5. **Segurança de ponta a ponta:** áudio mantido apenas em memória RAM durante a captura e descartado logo após a transcrição.
6. **Visibilidade e transparência:** código aberto e auditável sob Licença MIT, com indicadores claros de escuta e processamento (`0%` → `100%`).
7. **Respeito pela privacidade do usuário:** você controla totalmente microfone, botão flutuante, modelos, início no boot e IA contextual.

### 💚 A História e por que sempre será Gratuito e Código Aberto

O Canarinho nasceu da inquietação de **um inconformado** com uma dor real: ter que pagar mensalmente por ferramentas que rastreiam você o tempo todo, escutam sua voz continuamente, enriquecem bases de dados externas com seus dados e ainda encerram o seu acesso assim que a assinatura não é renovada.

**A Inteligência Artificial não é a vilã — o que importa é *como* ela é usada.** O próprio Canarinho utiliza IA moderna e aberta, porém rodando **100% no seu aparelho**, a serviço exclusivamente do usuário e sem alimentar bases comerciais de terceiros.

Inspirado pela cultura do **software aberto**, do **Linux** e pela **[Licença MIT](./LICENSE)**, o Canarinho sempre será gratuito e aberto por 4 motivos:
1. **Privacidade exige auditoria pública:** qualquer pessoa pode ler, verificar e compilar o código.
2. **Fim do modelo de pagar para ter seus dados explorados:** sem mensalidades recorrentes, sem rastreadores e sem bloqueio de acesso.
3. **IA a favor das pessoas:** alto desempenho local sem abrir mão da soberania sobre seus próprios dados.
4. **Comunidade aberta:** qualquer pessoa pode usar, melhorar e contribuir pelos nossos canais no GitHub ([Issues](https://github.com/paulohcprado/canarinho/issues), [Pull Requests](https://github.com/paulohcprado/canarinho/pulls) e [CONTRIBUTING.md](./CONTRIBUTING.md)).

### ✨ Principais Funcionalidades (`v0.11-alpha`)

- **Interface em 4 Telas (`Início`, `Modelos`, `Dúvidas`, `Sobre`):** painel inicial com manifesto *Privacy by Design*, configuração de modelos/IA, FAQ + suporte direto para [GitHub Issues](https://github.com/paulohcprado/canarinho/issues) e tela **Sobre** com história e canais de contribuição.
- **Zero Acessibilidade e Compatível com Apps Sensíveis:** sem `BIND_ACCESSIBILITY_SERVICE`, sem `MANAGE_EXTERNAL_STORAGE` e assinado com certificado próprio de release (`v2`/`v3`) — seguro para aplicativos bancários, movimentação financeira, carteiras de criptomoedas, ferramentas corporativas (e-mail, comunicação e colaboração no trabalho) e qualquer app particular.
- **Botão Flutuante Sob Demanda + Início no Boot (`BootReceiver`):** usa apenas `SYSTEM_ALERT_WINDOW` sem interferir no teclado padrão; oculte segurando por ~1 s ou pelo bloco **Pílula Canarinho** nas Configurações Rápidas; reabre automaticamente **1 minuto (60 s)** após reiniciar o celular (opcional).
- **Fluxo Copiar + Enviar:** copia automaticamente para a área de transferência, salva em **Última Transcrição** e exibe um chip flutuante rápido com **Copiar** e **Enviar**.
- **Falas Longas Sem Corte (1 min, 5 min+):** gravação em blocos primitivos (`ShortArray`) e divisão inteligente em pausas naturais de até 26 s (contornando o limite de 30 s do Whisper), com `max_tokens_per_second = 24`.
- **Espectro de Voz Real a 60 FPS & Anel de Progresso (`0%` → `100%`):** 7 bandas Goertzel da voz humana com *noise gate* adaptativo + progresso em porcentagem ao vivo.
- **Corretor Contextual Offline (`Qwen 2.5` + Trava de Fidelidade):** modelos **0.5B (~521 MB)** ou **1.5B (~1.5 GB)** via MediaPipe em sessão determinística (`topK = 1`, `temperature = 0.05`) com trava matemática de fidelidade + campo de **Contexto / Termos Pessoais**.
- **Modelos Whisper INT8 + Modo Híbrido (`Small` + `Turbo`):** armazenados em `context.getExternalFilesDir("models")`, com **Whisper Turbo** recomendado para português.
- **Teclado de Voz Opcional (`CanarinhoInputMethodService`):** inserção direta via `commitText()` quando desejado.

### 📲 Instalação (`v0.11-alpha`)

1. Baixe **`Canarinho-v0.11-alpha-arm64.apk`** na aba **[Releases](https://github.com/paulohcprado/canarinho/releases)**.
2. Instale no seu aparelho Android (`arm64-v8a`, Android 8.0+).
3. Na aba **Modelos**, conceda apenas **Microfone** e **Sobreposição**, baixe o **Whisper Turbo INT8** (e opcionalmente o **Qwen 2.5**) e ative o **Botão Flutuante** na aba **Início**.

### 🛠️ Compilação a partir do Código-Fonte

**Pré-requisitos:** JDK 17+, Android SDK (`compileSdk 35`, `minSdk 26`), Gradle 8.7+.

```bash
git clone https://github.com/paulohcprado/canarinho.git
cd canarinho
# Crie keystore.properties com sua keystore local (ignorado pelo Git)
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

---

## 🇺🇸 English

> **“No high-performance application should ever come above security. That is our culture and our vanguard.”**

**Canarinho** is a **100% local, offline, free, and open-source** voice-to-text productivity app for Android, engineered from day one around **Privacy by Design**. It runs open **Whisper (INT8)** models via **Sherpa-ONNX** and an optional on-device **Contextual AI Refiner (Qwen 2.5 via MediaPipe LiteRT)** completely on your phone.

> **Current status: `v0.11-alpha` (Pre-release / Alpha)**

### 🔒 Our Culture & Vanguard: *Privacy by Design*

**Privacy by Design** — coined in the 1990s by **Ann Cavoukian** and the foundation of modern data protection frameworks such as **LGPD** (Brazil) and **GDPR** (Europe) — embeds data protection into the core architecture of a system from inception rather than bolting it on afterward.

All **7 foundational principles** are enforced in Canarinho's architecture (full manifesto in [PRIVACY.md](./PRIVACY.md)):

1. **Proactive not reactive:** `AccessibilityService` and broad external storage permissions are completely removed, preventing screen-reading risks and restrictions on banking apps, financial/crypto wallets, security-sensitive apps, corporate work & collaboration tools (email, enterprise messaging), and personal apps.
2. **Privacy as the default (*Privacy by Default*):** 100% offline out of the box — no account, no login, no telemetry.
3. **Privacy embedded into design:** all speech and contextual AI inference runs natively on-device, with models isolated in `context.getExternalFilesDir("models")`.
4. **Full functionality (positive-sum):** high-accuracy dictation, unlimited-length recording, and a real 60 FPS audio spectrum **without** sacrificing security.
5. **End-to-end security:** PCM audio lives strictly in volatile RAM during capture and is discarded immediately after transcription.
6. **Visibility and transparency:** 100% open-source and auditable under the MIT License, with clear visual indicators for listening and processing (`0%` → `100%`).
7. **Respect for user privacy:** you retain full control over the microphone, floating pill, models, boot auto-start, and optional AI refiner.

### 💚 Our Story & Why Canarinho Will Always Be Free and Open Source

Canarinho was born from the frustration of refusing to accept a broken status quo: **paying monthly subscriptions** for tools that track you constantly, listen to your voice, harvest and enrich external commercial databases with what you say — and **cut off your access** the moment you stop renewing.

**Artificial Intelligence is not the villain — what matters is *how* it is used.** Canarinho itself embraces modern open-source AI, running **100% locally on your device**, solely serving you rather than feeding third-party data pipelines.

Inspired by **open-source software**, **Linux**, and the **[MIT License](./LICENSE)**, Canarinho will always remain free and open for four core reasons:
1. **Real privacy requires auditable code:** anyone can inspect, verify, and build the app themselves.
2. **Born from a real pain point:** no recurring subscriptions, no tracking, no data harvesting, and no lock-out.
3. **AI serving people:** powerful local AI under full user sovereignty.
4. **Open community:** everyone is welcome to use, improve, translate, and contribute through our GitHub channels ([Issues](https://github.com/paulohcprado/canarinho/issues), [Pull Requests](https://github.com/paulohcprado/canarinho/pulls), and [CONTRIBUTING.md](./CONTRIBUTING.md)).

### ✨ Key Features (`v0.11-alpha`)

- **4-Screen Material 3 UI (`Home`, `Models`, `Help`, `About`):** Privacy by Design home dashboard, model/AI manager, FAQ + direct [GitHub Issues](https://github.com/paulohcprado/canarinho/issues) support, and About/Manifesto screen.
- **Zero Accessibility & Safe for Sensitive Apps:** no `BIND_ACCESSIBILITY_SERVICE`, no `MANAGE_EXTERNAL_STORAGE`, signed release APK (`v2`/`v3`) — fully compatible with banking apps, financial/crypto wallets, enterprise work/email/collaboration apps, and personal apps.
- **On-Demand Floating Pill + 1-Minute Boot Auto-Start (`BootReceiver`):** uses only `SYSTEM_ALERT_WINDOW` without dismissing your default keyboard; long-press (~1 s) or use the Quick Settings tile to hide; optionally restarts 60 seconds after reboot.
- **Copy + Send Workflow:** copies automatically to clipboard, updates the **Last Transcription** card, and shows a quick floating chip with **Copy** and **Send** buttons.
- **Unlimited-Length Speech (1 min, 5 min+):** primitive `ShortArray` recording + pause-aware ≤ 26 s chunking (bypassing Whisper's 30 s encoder ceiling) and `max_tokens_per_second = 24`.
- **Real 60 FPS Voice Spectrum & Live Progress Ring (`0%` → `100%`):** 7-band human-voice Goertzel analyzer with adaptive noise gate + live percentage ring.
- **On-Device Contextual AI Refiner (`Qwen 2.5` + Faithfulness Guard):** optional deterministic `LlmInferenceSession` (`topK = 1`, `temperature = 0.05`) with mathematical faithfulness verification + personal vocabulary context.
- **Whisper INT8 Models + Hybrid Auto Mode (`Small` + `Turbo`)** and optional **Voice Keyboard IME (`CanarinhoInputMethodService`)**.

### 📲 Installation & Building from Source

1. Download **`Canarinho-v0.11-alpha-arm64.apk`** from **[Releases](https://github.com/paulohcprado/canarinho/releases)** (`arm64-v8a`, Android 8.0+).
2. Or build from source with JDK 17+, Android SDK (`compileSdk 35`, `minSdk 26`), and Gradle 8.7+:

```bash
git clone https://github.com/paulohcprado/canarinho.git
cd canarinho
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
