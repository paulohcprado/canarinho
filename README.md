# 🐤 Canarinho — Ditado por Voz Offline para Android / Offline Voice-to-Text for Android

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64)-3DDC84?logo=android&logoColor=white)](https://github.com/paulohcprado/canarinho)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Sherpa-ONNX](https://img.shields.io/badge/Engine-Sherpa--ONNX%20%2B%20Whisper-FF6D00)](https://github.com/k2-fsa/sherpa-onnx)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

**Canarinho** é um aplicativo de acessibilidade e produtividade para Android que adiciona um botão flutuante inteligente sobre qualquer campo de texto (WhatsApp, e-mails, navegadores, notas) para ditar mensagens com **transcrição local e offline**, utilizando modelos **OpenAI Whisper (INT8)** executados via **Sherpa-ONNX**.

Nenhum dado de áudio é enviado para servidores externos: todo o processamento acontece diretamente no processador do celular, com detecção automática de hardware para escalar o número ideal de threads.

### ✨ Principais Funcionalidades

* **Privacidade Total (Offline):** Reconhecimento de fala local via `sherpa-onnx` com bibliotecas nativas `arm64-v8a` alinhadas a 16 KB.
* **Botão Flutuante Universal:** Aparece automaticamente ao focar qualquer campo de texto (via `AccessibilityService`), podendo ser arrastado livremente pela tela.
* **Equalizador em Tempo Real (60 FPS):** Animação fluida reativa à amplitude real da voz captada durante a gravação.
* **Modelos Whisper INT8 Selecionáveis:**
  * **Whisper Small (~240 MB):** Baixa latência, ideal para respostas rápidas e aparelhos intermediários.
  * **Whisper Turbo (~800 MB):** Máxima precisão de pontuação e vocabulário, recomendado para chips topo de linha.
* **Download Integrado:** Baixa os modelos diretamente pelo app para `/sdcard/Canarinho/models/`.
* **Otimização por Hardware (`HardwareProfiler`):** Detecta SoC, núcleos e RAM para definir as threads ideais e aplica corte automático de silêncio (*trim*).
* **Multi-idioma:** Suporte a **Português (`pt`)**, **Inglês (`en`)**, **Espanhol (`es`)** ou **Detecção Automática (`auto`)**.
* **Interface Personalizável:** Ajuste ao vivo do tamanho (`36 dp` a `84 dp`) e da opacidade (`20%` a `100%`) do botão.

### 📲 Instalação (APK)

1. Acesse **[Releases](https://github.com/paulohcprado/canarinho/releases)** e baixe o arquivo `Canarinho-v1.0-arm64.apk`.
2. Instale o APK no aparelho Android (`arm64-v8a`, Android 8.0+).
3. **Android 13+ (Configuração Restrita):** Abra **Configurações → Aplicativos → Canarinho**, toque no menu **⋮** e selecione **Permitir configurações restritas**.
4. Abra o **Canarinho**, conceda as permissões de **Microfone**, **Armazenamento** e **Acessibilidade**, escolha o modelo (**Small** ou **Turbo**) e toque em **Baixar Modelo Selecionado**.

### 🛠️ Compilação

```bash
git clone https://github.com/paulohcprado/canarinho.git
cd canarinho
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
