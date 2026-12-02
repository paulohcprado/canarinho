# 🤝 Contribuindo com o Canarinho / Contributing to Canarinho

[🇧🇷 Português](#-português) | [🇺🇸 English](#-english)

---

## 🇧🇷 Português

O **Canarinho** (`org.canarinho.voice`) é um projeto **gratuito, de código aberto (Licença MIT)** e guiado por **Privacy by Design**. Desenvolvedores, designers, tradutores, testadores e usuários são muito bem-vindos!

> **Regra de ouro:** nenhuma melhoria de desempenho ou conveniência pode comprometer a privacidade do usuário, adicionar telemetria oculta, habilitar `allowBackup="true"`, permitir tráfego HTTP sem criptografia ou reintroduzir permissões invasivas (`BIND_ACCESSIBILITY_SERVICE`, `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`). Nosso workflow **Android CI** valida esses guardrails automaticamente em todo Pull Request.

### Código de Conduta e Segurança
- Leia e siga nosso [Código de Conduta](./CODE_OF_CONDUCT.md).
- **Falhas de segurança ou privacidade:** nunca abra Issue pública — utilize o canal privado em [SECURITY.md](./SECURITY.md).

### Como participar pelos canais do GitHub

1. **Relatar bugs ou sugerir ideias:** abra uma [Issue no GitHub](https://github.com/paulohcprado/canarinho/issues/new/choose) utilizando os formulários estruturados.
2. **Traduções e idiomas (i18n):** novos textos na interface devem ser adicionados nos 3 arquivos oficiais (`values/strings.xml`, `values-en/strings.xml`, `values-es/strings.xml`). Novos idiomas também são muito bem-vindos!
3. **Contribuir com código ou documentação:**
   - Crie uma branch dedicada (`feat/...`, `fix/...`, `docs/...`, `chore/...`).
   - Siga o padrão de formatação definido em `.editorconfig`.
   - Mantenha o código limpo, sem arquivos sensíveis (`*.jks`, `keystore.properties`, `*.apk`, `chaves.zip`).
   - Garanta que `gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passa com **0 erros** (todos os testes unitários e integrados verdes).
   - Abra um **[Pull Request](https://github.com/paulohcprado/canarinho/pulls)** preenchendo o checklist de privacidade e qualidade.

---

## 🇺🇸 English

**Canarinho** (`org.canarinho.voice`) is **free, open-source (MIT License)**, and built on **Privacy by Design**. Developers, designers, translators, testers, and everyday users are warmly welcome!

> **Golden rule:** no performance or convenience feature may ever compromise user privacy, introduce hidden telemetry, enable `allowBackup="true"`, allow cleartext HTTP traffic, or reintroduce intrusive permissions (`BIND_ACCESSIBILITY_SERVICE`, `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`). Our **Android CI** workflow enforces these guardrails automatically on every Pull Request.

### Code of Conduct & Security
- Please read and follow our [Code of Conduct](./CODE_OF_CONDUCT.md).
- **Security or privacy vulnerabilities:** never open a public Issue — report privately as described in [SECURITY.md](./SECURITY.md).

### How to Participate via GitHub

1. **Report bugs or propose features:** open a [GitHub Issue](https://github.com/paulohcprado/canarinho/issues/new/choose) using our structured forms.
2. **Translations & i18n:** any new user-facing UI strings must be updated across `values/strings.xml`, `values-en/strings.xml`, and `values-es/strings.xml`. Additional languages are warmly welcome!
3. **Contribute code or documentation:**
   - Create a dedicated branch (`feat/...`, `fix/...`, `docs/...`, `chore/...`).
   - Follow formatting conventions in `.editorconfig`.
   - Keep commits free of sensitive/generated files (`*.jks`, `keystore.properties`, `*.apk`, `chaves.zip`).
   - Verify `gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passes with **0 errors** (all unit & integration tests passing).
   - Open a **[Pull Request](https://github.com/paulohcprado/canarinho/pulls)** completing the privacy and quality checklist.

Thank you for helping build free, open, privacy-first software! 🐤
