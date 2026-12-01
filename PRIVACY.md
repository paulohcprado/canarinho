# 🔒 Privacy by Design — Cultura e Manifesto / Culture & Manifesto

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

No **Canarinho**, privacidade não é um recurso opcional nem um aviso jurídico escondido — ela é o **alicerce arquitetural** desde a primeira linha de código.

### O que é *Privacy by Design*?

**Privacy by Design** (*“privacidade desde a concepção”*) é a prática de incorporar a proteção de dados pessoais e a privacidade desde o início de qualquer projeto, sistema, produto ou processo, em vez de adicioná-las apenas depois de prontos.

O conceito foi criado na década de 1990 por **Ann Cavoukian** e serve de base para legislações modernas de proteção de dados, como a **LGPD** (no Brasil) e o **GDPR** (na Europa).

### Os 7 Princípios Fundamentais aplicados no Canarinho

| # | Princípio | Definição | Como o Canarinho aplica na prática |
|---|---|---|---|
| **1** | **Proativo e não reativo** | Previne riscos à privacidade antes que problemas aconteçam. | Removemos completamente `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`) e acesso amplo a arquivos (`MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`), garantindo segurança e convivência total com bancos, aplicativos financeiros, carteiras de criptomoedas, sistemas corporativos (e-mail e colaboração no trabalho) e apps particulares. |
| **2** | **Privacidade como padrão (*Privacy by Default*)** | Protege os dados automaticamente sem exigir que o usuário altere configurações. | Desde o primeiro uso, 100% da transcrição e da revisão contextual roda **offline no aparelho**, sem conta, sem login, sem telemetria e sem envio de voz. |
| **3** | **Privacidade incorporada ao design** | Faz parte da estrutura do produto, não de um ajuste externo. | Toda a inferência (Whisper INT8 via Sherpa-ONNX e Qwen 2.5 via MediaPipe) é embarcada na arquitetura local, com modelos isolados em `context.getExternalFilesDir("models")`. |
| **4** | **Funcionalidade total (soma positiva)** | Busca atender aos objetivos do produto e proteger a privacidade ao mesmo tempo, sem abrir mão de nenhum dos dois. | Alto desempenho em ditado, falas longas sem corte (1 min, 5 min+), espectro real a 60 FPS e correção contextual local **sem sacrificar segurança**. |
| **5** | **Segurança de ponta a ponta** | Protege os dados durante todo o ciclo de vida, da coleta ao descarte. | O áudio PCM fica exclusivamente em memória volátil (`ShortArray` em RAM) durante a gravação e é imediatamente limpo após transcrever; nenhum arquivo de áudio oculto é gravado em disco. |
| **6** | **Visibilidade e transparência** | Deixa claro para o usuário como e por que os dados são tratados. | Código **100% aberto sob Licença MIT** no GitHub, permissões mínimas e indicadores visuais claros de escuta (espectro real) e processamento (`0%` → `100%`). |
| **7** | **Respeito pela privacidade do usuário** | Coloca os interesses e o controle do titular dos dados em primeiro lugar. | Você controla quando ativar ou ocultar o botão flutuante (toque longo de 1 s ou Configurações Rápidas), quais modelos instalar, se usa IA contextual e se ativa o início após reinício. |

### Inteligência Artificial não é a vilã — importa *como* ela é usada

O Canarinho nasceu da inconformidade com um modelo de mercado em que o usuário **paga assinaturas mensais** por apps que escutam sua voz continuamente, rastreiam seu comportamento, enriquecem novas bases de dados comerciais com suas falas e ainda **encerram seu acesso** se a assinatura deixar de ser renovada.

Não somos contra a Inteligência Artificial — nós mesmos utilizamos modelos abertos de IA. A diferença é **como** ela é aplicada: localmente no seu hardware, sem extrair dados, sem alimentar servidores terceiros e sempre sob seu controle.

### Permissões do Android e finalidade exata

- `RECORD_AUDIO`: captura a voz apenas enquanto você inicia a gravação.
- `SYSTEM_ALERT_WINDOW`: exibe o botão flutuante sob demanda sem ler conteúdo de outros apps.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE`: mantém a captura de áudio funcional no Android 11+ com notificação transparente enquanto a pílula está ativa.
- `INTERNET`: usada **exclusivamente** quando você escolhe baixar modelos abertos do Hugging Face. Nenhum dado pessoal ou áudio é enviado.
- `RECEIVE_BOOT_COMPLETED`: usada apenas quando você mantém ativa a opção de iniciar a pílula 1 minuto após reiniciar o aparelho.
- `VIBRATE`: retorno tátil discreto ao iniciar/finalizar gravação.

---

## 🇺🇸 English

> **“No high-performance application should ever come above security. That is our culture and our vanguard.”**

In **Canarinho**, privacy is neither an afterthought nor fine print — it is the **architectural foundation** from line one.

### What is *Privacy by Design*?

**Privacy by Design** is the engineering practice of embedding personal data protection and privacy into systems, products, and processes from inception rather than adding them later. Coined in the 1990s by **Ann Cavoukian**, it underpins modern data protection laws including **LGPD** (Brazil) and **GDPR** (Europe).

### How Canarinho Implements the 7 Foundational Principles

| # | Principle | Definition | How Canarinho Implements It |
|---|---|---|---|
| **1** | **Proactive not reactive** | Prevents privacy risks before harm occurs. | Completely removes `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`) and broad storage permissions (`MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`), ensuring safe coexistence with banking apps, financial/crypto wallets, security apps, corporate email/collaboration suites, and any personal app. |
| **2** | **Privacy as the default (*Privacy by Default*)** | Protects data automatically without requiring user configuration. | 100% offline speech and contextual inference from first launch — no account, no login, no telemetry, zero cloud audio transmission. |
| **3** | **Privacy embedded into design** | Built into the system architecture, not bolted on. | Local inference engines (Whisper INT8 via Sherpa-ONNX and Qwen 2.5 via MediaPipe) run natively on-device with models stored in app-scoped `context.getExternalFilesDir("models")`. |
| **4** | **Full functionality (positive-sum)** | Delivers both performance and privacy without trade-offs. | High-accuracy dictation, unlimited-length recording (1 min, 5 min+), real 60 FPS voice spectrum, and contextual refinement **alongside** strict security. |
| **5** | **End-to-end security** | Protects data across its full lifecycle from collection to disposal. | PCM audio resides solely in volatile RAM (`ShortArray`) during recording and is wiped immediately after transcription; no hidden audio files are ever written to disk. |
| **6** | **Visibility and transparency** | Keeps data handling open and verifiable. | **100% open-source under the MIT License** on GitHub, minimal permissions, and clear visual feedback for active listening and processing (`0%` → `100%`). |
| **7** | **Respect for user privacy** | Keeps the user in full control. | You decide when the floating pill is visible or hidden (1 s long-press or Quick Settings tile), which models to download, whether to run contextual AI, and whether to auto-start after reboot. |

### AI Is Not the Villain — What Matters Is *How* It Is Used

Canarinho was born from refusing to pay monthly subscriptions for apps that constantly track users, listen to their voices, enrich third-party commercial datasets, and revoke access the moment a subscription lapses. We embrace open-source AI — running **100% on your own device**, strictly in service of you.

### Android Permissions Explained

- `RECORD_AUDIO`: captures audio strictly while you are recording.
- `SYSTEM_ALERT_WINDOW`: renders the on-demand floating pill without reading content from any other app.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE`: keeps microphone recording reliable on Android 11+ with a visible notification while the pill is active.
- `INTERNET`: used **solely** when you explicitly download open-source models from Hugging Face. No audio or personal data is ever transmitted.
- `RECEIVE_BOOT_COMPLETED`: used only if you keep the 1-minute post-reboot auto-start toggle enabled.
- `VIBRATE`: subtle haptic feedback when starting/stopping dictation.
