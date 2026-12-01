# 📝 Changelog

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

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
