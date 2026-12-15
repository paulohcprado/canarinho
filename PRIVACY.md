# 🔒 Privacy by Design — Cultura e Manifesto / Culture & Manifesto

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

No **Canarinho** (`org.canarinho.voice`), privacidade não é um recurso opcional nem um aviso jurídico escondido — ela é o **alicerce arquitetural** desde a primeira linha de código.

### O que é *Privacy by Design*?

**Privacy by Design** (*“privacidade desde a concepção”*) é a prática de incorporar a proteção de dados pessoais e a privacidade desde o início de qualquer projeto, sistema, produto ou processo, em vez de adicioná-las apenas depois de prontos.

O conceito foi criado na década de 1990 por **Ann Cavoukian** e serve de base para legislações modernas de proteção de dados, como a **LGPD** (no Brasil) e o **GDPR** (na Europa).

### Os 7 Princípios Fundamentais aplicados no Canarinho

| # | Princípio | Definição | Como o Canarinho aplica na prática |
|---|---|---|---|
| **1** | **Proativo e não reativo** | Previne riscos à privacidade antes que problemas aconteçam. | Removemos `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`), acesso amplo a arquivos (`MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`) e backup em nuvem (`allowBackup="false"`), garantindo segurança e convivência total com bancos, aplicativos financeiros, carteiras de criptomoedas, sistemas corporativos (e-mail e colaboração no trabalho) e apps particulares — protegidos por guardrails automáticos no CI. |
| **2** | **Privacidade como padrão (*Privacy by Default*)** | Protege os dados automaticamente sem exigir que o usuário altere configurações. | Desde o primeiro uso, 100% da transcrição e da revisão contextual roda **offline no aparelho**, sem conta, sem login, sem telemetria e sem backup automático em nuvem. |
| **3** | **Privacidade incorporada ao design** | Faz parte da estrutura do produto, não de um ajuste externo. | Toda a inferência (`Parakeet TDT` / `Whisper INT8` via Sherpa-ONNX e `Gemma 4 E2B-E4B` / `Qwen 2.5` via MediaPipe) é local com modelos em `context.getExternalFilesDir("models")`, tráfego estritamente **HTTPS** (`network_security_config.xml`), receptores privados (`RECEIVER_NOT_EXPORTED`) e campo de contexto isolado de autofill (`importantForAutofill="no"`). |
| **4** | **Funcionalidade total (soma positiva)** | Busca atender aos objetivos do produto e proteger a privacidade ao mesmo tempo, sem abrir mão de nenhum dos dois. | Alto desempenho em ditado, suporte nativo em **Português, Inglês e Espanhol**, falas longas sem corte (1 min, 5 min+), espectro real a 60 FPS e correção contextual local **sem sacrificar segurança**. |
| **5** | **Segurança de ponta a ponta** | Protege os dados durante todo o ciclo de vida, da coleta ao descarte. | O áudio PCM fica exclusivamente em memória volátil (`ShortArray` em RAM) durante a gravação e é imediatamente limpo após transcrever; nenhum arquivo de áudio oculto é gravado em disco e `data_extraction_rules.xml` bloqueia extrações em nuvem. |
| **6** | **Visibilidade e transparência** | Deixa claro para o usuário como e por que os dados são tratados. | Código **100% aberto sob Licença MIT** no GitHub, política de segurança ([SECURITY.md](./SECURITY.md)), CodeQL, Dependabot, Secret Scanning, permissões mínimas e indicadores visuais claros (`0%` → `100%`). |
| **7** | **Respeito pela privacidade do usuário** | Coloca os interesses e o controle do titular dos dados em primeiro lugar. | Você controla idioma, microfone, botão flutuante (toque longo de 1 s ou Configurações Rápidas), modelos, IA contextual, início após reinício e consumo de dados móveis (confirmação dupla 2x + fila *Aguardar Wi-Fi*). |

### Inteligência Artificial não é a vilã — importa *como* ela é usada

O Canarinho nasceu da inconformidade com um modelo de mercado em que o usuário **paga assinaturas mensais** por apps que escutam sua voz continuamente, rastreiam seu comportamento, enriquecem novas bases de dados comerciais com suas falas e ainda **encerram seu acesso** se a assinatura deixar de ser renovada.

Não somos contra a Inteligência Artificial — nós mesmos utilizamos modelos abertos de IA. A diferença é **como** ela é aplicada: localmente no seu hardware, sem extrair dados, sem alimentar servidores terceiros e sempre sob seu controle.

### Banco de Dados Local de Aprendizado Adaptativo (`canarinho_adaptive_ml.db`)
- **O que grava:** exclusivamente padrões compactos de correção textual (`learned_corrections`), frequência de vocabulário (`learned_vocabulary`) e métricas numéricas de desempenho por thread/modelo (`perf_profiles`).
- **O que NUNCA grava:** nenhum arquivo de áudio, gravação de voz, senha, identificador de conta ou telemetria externa.
- **Controle total do usuário:** possui chave **Liga/Desliga**, **limite máximo configurável** (`2 MB` a `50 MB`) com poda automática LFU + decaimento temporal + `VACUUM`, botão **Limpar Base Local** e exclusão obrigatória de backups em nuvem (`allowBackup="false"`, `data_extraction_rules.xml`).
- **Backup criptografado sob demanda (`.canarinhodb`):** usa **AES-256-GCM + PBKDF2-HMAC-SHA256 (100.000 iterações)** com senha definida por você e *salt*/IV aleatórios via Storage Access Framework (zero permissão de armazenamento).
- **Verificação automatizada:** **38 testes unitários e integrados** (incluindo SQLite real via Robolectric, hotwords do Parakeet, histórico local, deduplicação, *reflow* de parágrafos e detecção de rolagem do leitor de tela) validam a criptografia, a poda sob limite, o botão liga/desliga e os guardrails de privacidade em todo Pull Request no GitHub Actions.

### Permissões do Android e finalidade exata

- `RECORD_AUDIO`: captura a voz apenas enquanto você inicia a gravação.
- `SYSTEM_ALERT_WINDOW`: exibe o botão flutuante sob demanda sem ler conteúdo de outros apps.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE`: mantém a captura de áudio funcional no Android 11+ com notificação transparente enquanto a pílula está ativa.
- `FOREGROUND_SERVICE_MEDIA_PROJECTION` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: usados **apenas sob demanda** quando você segura a pílula para ler a tela (captura pontual de 1 frame em RAM via consentimento do sistema, respeitando `FLAG_SECURE` de apps bancários e apagando o frame imediatamente após o OCR offline) ou ao ouvir textos/prints compartilhados em voz alta.
- `INTERNET`: usada **exclusivamente via HTTPS** quando você escolhe baixar modelos abertos do Hugging Face. Nenhum dado pessoal ou áudio é enviado.
- `ACCESS_NETWORK_STATE`: permissão normal usada **exclusivamente** para detectar se o aparelho está em Wi-Fi ilimitado ou dados móveis antes de baixar modelos, permitindo o aviso em 2 confirmações e a fila automática de espera por Wi-Fi.
- `RECEIVE_BOOT_COMPLETED`: usada apenas quando você mantém ativa a opção de iniciar a pílula 1 minuto após reiniciar o aparelho.
- `VIBRATE`: retorno tátil discreto ao iniciar/finalizar gravação.

---

## 🇺🇸 English

> **“No high-performance application should ever come above security. That is our culture and our vanguard.”**

In **Canarinho** (`org.canarinho.voice`), privacy is neither an afterthought nor fine print — it is the **architectural foundation** from line one.

### What is *Privacy by Design*?

**Privacy by Design** is the engineering practice of embedding personal data protection and privacy into systems, products, and processes from inception rather than adding them later. Coined in the 1990s by **Ann Cavoukian**, it underpins modern data protection laws including **LGPD** (Brazil) and **GDPR** (Europe).

### How Canarinho Implements the 7 Foundational Principles

| # | Principle | Definition | How Canarinho Implements It |
|---|---|---|---|
| **1** | **Proactive not reactive** | Prevents privacy risks before harm occurs. | Removes `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`), broad storage permissions (`MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`), and cloud backup (`allowBackup="false"`), ensuring safe coexistence with banking apps, financial/crypto wallets, security apps, corporate email/collaboration suites, and personal apps — enforced by automated CI guardrails. |
| **2** | **Privacy as the default (*Privacy by Default*)** | Protects data automatically without requiring user configuration. | 100% offline speech and contextual inference from first launch — no account, no login, no telemetry, no cloud backup. |
| **3** | **Privacy embedded into design** | Built into the system architecture, not bolted on. | On-device inference (`Parakeet TDT` / `Whisper INT8` via Sherpa-ONNX and `Gemma 4 E2B-E4B` / `Qwen 2.5` via MediaPipe) in `context.getExternalFilesDir("models")`, strict **HTTPS-only** (`network_security_config.xml`), non-exported internal receivers (`RECEIVER_NOT_EXPORTED`), and autofill-exempt personal vocabulary (`importantForAutofill="no"`). |
| **4** | **Full functionality (positive-sum)** | Delivers both performance and privacy without trade-offs. | High-accuracy dictation in **Portuguese, English, and Spanish**, unlimited-length recording (1 min, 5 min+), real 60 FPS voice spectrum, and contextual refinement **alongside** strict security. |
| **5** | **End-to-end security** | Protects data across its full lifecycle from collection to disposal. | PCM audio resides solely in volatile RAM (`ShortArray`) during recording and is wiped immediately afterward; `data_extraction_rules.xml` blocks cloud backup and device transfer extraction. |
| **6** | **Visibility and transparency** | Keeps data handling open and verifiable. | **100% open-source under the MIT License** on GitHub, [SECURITY.md](./SECURITY.md), CodeQL SAST, Dependabot, Secret Scanning, minimal permissions, and live visual feedback (`0%` → `100%`). |
| **7** | **Respect for user privacy** | Keeps the user in full control. | You control language, microphone, floating pill (1 s long-press or Quick Settings tile), models, contextual AI, post-reboot auto-start, and mobile data (2-step confirmation + Wait-for-Wi-Fi queue). |

### AI Is Not the Villain — What Matters Is *How* It Is Used

Canarinho was born from refusing to pay monthly subscriptions for apps that constantly track users, listen to their voices, enrich third-party commercial datasets, and revoke access the moment a subscription lapses. We embrace open-source AI — running **100% on your own device**, strictly in service of you.

### Local Adaptive Learning Database (`canarinho_adaptive_ml.db`)
- **What is stored:** strictly compact text correction patterns (`learned_corrections`), personal vocabulary frequency (`learned_vocabulary`), and numeric thread/model performance profiles (`perf_profiles`).
- **What is NEVER stored:** zero audio files, zero voice recordings, zero credentials, and zero telemetry.
- **Full user control:** dedicated **ON/OFF toggle**, configurable **max DB size** (`2 MB` – `50 MB`) with automatic LFU + time-decay pruning + `VACUUM`, **Clear Local Database** button, and mandatory exclusion from cloud backups (`allowBackup="false"`, `data_extraction_rules.xml`).
- **On-demand encrypted backup (`.canarinhodb`):** authenticated **AES-256-GCM + PBKDF2-HMAC-SHA256 (100,000 iterations)** with random salt/IV via Android SAF (zero storage permissions).
- **Automated verification:** **38 unit and integration tests** (including real SQLite via Robolectric, Parakeet hotwords, local history, scroll-overlap deduplication, OCR paragraph reflow, and scroll-change detection) continuously verify encryption, bounded LFU pruning, ON/OFF isolation, and manifest privacy guardrails on every Pull Request in GitHub Actions.

### Android Permissions Explained

- `RECORD_AUDIO`: captures audio strictly while you are recording.
- `SYSTEM_ALERT_WINDOW`: renders the on-demand floating pill without reading content from any other app.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE`: keeps microphone recording reliable on Android 11+ with a visible notification while the pill is active.
- `FOREGROUND_SERVICE_MEDIA_PROJECTION` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: used **strictly on demand** when you hold the pill to read the screen aloud (one-frame RAM-only capture via Android's consent dialog, automatically respecting banking `FLAG_SECURE` and wiping the frame right after offline OCR) or when listening to shared text/scrolling screenshots.
- `INTERNET`: used **solely over HTTPS** when you explicitly download open-source models from Hugging Face. No audio or personal data is ever transmitted.
- `ACCESS_NETWORK_STATE`: normal permission used **strictly** to check unmetered Wi-Fi vs. cellular/metered networks before downloading models, powering the 2-step mobile data warning and Wait-for-Wi-Fi queue.
- `RECEIVE_BOOT_COMPLETED`: used only if you keep the 1-minute post-reboot auto-start toggle enabled.
- `VIBRATE`: subtle haptic feedback when starting/stopping dictation.
