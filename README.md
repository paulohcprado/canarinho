# 🐤 Canarinho — Ditado por Voz 100% Offline com *Privacy by Design*

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64)-3DDC84?logo=android&logoColor=white)](https://github.com/paulohcprado/canarinho)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Privacy by Design](https://img.shields.io/badge/Culture-Privacy%20by%20Design-00C853)](./PRIVACY.md)
[![Sherpa-ONNX](https://img.shields.io/badge/Engine-Sherpa--ONNX%20%2B%20Whisper-FF6D00)](https://github.com/k2-fsa/sherpa-onnx)
[![MediaPipe](https://img.shields.io/badge/Context%20AI-Qwen%202.5%20%2B%20MediaPipe-4285F4)](https://huggingface.co/litert-community)
[![Pre-release](https://img.shields.io/badge/Pre--release-v0.11--alpha-FFD600)](https://github.com/paulohcprado/canarinho/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](./LICENSE)

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english) | [🔒 Privacy by Design](./PRIVACY.md) | [📖 Wiki](https://github.com/paulohcprado/canarinho/wiki) | [🤝 Contribuir](./CONTRIBUTING.md) | [📝 Changelog](./CHANGELOG.md)

---

## 🇧🇷 Português

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

**Canarinho** é um aplicativo de produtividade e ditado por voz **100% local, offline, gratuito e de código aberto** para Android, projetado desde a sua fundação sob os pilares de **Privacy by Design**. Utiliza modelos **OpenAI Whisper (INT8)** via **Sherpa-ONNX** e um **Corretor Contextual Offline (Qwen 2.5 via MediaPipe LiteRT)** rodando integralmente no seu celular.

> **Status atual: `v0.11-alpha` (Pré-lançamento / Alpha)**

### 🔒 Nossa Cultura e Vanguarda: *Privacy by Design*

**Privacy by Design** (*“privacidade desde a concepção”*), conceito criado na década de 1990 por **Ann Cavoukian** e base da **LGPD** (Brasil) e do **GDPR** (Europa), consiste em incorporar a proteção de dados e a privacidade desde o início do design do sistema — e não como remendo posterior.

No Canarinho, os **7 princípios fundamentais** estão presentes diretamente no código (veja o manifesto completo em [PRIVACY.md](./PRIVACY.md)):

1. **Proativo e não reativo:** removemos `AccessibilityService` e acesso amplo ao armazenamento antes de expor o usuário a riscos ou bloqueios em apps bancários (como o Nubank).
2. **Privacidade como padrão (*Privacy by Default*):** tudo funciona 100% offline desde o primeiro segundo, sem login, sem contas e sem telemetria.
3. **Privacidade incorporada ao design:** toda a inferência de voz e contexto é local, com modelos isolados em `context.getExternalFilesDir("models")`.
4. **Funcionalidade total (soma positiva):** alto desempenho em português, falas longas sem corte e espectro real a 60 FPS **junto** com segurança máxima.
5. **Segurança de ponta a ponta:** áudio mantido apenas em RAM durante a captura e descartado logo após a transcrição.
6. **Visibilidade e transparência:** código aberto e auditável sob Licença MIT, com indicadores visuais claros de escuta e processamento (`0%` → `100%`).
7. **Respeito pela privacidade do usuário:** você controla totalmente microfone, pílula flutuante, modelos, início no boot e IA contextual.

### 💚 Por que o Canarinho sempre será Gratuito e Código Aberto?

Inspirado pela cultura do **software livre**, do **Linux** e da comunidade open-source, o Canarinho é distribuído sob a **[Licença MIT](./LICENSE)** e **sempre será gratuito e aberto**. Privacidade real exige código transparente e auditável por qualquer pessoa — sem assinaturas, sem anúncios e sem venda de dados.

Quer ajudar a evoluir o projeto? Entre em contato ou participe pelos nossos canais oficiais no GitHub ([Issues](https://github.com/paulohcprado/canarinho/issues), [Pull Requests](https://github.com/paulohcprado/canarinho/pulls) e [Guia de Contribuição](./CONTRIBUTING.md)).

### ✨ Principais Funcionalidades (`v0.11-alpha`)

- **Interface em 4 Abas no App (`Início`, `Modelos`, `Dúvidas`, `Sobre`):**
  - **Início:** painel de controle do botão flutuante, início após reinício, status do sistema e card **Última Transcrição** com botões **Copiar** e **Enviar**.
  - **Modelos:** permissões mínimas, seleção/download dos modelos Whisper e Qwen 2.5, contexto pessoal, idioma e aparência da pílula.
  - **Dúvidas:** perguntas frequentes e suporte direto conectado ao [GitHub Issues](https://github.com/paulohcprado/canarinho/issues) e à [Wiki](https://github.com/paulohcprado/canarinho/wiki).
  - **Sobre:** história do projeto, manifesto *Privacy by Design*, compromisso open-source e canais de contribuição.
- **Zero Acessibilidade & 100% Compatível com Apps Bancários:** sem `BIND_ACCESSIBILITY_SERVICE`, sem `MANAGE_EXTERNAL_STORAGE` e assinado com certificado próprio de release (`v2`/`v3`).
- **Botão Flutuante Sob Demanda + Início Automático no Boot (`BootReceiver`):**
  - Usa apenas `SYSTEM_ALERT_WINDOW`, sem interferir no Gboard ou Teclado Samsung.
  - Ative/oculte no app, no bloco **Pílula Canarinho** nas Configurações Rápidas ou **segurando a pílula por ~1 segundo**.
  - Reabre automaticamente **1 minuto (60 s)** após reiniciar o celular (opcional).
  - Copia automaticamente para a área de transferência e mostra um chip flutuante rápido com **Copiar** e **Enviar**.
- **Falas Longas Sem Corte (1 min, 5 min+):** gravação em chunks primitivos (`ShortArray`) e divisão inteligente em pausas naturais de até 26 s (contornando o limite de 30 s do Whisper), com `max_tokens_per_second = 24`.
- **Espectro de Voz Real a 60 FPS:** 7 bandas de frequência da voz humana (Goertzel + janela de Hann + *noise gate* adaptativo + seguidor de pico).
- **Anel de Progresso com Porcentagem (`0%` → `100%`):** acompanha ao vivo tanto o Whisper quanto a revisão contextual.
- **Corretor Contextual Offline com IA Local (`Qwen 2.5` + Trava de Fidelidade):** modelos **Qwen 2.5 0.5B (~521 MB)** ou **1.5B (~1.5 GB)** via MediaPipe em sessão determinística (`topK = 1`, `temperature = 0.05`) com trava matemática de fidelidade + **Contexto / Termos Pessoais**.
- **Modelos Whisper INT8 + Modo Híbrido (`Small` + `Turbo`):** salvos em `context.getExternalFilesDir("models")`, com **Whisper Turbo** recomendado para português.
- **Teclado de Voz Opcional (`CanarinhoInputMethodService`):** inserção direta via `commitText()` quando desejado.

### 📲 Instalação (`v0.11-alpha` Pré-release)

1. Baixe **`Canarinho-v0.11-alpha-arm64.apk`** na aba **[Releases](https://github.com/paulohcprado/canarinho/releases)**.
2. Instale no seu aparelho Android (`arm64-v8a`, Android 8.0+).
3. Conceda apenas **Microfone** e **Sobreposição** na aba **Modelos**, baixe o **Whisper Turbo INT8** (e opcionalmente o **Qwen 2.5**) e ative o **Botão Flutuante**.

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

**Canarinho** is a **100% offline, free, and open-source** voice-to-text Android app built on **Privacy by Design** (Ann Cavoukian's 7 foundational principles, the foundation of LGPD and GDPR). Powered by **OpenAI Whisper (INT8)** via **Sherpa-ONNX** and optional on-device contextual proofreading (**Qwen 2.5** via **MediaPipe LiteRT**).

- **Privacy by Design & Banking-App Safe:** Zero `AccessibilityService`, zero `MANAGE_EXTERNAL_STORAGE`, signed release APK (`v2`/`v3`), and audio kept solely in volatile RAM during transcription.
- **4-Tab Material 3 App:** **Home** (floating pill toggle, 1-min boot auto-start, last transcription with Copy/Send), **Models** (Whisper Turbo/Small/Hybrid, Qwen 2.5 contextual refiner, custom vocabulary, language & appearance), **Help/Support** (FAQ + direct GitHub Issues & Wiki links), and **About** (story, Privacy by Design manifesto, why it will always remain free & open-source under MIT/Linux values, and GitHub contribution channels).
- **Unlimited-Length Speech & Live Progress:** Smart pause-aware 26 s chunking (bypassing Whisper's 30 s limit), real 7-band 60 FPS Goertzel voice spectrum, and live `0%` → `100%` circular progress indicator.

Read our full manifesto in [PRIVACY.md](./PRIVACY.md), explore the [Wiki](https://github.com/paulohcprado/canarinho/wiki), download the pre-release APK from [Releases](https://github.com/paulohcprado/canarinho/releases), or contribute via [GitHub Issues](https://github.com/paulohcprado/canarinho/issues) and [Pull Requests](https://github.com/paulohcprado/canarinho/pulls).
