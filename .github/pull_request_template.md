## 📝 Resumo / Summary
Descreva brevemente o objetivo deste Pull Request. / Briefly describe the purpose of this Pull Request.

## 🏷️ Tipo de mudança / Change type
- [ ] Nova funcionalidade (`feat`)
- [ ] Correção de bug (`fix`)
- [ ] Segurança / Privacidade (`security`)
- [ ] Refatoração (`refactor`)
- [ ] Documentação / Tradução (`docs` / `i18n`)

## 🛡️ Checklist de Segurança, Privacidade e Qualidade
- [ ] **Privacy by Design:** nenhuma permissão invasiva (`BIND_ACCESSIBILITY_SERVICE`, `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`) adicionada
- [ ] **Hardening Android:** `allowBackup="false"`, `network_security_config` (HTTPS-only) e `RECEIVER_NOT_EXPORTED` preservados
- [ ] **Internacionalização (i18n):** textos visíveis ao usuário atualizados em `values`, `values-en` e `values-es`
- [ ] **Qualidade & CI:** `testDebugUnitTest` (unitários + integrados), `assembleDebug`, `lintDebug` (0 erros) e `CodeQL` passando
- [ ] **Higiene de Segredos:** sem arquivos sensíveis ou binários (`*.jks`, `keystore.properties`, `*.apk`, `chaves.zip`) no commit
