# 📝 Changelog

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

### [0.11-alpha] — Pré-release (2026-11-30)

#### Adicionado
- **Identificador de pacote padrão open-source (`org.canarinho.voice`):** desvinculado de qualquer nome pessoal, seguindo a convenção de mercado de projetos abertos Android.
- **Interface em 4 abas (`Início`, `Modelos`, `Dúvidas`, `Sobre`):**
  - **Início:** painel principal com manifesto *Privacy by Design*, controle do botão flutuante, início no boot (1 min), resumo de status e card **Última Transcrição** (Copiar / Enviar).
  - **Modelos:** permissões mínimas, Whisper Small/Turbo/Híbrido, Corretor IA local (Qwen 2.5), contexto pessoal, idioma e aparência.
  - **Dúvidas e Suporte:** FAQ completo + links diretos para [GitHub Issues](https://github.com/paulohcprado/canarinho/issues), relato de bugs e Wiki.
  - **Sobre e Manifesto:** história de um inconformado, os 7 princípios de *Privacy by Design* (Ann Cavoukian / LGPD / GDPR), postura equilibrada sobre IA, por que sempre será gratuito e aberto (cultura Linux / Licença MIT) e canais de contribuição no GitHub.
- **Documentação bilíngue (PT-BR e EN):** `README.md`, `PRIVACY.md`, `CONTRIBUTING.md`, `CHANGELOG.md`, `LICENSE` (MIT), templates do GitHub e Wiki completa.
- **Botão Flutuante Sob Demanda (`FloatingPillService` + `CanarinhoTileService`):** usa apenas `SYSTEM_ALERT_WINDOW`, sem Acessibilidade e sem interferir no teclado padrão; oculte segurando por ~1 s ou pelo bloco **Pílula Canarinho** nas Configurações Rápidas.
- **Inicialização automática após reiniciar (`BootReceiver`):** reativa a pílula com **atraso de 1 minuto (60 s)** após `BOOT_COMPLETED` / `QUICKBOOT_POWERON`, controlável por chave na tela inicial.
- **Fluxo Copiar + Enviar:** cópia automática para a área de transferência, card **Última Transcrição** e chip flutuante com botões **Copiar** e **Enviar**.
- **Falas longas sem corte (1 min, 5 min+):** chunks primitivos (`ShortArray`) e divisão inteligente em pausas naturais de até 26 s (contornando o limite de 30 s do Whisper), com `max_tokens_per_second = 24`.
- **Espectro de voz real a 60 FPS (`EqualizerView` + `PcmAudioRecorder`):** analisador Goertzel de 7 bandas da voz humana (160 Hz – 3600 Hz) com janela de Hann, *noise gate* adaptativo e seguidor de pico.
- **Anel de progresso com porcentagem real (`ProcessingProgressView`):** acompanha ao vivo (`0%` → `100%`) o Whisper e a revisão contextual.
- **Corretor Contextual Offline (`TextRefinerEngine` + MediaPipe):** suporte a **Qwen 2.5 0.5B / 1.5B INT8** com `LlmInferenceSession` determinístico (`topK = 1`, `temperature = 0.05`), trava matemática de fidelidade e **Contexto / Termos Pessoais**.
- **Modo Automático / Híbrido (`Small` + `Turbo`)**, **Teclado de Voz opcional (`CanarinhoInputMethodService`)**, assinatura de release (`v2`/`v3`) e suporte Android 15+ *edge-to-edge* (`WindowInsets`).

#### Removido
- `FlowAccessibilityService` e permissão `BIND_ACCESSIBILITY_SERVICE` (garantindo compatibilidade com bancos, carteiras financeiras/cripto, ferramentas corporativas de trabalho e qualquer app pessoal).
- `MANAGE_EXTERNAL_STORAGE` e `READ_EXTERNAL_STORAGE` (modelos migrados para `context.getExternalFilesDir("models")`).

---

## 🇺🇸 English

### [0.11-alpha] — Pre-release (2026-11-30)

#### Added
- **Open-source standard package ID (`org.canarinho.voice`):** decoupled from any personal name, following standard open-source Android conventions.
- **4-Tab Material 3 UI (`Home`, `Models`, `Help`, `About`):** Privacy by Design dashboard, model/AI configuration, FAQ + direct [GitHub Issues](https://github.com/paulohcprado/canarinho/issues) support, and About/Manifesto screen with story, open-source commitment, and GitHub contribution channels.
- **Bilingual Documentation (PT-BR & EN):** `README.md`, `PRIVACY.md`, `CONTRIBUTING.md`, `CHANGELOG.md`, `LICENSE` (MIT), GitHub templates, and full Wiki.
- **On-Demand Floating Pill (`FloatingPillService` + `CanarinhoTileService`):** uses only `SYSTEM_ALERT_WINDOW`, zero Accessibility, never dismisses your default keyboard; long-press (~1 s) or use Quick Settings to hide.
- **1-Minute Post-Reboot Auto-Start (`BootReceiver`):** schedules pill reactivation 60 seconds after `BOOT_COMPLETED` / `QUICKBOOT_POWERON`, configurable on the Home screen.
- **Copy + Send Workflow:** automatic clipboard copy, **Last Transcription** card, and temporary floating chip with **Copy** and **Send** actions.
- **Unlimited-Length Speech (1 min, 5 min+):** primitive `ShortArray` buffering + pause-aware ≤ 26 s chunking (bypassing Whisper's 30 s limit) and `max_tokens_per_second = 24`.
- **Real 60 FPS Voice Spectrum (`EqualizerView` + `PcmAudioRecorder`):** 7-band human-voice Goertzel filter bank with Hann windowing, adaptive noise gate, and peak follower.
- **Live Percentage Progress Ring (`ProcessingProgressView`):** real-time `0%` → `100%` progress tracking.
- **On-Device Contextual AI Refiner (`TextRefinerEngine` + MediaPipe):** optional **Qwen 2.5 0.5B / 1.5B INT8** with deterministic `LlmInferenceSession` (`topK = 1`, `temperature = 0.05`), mathematical faithfulness guard, and personal vocabulary context.
- **Hybrid Auto Mode (`Small` + `Turbo`)**, optional **Voice Keyboard IME (`CanarinhoInputMethodService`)**, release signing (`v2`/`v3`), and Android 15+ edge-to-edge `WindowInsets`.

#### Removed
- `FlowAccessibilityService` and `BIND_ACCESSIBILITY_SERVICE` (ensuring full compatibility with banking apps, financial/crypto wallets, enterprise work/collaboration apps, and personal apps).
- `MANAGE_EXTERNAL_STORAGE` and `READ_EXTERNAL_STORAGE` (models migrated to app-scoped `context.getExternalFilesDir("models")`).
