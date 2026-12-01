# 🐤 Canarinho — Ditado por Voz 100% Offline para Android / 100% Offline Voice-to-Text for Android

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64)-3DDC84?logo=android&logoColor=white)](https://github.com/paulohcprado/canarinho)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Sherpa-ONNX](https://img.shields.io/badge/Engine-Sherpa--ONNX%20%2B%20Whisper-FF6D00)](https://github.com/k2-fsa/sherpa-onnx)
[![MediaPipe](https://img.shields.io/badge/Context%20AI-Qwen%202.5%20%2B%20MediaPipe-4285F4)](https://huggingface.co/litert-community)
[![Pre-release](https://img.shields.io/badge/Pre--release-v0.11--alpha-FFD600)](https://github.com/paulohcprado/canarinho/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english) | [📖 Wiki do Projeto](https://github.com/paulohcprado/canarinho/wiki) | [📝 Changelog](./CHANGELOG.md)

---

## 🇧🇷 Português

**Canarinho** é um aplicativo de produtividade e ditado por voz **100% local e offline** para Android, utilizando modelos **OpenAI Whisper (INT8)** via **Sherpa-ONNX** combinados com um **Corretor Contextual Offline (Qwen 2.5 via MediaPipe LiteRT)** rodando diretamente no processador do celular.

> **Status atual: `v0.11-alpha` (Pré-lançamento / Alpha)** — Primeira pré-release pública focada em privacidade total, falas longas sem corte, revisão contextual offline e compatibilidade irrestrita com apps bancários.

Nenhum dado de áudio ou texto é enviado para servidores externos: todo o reconhecimento de fala e a correção contextual acontecem localmente no aparelho, com detecção automática de hardware (`HardwareProfiler`) para escalar o número ideal de threads.

### ✨ Novidades e Melhorias da `v0.11-alpha`

- **Zero Acessibilidade & 100% Compatível com Apps Bancários (Nubank, etc.):**
  - Removidos completamente o `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`) e as permissões de armazenamento amplo (`MANAGE_EXTERNAL_STORAGE` e `READ_EXTERNAL_STORAGE`).
  - APK compilado e assinado com certificado próprio de release (`APK Signature Scheme v2/v3`), eliminando bloqueios de bancos e avisos de configurações restritas do Android.
- **Botão Flutuante Sob Demanda (`FloatingPillService` + `CanarinhoTileService`):**
  - Usa apenas `SYSTEM_ALERT_WINDOW`, sem interferir no seu teclado padrão (Gboard, Teclado Samsung, etc.) e sem derrubar o teclado ao tocar.
  - Pode ser ativado ou ocultado na tela inicial do app, pelo bloco **Pílula Canarinho** nas **Configurações Rápidas** do Android ou **segurando a pílula por ~1 segundo** para ocultar rapidamente.
  - **Início automático após reiniciar (`BootReceiver`):** opção para reativar a pílula automaticamente com **atraso de 1 minuto (60 s)** após o celular ligar novamente.
  - **Fluxo Copiar + Enviar:** Ao finalizar a fala, o texto é copiado automaticamente para a área de transferência, salvo no card **Última Transcrição** no app e exibido em um **chip flutuante rápido** com prévia do texto + botões **Copiar** e **Enviar** (compartilhamento direto para qualquer app).
- **Falas Longas Sem Corte (1 min, 5 min+):**
  - Gravação em buffers primitivos (`ShortArray`) para uso mínimo de memória sem travamentos.
  - Divisão inteligente em blocos de até **26 segundos** buscando automaticamente pausas naturais de silêncio (contornando o limite físico de 30 s do encoder Whisper), união limpa sem duplicação de palavras na fronteira e `max_tokens_per_second = 24` para eliminar cortes de frases em português.
- **Espectro de Voz Real a 60 FPS (`EqualizerView` + `PcmAudioRecorder`):**
  - Analisador real de **7 bandas de frequência da voz humana** (160 Hz a 3600 Hz via algoritmo de Goertzel + janela de Hann) com *noise gate* adaptativo e seguidor de pico: totalmente calmo no silêncio e reativo 1:1 às frequências e ao volume reais da sua voz.
- **Animação de Processamento com Porcentagem em Tempo Real (`0%` → `100%`):**
  - Anel circular dourado (`ProcessingProgressView`) dentro da pílula exibindo em tempo real quanto falta para concluir tanto a transcrição Whisper quanto a revisão contextual por IA.
- **Corretor Contextual Offline com IA Local (`TextRefinerEngine` + MediaPipe):**
  - Valida o contexto da frase, corrige concordância, pontuação, acentuação, hesitações e trocas fonéticas **100% offline** usando `LlmInferenceSession` determinístico (`topK = 1`, `temperature = 0.05`) e **trava matemática de fidelidade** (impede alucinações ou fuga do que foi dito), com modelos **Qwen 2.5 Instruct INT8** baixados direto pelo app:
    - **Qwen 2.5 0.5B INT8 (~521 MB):** leve e rápido.
    - **Qwen 2.5 1.5B INT8 (~1.5 GB):** melhor compreensão contextual em português (ideal para aparelhos com 8–12 GB de RAM).
  - **Contexto / Termos Pessoais (opcional):** campo para informar nomes próprios, marcas ou termos técnicos frequentes (ex.: `GitHub, Antigravity, Nubank, Canarinho, release`) para correção fonética orientada ao seu vocabulário.
  - Mesmo sem o modelo de IA baixado, aplica limpeza offline leve (remove hesitações como *"ééé"*, *"hãã"*, palavras repetidas e normaliza pontuação/maiúsculas).
- **Modelos Whisper INT8 & Modo Automático / Híbrido (`Small` + `Turbo`):**
  - Modelos salvos no diretório privado externo do app (`context.getExternalFilesDir("models")`), sem exigir nenhuma permissão de armazenamento:
    - **Whisper Turbo INT8 (~800 MB):** *Recomendado para Português* — máxima precisão de vocabulário e pontuação.
    - **Whisper Small INT8 (~240 MB):** ultra rápido para comandos curtos.
    - **Modo Automático / Híbrido:** usa `Small` apenas em comandos rápidos (`≤ 3.5 s`) e `Turbo` automaticamente em frases mais longas ou complexas (mantendo ambos quentes em RAM em aparelhos com ≥ 8 GB).
- **Teclado de Voz Opcional (`CanarinhoInputMethodService`):**
  - Disponível como método de entrada opcional com espectro a 60 FPS, seletor rápido de idioma (`PT`, `EN`, `ES`, `AUTO`), auto-gravação, inserção direta via `commitText()` e retorno automático ao teclado anterior.
- **Multi-idioma, Personalização & Android 15+ Edge-to-Edge:**
  - Suporte a **Português (`pt`)**, **Inglês (`en`)**, **Espanhol (`es`)** e **Automático (`auto`)**.
  - Ajuste ao vivo do tamanho (`36 dp` a `84 dp`) e opacidade (`20%` a `100%`) da pílula, com suporte completo a `WindowInsets` (`systemBars` + `ime`) no Android 15+.

### 📲 Instalação (`v0.11-alpha` Pré-release)

1. Acesse a aba **[Releases](https://github.com/paulohcprado/canarinho/releases)** e baixe o arquivo **`Canarinho-v0.11-alpha-arm64.apk`**.
2. Instale o APK assinado no seu aparelho Android (`arm64-v8a`, Android 8.0 ou superior). *(Se tiver uma versão debug anterior instalada, desinstale-a antes).*
3. Abra o **Canarinho**, conceda **Microfone** e **Sobreposição** (sem precisar de Acessibilidade nem Armazenamento).
4. Em **2. Modelo de Voz**, escolha **Whisper Turbo INT8** (recomendado para Português) ou **Automático / Híbrido** e toque em **Baixar**.
5. *(Opcional)* Em **3. Corretor Contextual Offline**, baixe o **Qwen 2.5 1.5B** (ou **0.5B**) e adicione seus termos pessoais para revisão contextual 100% offline.
6. Ative **Botão Flutuante (Sob Demanda)** no app ou adicione o bloco **Pílula Canarinho** nas Configurações Rápidas. Segure a pílula por ~1 s quando quiser ocultá-la.

### 🛠️ Compilação a partir do Código-Fonte

**Pré-requisitos:** JDK 17+, Android SDK (`compileSdk 35`, `minSdk 26`), Gradle 8.7+.

1. Crie um arquivo `keystore.properties` na raiz do projeto (ignorado pelo Git) apontando para sua keystore de release:

```properties
storeFile=canarinho-release.jks
storePassword=SUA_SENHA_STORE
keyAlias=canarinho
keyPassword=SUA_SENHA_KEY
```

2. Compile e instale o APK assinado:

```bash
git clone https://github.com/paulohcprado/canarinho.git
cd canarinho
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

*(No Windows com o wrapper local: `.\.gradle-bin\gradle-8.7\bin\gradle.bat assembleRelease`)*

---

## 🇺🇸 English

**Canarinho** is a **100% local and offline** voice-to-text productivity app for Android, powered by **OpenAI Whisper (INT8)** via **Sherpa-ONNX** paired with an optional **on-device Contextual AI Refiner (Qwen 2.5 via MediaPipe LiteRT)**.

> **Current status: `v0.11-alpha` (Pre-release / Alpha)** — First public pre-release focused on full offline privacy, unlimited-length dictation, local contextual proofreading, and zero banking-app restrictions.

No audio or text ever leaves your device: speech recognition and contextual correction run completely offline with automatic hardware profiling (`HardwareProfiler`).

### ✨ What's New in `v0.11-alpha`

- **Zero Accessibility & Banking-App Safe (Nubank, etc.):**
  - Completely removed `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`), `MANAGE_EXTERNAL_STORAGE`, and `READ_EXTERNAL_STORAGE`.
  - Signed with a dedicated release certificate (`APK Signature Scheme v2/v3`), avoiding banking-app blocks and Android restricted-settings warnings.
- **On-Demand Floating Pill (`FloatingPillService` + `CanarinhoTileService`):**
  - Uses only `SYSTEM_ALERT_WINDOW` without dismissing or interfering with Gboard / Samsung Keyboard.
  - Toggle from the app, from the **Pílula Canarinho** Quick Settings tile, or **long-press the pill (~1 s)** to hide it anytime.
  - **Copy + Send Workflow:** Automatically copies transcriptions to the clipboard, saves them in the **Last Transcription** card, and shows a quick floating chip with **Copy** and **Send** (Android share sheet) actions.
- **Unlimited-Length Dictation (1 min, 5 min+):**
  - Primitive `ShortArray` recording chunks + smart pause-aware splitting (≤ 26 s chunks searching quietest natural breath pauses) to bypass Whisper's 30 s encoder ceiling, clean boundary stitching, and `max_tokens_per_second = 24`.
- **True Real-Time Audio Spectrum (60 FPS):**
  - 7-band human-voice Goertzel frequency analyzer (160 Hz – 3600 Hz) with Hann windowing, adaptive noise gate, and peak follower — calm during silence, reactive 1:1 to real speech.
- **Live Percentage Processing Ring (`0%` → `100%`):**
  - Circular golden progress indicator (`ProcessingProgressView`) tracking both Whisper chunk decoding and local AI refinement in real time.
- **Offline Contextual AI Refiner (`TextRefinerEngine` + MediaPipe):**
  - Validates context, fixes phonetic errors, punctuation, accents, and spoken fillers **100% offline** using **Qwen 2.5 0.5B (~521 MB)** or **Qwen 2.5 1.5B (~1.5 GB)** `.task` models, plus a **Personal Context / Custom Vocabulary** field.
- **Whisper INT8 Models & Hybrid Auto Mode (`Small` + `Turbo`):**
  - App-scoped storage (`context.getExternalFilesDir("models")`) requiring zero storage permissions.
  - Choose **Whisper Turbo INT8** (~800 MB, recommended), **Whisper Small INT8** (~240 MB), or **Auto / Hybrid** (`Small` for quick commands ≤ 3.5 s, `Turbo` for everything longer/complex).
- **Optional Voice Keyboard (`CanarinhoInputMethodService`):**
  - Available as an optional IME with 60 FPS real audio spectrum, quick language chips (`PT`, `EN`, `ES`, `AUTO`), auto-record, direct `commitText()`, and automatic return to the previous keyboard.

### 📲 Installation (`v0.11-alpha` Pre-release)

1. Download **`Canarinho-v0.11-alpha-arm64.apk`** from **[Releases](https://github.com/paulohcprado/canarinho/releases)**.
2. Install on your `arm64-v8a` Android 8.0+ device.
3. Open **Canarinho**, grant **Microphone** and **Overlay** permissions, download **Whisper Turbo** (and optionally **Qwen 2.5** for contextual AI correction), and toggle **Botão Flutuante (Sob Demanda)** or add the **Pílula Canarinho** Quick Settings tile.
