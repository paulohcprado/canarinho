# 🐤 Canarinho — Ditado por Voz 100% Offline para Android / 100% Offline Voice-to-Text for Android

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64)-3DDC84?logo=android&logoColor=white)](https://github.com/paulohcprado/canarinho)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Sherpa-ONNX](https://img.shields.io/badge/Engine-Sherpa--ONNX%20%2B%20Whisper-FF6D00)](https://github.com/k2-fsa/sherpa-onnx)
[![Pre-release](https://img.shields.io/badge/Pre--release-v0.11--alpha-FFD600)](https://github.com/paulohcprado/canarinho/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

**Canarinho** é um aplicativo de produtividade e ditado por voz **100% local e offline** para Android, utilizando modelos **OpenAI Whisper (INT8)** executados diretamente no aparelho via **Sherpa-ONNX**.

> **Status atual: `v0.11-alpha` (Pré-lançamento / Alpha)** — O projeto ainda está em fase pré-1.0 enquanto evoluímos a arquitetura e os testes em campo.

Na **v0.11-alpha**, o Canarinho foi completamente refatorado para **não utilizar `AccessibilityService` nem permissões de acesso amplo ao armazenamento** (`MANAGE_EXTERNAL_STORAGE` / `READ_EXTERNAL_STORAGE`), eliminando bloqueios em aplicativos bancários (como o Nubank) e avisos de configurações restritas do Android.

Nenhum dado de áudio é enviado para servidores externos: todo o processamento acontece localmente no processador do celular, com detecção automática de hardware para escalar o número ideal de threads.

### ✨ Principais Funcionalidades (`v0.11-alpha`)

- **Privacidade Total (100% Offline):** Reconhecimento de fala local via `sherpa-onnx` com bibliotecas nativas `arm64-v8a` alinhadas a 16 KB.
- **Zero Acessibilidade & Compatível com Apps Bancários:** Funciona sem `BIND_ACCESSIBILITY_SERVICE`, sem `MANAGE_EXTERNAL_STORAGE` e assinado com certificado próprio de release (`v2`/`v3`).
- **Botão Flutuante Independente do Teclado Padrão (`FloatingPillService` + `CanarinhoTileService`):**
  - Pode ser ativado/desativado diretamente na tela inicial do app **ou** pelo bloco **Pílula Canarinho** nas Configurações Rápidas do Android.
  - Aparece sobre qualquer app usando apenas `SYSTEM_ALERT_WINDOW` (sem acessibilidade) — funciona quer o Canarinho seja o teclado padrão ou não (ex.: usando Gboard ou Teclado Samsung).
  - Copia automaticamente a transcrição para a área de transferência (e insere direto se o teclado Canarinho estiver ativo).
- **Teclado de Voz Integrado (`CanarinhoInputMethodService` — Fluxo rápido estilo FUTO/Wispr):**
  - **Auto-gravação ao abrir** + **inserção direta** no campo de texto via `InputConnection.commitText()` + cópia automática para a área de transferência + **retorno automático ao teclado anterior** (Gboard/Samsung) assim que termina.
  - Espectro de áudio delicado em tempo real a **60 FPS** reativo à amplitude da voz.
  - Botão de gravar/parar, botão cancelar (`✕`), toggle rápido de retorno automático (`↩`), seletor rápido de idioma (`PT`, `EN`, `ES`, `AUTO`) e barra utilitária (`⌨ Teclado`, `Espaço`, `⌫`, `↵ Enviar`).
- **Armazenamento Seguro de Modelos:** Modelos Whisper INT8 baixados diretamente pelo app para o diretório privado externo (`context.getExternalFilesDir("models")`), sem exigir permissão de armazenamento:
  - **Whisper Small (~240 MB):** Baixa latência, ideal para respostas rápidas e aparelhos intermediários.
  - **Whisper Turbo (~800 MB):** Máxima precisão de pontuação e vocabulário, recomendado para chips topo de linha.
- **Otimização Dinâmica de Hardware (`HardwareProfiler`):** Detecta automaticamente o SoC (Snapdragon, Dimensity, Exynos, Tensor), núcleos de CPU e memória RAM para configurar a contagem ideal de threads, além de aplicar corte automático de silêncio (*trim*) antes da inferência.
- **Multi-idioma:** Suporte a **Português (`pt`)**, **Inglês (`en`)**, **Espanhol (`es`)** (com trava de idioma para máxima velocidade) ou **Detecção Automática (`auto`)**.
- **Interface Personalizável:** Ajuste ao vivo do tamanho (`36 dp` a `84 dp`) e da opacidade (`20%` a `100%`) do botão flutuante.

### 📲 Instalação (APK Pré-release)

1. Acesse a aba **[Releases](../../releases)** deste repositório e baixe o arquivo `Canarinho-v0.11-alpha-arm64.apk`.
2. Instale o APK assinado no seu aparelho Android (`arm64-v8a`, Android 8.0 ou superior). *(Caso possua uma versão antiga instalada com assinatura debug, desinstale-a antes).*
3. Abra o **Canarinho**, conceda **Microfone** e **Sobreposição**, escolha o modelo (**Small** ou **Turbo**) e toque em **Baixar Modelo Selecionado**.
4. Ative a chave **Exibir Botão Flutuante na Tela** (ou adicione o bloco **Pílula Canarinho** nas Configurações Rápidas) para usar o botão flutuante sobre qualquer app com seu teclado favorito.
5. *(Opcional)* Ative o **Teclado de Voz Canarinho** para inserção direta de texto sem precisar colar.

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

**Canarinho** is a **100% local and offline** voice-to-text productivity app for Android, powered by **OpenAI Whisper (INT8)** models running directly on-device via **Sherpa-ONNX**.

> **Current status: `v0.11-alpha` (Pre-release / Alpha)** — Still pre-1.0 while architecture and real-world device testing mature.

In **v0.11-alpha**, Canarinho has been refactored to **completely remove `AccessibilityService` and broad external storage permissions** (`MANAGE_EXTERNAL_STORAGE` / `READ_EXTERNAL_STORAGE`), eliminating banking app blocks (e.g., Nubank) and Android restricted-settings warnings.

No audio data ever leaves your phone: all speech recognition runs locally on CPU with automatic hardware profiling to pick the optimal thread count.

### ✨ Key Features (`v0.11-alpha`)

- **100% Offline & Private:** Local speech recognition via `sherpa-onnx` with 16 KB page-aligned `arm64-v8a` native libraries.
- **Zero Accessibility & Banking-App Safe:** No `BIND_ACCESSIBILITY_SERVICE`, no `MANAGE_EXTERNAL_STORAGE`, and signed with a dedicated release certificate (`v2`/`v3`).
- **Floating Pill Independent of Default Keyboard (`FloatingPillService` + `CanarinhoTileService`):**
  - Toggle directly from the main app screen **or** from the **Pílula Canarinho** Quick Settings tile.
  - Uses only `SYSTEM_ALERT_WINDOW` (no Accessibility) — works whether Canarinho is your default keyboard or not (Gboard, Samsung Keyboard, etc.).
  - Automatically copies transcribed text to the clipboard (or commits directly if the Canarinho voice keyboard is active).
- **Built-in Voice Keyboard (`CanarinhoInputMethodService` — Fast FUTO/Wispr-style flow):**
  - **Auto-record on open** + **direct text insertion** via `InputConnection.commitText()` + clipboard backup + **automatic return to the previous keyboard** (Gboard/Samsung) once done.
  - Delicate real-time **60 FPS** voice-reactive audio spectrum (`EqualizerView`).
  - Record/Stop toggle, cancel (`✕`), quick auto-return toggle (`↩`), quick language chips (`PT`, `EN`, `ES`, `AUTO`), and utility keys (`⌨ Keyboard`, `Space`, `⌫`, `↵ Send`).
- **Scoped Model Storage:** Downloads Whisper INT8 models directly into app-scoped external storage (`context.getExternalFilesDir("models")`) with zero storage permissions required:
  - **Whisper Small (~240 MB):** Low latency, ideal for fast replies and mid-range devices.
  - **Whisper Turbo (~800 MB):** Higher punctuation and vocabulary accuracy for flagship SoCs.
- **Dynamic Hardware Profiling (`HardwareProfiler`):** Automatically detects SoC, CPU cores, and RAM to scale inference threads, plus automatic silence trimming prior to decoding.
- **Multi-language:** Supports **Portuguese (`pt`)**, **English (`en`)**, **Spanish (`es`)**, or **Auto-detect (`auto`)**.

### 📲 Installation (Pre-release APK)

1. Download `Canarinho-v0.11-alpha-arm64.apk` from the **[Releases](../../releases)** page.
2. Install the signed APK on your Android device (`arm64-v8a`, Android 8.0+). *(If upgrading from an older debug build, uninstall it first.)*
3. Open **Canarinho**, grant **Microphone** and **Overlay** permissions, choose **Small** or **Turbo**, and tap **Download**.
4. Toggle **Exibir Botão Flutuante na Tela** (or add the **Pílula Canarinho** Quick Settings tile) to use the floating pill with any keyboard.
5. *(Optional)* Enable **Canarinho Voz** keyboard for direct `commitText()` input.

### 🛠️ Building from Source

**Prerequisites:** JDK 17+, Android SDK (`compileSdk 35`, `minSdk 26`), Gradle 8.7+.

Create a local `keystore.properties` (gitignored) with your signing credentials, then run:

```bash
git clone https://github.com/paulohcprado/canarinho.git
cd canarinho
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
