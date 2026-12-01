# 🛡️ Política de Segurança / Security Policy

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

A segurança e a privacidade (**Privacy by Design**) são pilares inegociáveis do **Canarinho** (`org.canarinho.voice`). Agradecemos imensamente a pesquisadores, desenvolvedores e usuários que ajudam a manter o projeto seguro.

### Versões suportadas

| Versão | Suporte de Segurança |
|---|---|
| `0.11-alpha` (branch `main`) | ✅ Suportada |
| Versões anteriores | ❌ Não suportadas |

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
- **Avaliação e correção:** prioridade máxima para qualquer falha envolvendo microfone, permissões, armazenamento de modelos, vazamento de rede ou integridade de assinatura do APK.
- **Transparência:** após a correção ser publicada, divulgaremos um *Security Advisory* transparente creditando quem reportou (se desejar).

### Garantias arquiteturais de segurança
- **Zero Acessibilidade:** nunca solicitamos `BIND_ACCESSIBILITY_SERVICE`.
- **Zero Armazenamento Amplo:** nunca solicitamos `MANAGE_EXTERNAL_STORAGE` ou `READ_EXTERNAL_STORAGE`.
- **Zero telemetria e zero envio de áudio:** o microfone é processado exclusivamente em memória RAM local e descartado após a transcrição.
- **Assinatura de Release verificável (`v2`/`v3`):** todos os APKs oficiais são publicados apenas na aba [Releases](https://github.com/paulohcprado/canarinho/releases) deste repositório.

---

## 🇺🇸 English

> **“No high-performance application should ever come above security. That is our culture and our vanguard.”**

Security and **Privacy by Design** are non-negotiable foundations of **Canarinho** (`org.canarinho.voice`). We deeply appreciate security researchers, developers, and users who help keep this project safe.

### Supported Versions

| Version | Security Support |
|---|---|
| `0.11-alpha` (`main` branch) | ✅ Supported |
| Older versions | ❌ Not supported |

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

### Core Architectural Security Guarantees
- **Zero Accessibility:** `BIND_ACCESSIBILITY_SERVICE` is never requested.
- **Zero Broad Storage Access:** `MANAGE_EXTERNAL_STORAGE` and `READ_EXTERNAL_STORAGE` are never requested.
- **Zero telemetry & zero cloud audio:** microphone audio is processed strictly in volatile local RAM and discarded immediately after transcription.
- **Verifiable Release Signatures (`v2`/`v3`):** official APKs are distributed exclusively via this repository's [Releases](https://github.com/paulohcprado/canarinho/releases).
