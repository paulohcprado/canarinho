# 🔒 Privacy by Design — Cultura e Manifesto do Canarinho

> **“Nenhuma aplicação de alto desempenho deveria estar acima da segurança. Essa é nossa cultura e nossa vanguarda.”**

No **Canarinho**, privacidade não é um recurso adicional nem um texto jurídico escondido — ela é o **alicerce arquitetural** desde a primeira linha de código.

---

## O que é *Privacy by Design*?

**Privacy by Design** (*“privacidade desde a concepção”*) é a prática de incorporar a proteção de dados pessoais e a privacidade desde o início de qualquer projeto, sistema, produto ou processo, em vez de adicioná-las apenas depois de prontos.

O conceito foi criado na década de 1990 por **Ann Cavoukian** e serve de base para legislações modernas de proteção de dados, como a **LGPD** (Lei Geral de Proteção de Dados, no Brasil) e o **GDPR** (Regulamento Geral sobre a Proteção de Dados, na Europa).

---

## Como o Canarinho aplica os 7 Princípios Fundamentais

| # | Princípio | Definição | Como o Canarinho aplica na prática |
|---|---|---|---|
| **1** | **Proativo e não reativo** | Previne riscos à privacidade antes que problemas aconteçam. | Removemos completamente `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`) e permissões de armazenamento amplo (`MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`), prevenindo qualquer risco de captura de tela, senhas ou bloqueio bancário. |
| **2** | **Privacidade como padrão (*Privacy by Default*)** | Protege os dados automaticamente sem exigir que o usuário altere configurações. | Desde o primeiro uso, 100% do reconhecimento de fala e da revisão contextual roda **offline no aparelho**, sem conta, sem login, sem telemetria e sem envio de áudio. |
| **3** | **Privacidade incorporada ao design** | Faz parte da estrutura do produto, não de um ajuste externo. | Toda a inferência (Whisper INT8 via Sherpa-ONNX e Qwen 2.5 via MediaPipe) é embarcada na arquitetura local, e os modelos ficam isolados em `context.getExternalFilesDir("models")`. |
| **4** | **Funcionalidade total (soma positiva)** | Busca atender aos objetivos do produto e proteger a privacidade ao mesmo tempo, sem abrir mão de nenhum dos dois. | Entregamos ditado em português de alta precisão, falas longas sem corte (1 min, 5 min+), espectro real a 60 FPS e correção contextual local **sem sacrificar segurança nem compatibilidade com bancos**. |
| **5** | **Segurança de ponta a ponta** | Protege os dados durante todo o ciclo de vida, da coleta ao descarte. | O áudio PCM fica exclusivamente em memória volátil (`ShortArray` em RAM) durante a gravação e é imediatamente limpo ao terminar a transcrição; nunca gravamos arquivos `.wav` ocultos. |
| **6** | **Visibilidade e transparência** | Deixa claro para o usuário como e por que os dados são tratados. | O código é **100% aberto sob Licença MIT** no GitHub, o aplicativo só solicita microfone e sobreposição sob demanda e exibe claramente quando está ouvindo (espectro real) ou processando (`0%` → `100%`). |
| **7** | **Respeito pela privacidade do usuário** | Coloca os interesses e o controle do titular dos dados em primeiro lugar. | O usuário decide quando ativar ou ocultar a pílula flutuante (toque longo de 1 s ou Configurações Rápidas), quais modelos baixar, se ativa ou desativa a IA contextual e quando iniciar após reinício. |

---

## Permissões do Android e por que cada uma existe

- `RECORD_AUDIO`: captura a voz apenas enquanto você ativa a gravação.
- `SYSTEM_ALERT_WINDOW`: exibe o botão flutuante sob demanda sem ler conteúdo de outros aplicativos.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE`: mantém a captura de áudio funcional no Android 11+ com notificação transparente enquanto a pílula está ativa.
- `INTERNET`: usada **exclusivamente** quando você toca em baixar modelos abertos do Hugging Face. Nenhum dado pessoal ou áudio é transmitido.
- `RECEIVE_BOOT_COMPLETED`: usada apenas se você mantiver ativada a opção de reabrir a pílula 1 minuto após reiniciar o aparelho.
- `VIBRATE`: retorno tátil discreto ao iniciar/finalizar gravação.

---

## Código Aberto para Sempre

Inspirado pela cultura do **software livre** e do **Linux**, o Canarinho é e sempre será **gratuito e de código aberto (Licença MIT)**. Privacidade verdadeira não pede confiança cega — ela permite auditoria pública por qualquer pessoa.
