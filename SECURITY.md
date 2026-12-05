# 🛡️ Política de Segurança / Security Policy

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

A segurança e a privacidade (**Privacy by Design**) são pilares inegociáveis do **Canarinho** (`org.canarinho.voice`). Agradecemos imensamente a pesquisadores, desenvolvedores e usuários que ajudam a manter o projeto seguro.

### Versões suportadas

| Versão | Suporte de Segurança |
|---|---|
| `0.13-alpha` (branch `main`) | ✅ Suportada |
| `0.12-alpha` e anteriores | ❌ Não suportadas |

### Como relatar uma vulnerabilidade

**Por favor, não abra uma Issue pública** para falhas de segurança ou privacidade que ainda não tenham sido corrigidas.

1. Utilize o canal oficial de **[Private Vulnerability Reporting (Relato Privado de Vulnerabilidade)](https://github.com/paulohcprado/canarinho/security/advisories/new)** na aba **Security** deste repositório.
2. Inclua, sempre que possível:
   - Descrição clara do risco ou comportamento inesperado;
   - Passos para reproduzir;
   - Versão do app (`versionName`/`versionCode`) e versão do Android;
   - Eventual sugestão de mitigação.

### Compromisso de resposta e divulgação responsável
- **Confirmação inicial:** em até 72 horas.
- **Avaliação e correção:** prioridade máxima para qualquer falha envolvendo microfone, permissões, armazenamento de modelos, tráfego de rede ou integridade de assinatura do APK.
- **Transparência:** após a correção ser publicada, divulgaremos um *Security Advisory* transparente creditando quem reportou (se desejar).

### Garantias arquiteturais e controles automatizados de segurança
- **Zero Acessibilidade:** nunca solicitamos `BIND_ACCESSIBILITY_SERVICE`.
- **Zero Armazenamento Amplo:** nunca solicitamos `MANAGE_EXTERNAL_STORAGE` ou `READ_EXTERNAL_STORAGE`.
- **Zero Backup em Nuvem:** `android:allowBackup="false"` com regras explícitas de exclusão em `data_extraction_rules.xml` e `backup_rules.xml`.
- **Tráfego Estritamente HTTPS:** `network_security_config.xml` com `cleartextTrafficPermitted="false"` em todo o app.
- **Isolamento de Componentes:** broadcasts internos registrados com `ContextCompat.RECEIVER_NOT_EXPORTED` e campo de contexto pessoal marcado com `importantForAutofill="no"`.
- **Permissão `ACCESS_NETWORK_STATE`:** usada exclusivamente para verificar se o dispositivo está em Wi-Fi ilimitado ou dados móveis antes de baixar modelos (acionando confirmação dupla 2x e opção *Aguardar Wi-Fi*).
- **Zero telemetria e zero envio de áudio:** o microfone é processado exclusivamente em memória RAM local e descartado após a transcrição.
- **Banco Adaptativo Local Criptografável:** o banco SQLite `canarinho_adaptive_ml.db` guarda apenas padrões de texto e métricas numéricas (nunca áudio), fica excluído de backups em nuvem (`allowBackup="false"`), pode ser desligado ou limpo a qualquer momento, e exportações `.canarinhodb` usam **AES-256-GCM + PBKDF2-HMAC-SHA256 (100.000 iterações)** com *salt* e IV aleatórios.
- **Leitor de Tela em RAM (`v0.13-alpha`):** capturas sob demanda via `MediaProjection` respeitam `FLAG_SECURE` do Android (apps bancários/senhas permanecem bloqueados), nunca são salvas em disco e são apagadas da RAM (`TransientFrameBuffer.clear()`) logo após o OCR 100% offline.
- **Verificação Contínua (DevSecOps):** CodeQL SAST (`java-kotlin`), Android CI com **28 testes unitários/integrados**, `lintDebug` (0 erros) e guardrails automáticos de manifesto, Dependabot Alerts/Updates e Secret Scanning ativos na aba **Security**.
- **Assinatura de Release verificável (`v2`/`v3`):** todos os APKs oficiais são publicados apenas na aba [Releases](https://github.com/paulohcprado/canarinho/releases) deste repositório.

---

## 🇺🇸 English

> **“No high-performance application should ever come above security. That is our culture and our vanguard.”**

Security and **Privacy by Design** are non-negotiable foundations of **Canarinho** (`org.canarinho.voice`). We deeply appreciate security researchers, developers, and users who help keep this project safe.

### Supported Versions

| Version | Security Support |
|---|---|
| `0.13-alpha` (`main` branch) | ✅ Supported |
| `0.12-alpha` and older | ❌ Not supported |

### Reporting a Vulnerability

**Please do not open a public Issue** for undisclosed security or privacy vulnerabilities.

1. Submit a private report via **[GitHub Private Vulnerability Reporting](https://github.com/paulohcprado/canarinho/security/advisories/new)** under the repository's **Security** tab.
2. Whenever possible, please include:
   - A clear description of the vulnerability or privacy risk;
   - Steps to reproduce;
   - App version (`versionName`/`versionCode`) and Android version;
   - Suggested remediation, if any.

### Response & Coordinated Disclosure
- **Initial acknowledgement:** within 72 hours.
- **Triage & fix:** highest priority for anything affecting microphone handling, permissions, model storage, unintended network activity, or APK signing integrity.
- **Transparency:** once fixed, we publish a clear Security Advisory with optional credit to the reporter.

### Architectural Security Guarantees & Automated Controls
- **Zero Accessibility:** `BIND_ACCESSIBILITY_SERVICE` is never requested.
- **Zero Broad Storage Access:** `MANAGE_EXTERNAL_STORAGE` and `READ_EXTERNAL_STORAGE` are never requested.
- **Zero Cloud Backup:** `android:allowBackup="false"` enforced alongside explicit exclusion rules in `data_extraction_rules.xml` and `backup_rules.xml`.
- **Strict HTTPS-Only Networking:** `network_security_config.xml` enforces `cleartextTrafficPermitted="false"` app-wide.
- **Component Isolation:** internal broadcasts registered with `ContextCompat.RECEIVER_NOT_EXPORTED`, and personal vocabulary field protected with `importantForAutofill="no"`.
- **`ACCESS_NETWORK_STATE` Scope:** used strictly to detect unmetered Wi-Fi vs. cellular/metered networks before downloading models (powering the 2-step mobile data confirmation and Wait-for-Wi-Fi queue).
- **Zero telemetry & zero cloud audio:** microphone audio is processed strictly in volatile local RAM and discarded immediately after transcription.
- **Encrypted Local Adaptive DB Backups:** the local SQLite database `canarinho_adaptive_ml.db` stores only compact text patterns and numeric performance metrics (never audio), is excluded from Android cloud backups (`allowBackup="false"`), can be toggled off or wiped anytime, and `.canarinhodb` exports use authenticated **AES-256-GCM + PBKDF2-HMAC-SHA256 (100,000 iterations)** with random salt and IV.
- **RAM-Only Screen Reader (`v0.13-alpha`):** on-demand `MediaProjection` captures automatically respect Android `FLAG_SECURE` (banking/password screens remain protected), are never saved to storage, and are immediately wiped from RAM (`TransientFrameBuffer.clear()`) after 100% offline OCR.
- **Continuous DevSecOps:** CodeQL SAST (`java-kotlin`), Android CI (**28 unit/integration tests** + 0-error `lintDebug` + automated manifest privacy guardrails), Dependabot Alerts/Updates, and Secret Scanning enabled in GitHub **Security**.
- **Verifiable Release Signatures (`v2`/`v3`):** official APKs are distributed exclusively via this repository's [Releases](https://github.com/paulohcprado/canarinho/releases).
