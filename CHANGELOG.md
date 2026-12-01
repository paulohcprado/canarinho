# Changelog

Todas as mudanças relevantes do **Canarinho** serão documentadas neste arquivo.

## [0.11-alpha] — Pré-release (2026-11-30)

### Adicionado
- **Nova interface em 4 abas (`Início`, `Modelos`, `Dúvidas`, `Sobre`):**
  - **Início:** painel principal com manifesto *Privacy by Design*, controle da pílula flutuante, início no boot, status do sistema e card **Última Transcrição** (Copiar / Enviar).
  - **Modelos:** permissões mínimas, Whisper Small/Turbo/Híbrido, Corretor IA local (Qwen 2.5), contexto pessoal, idioma e aparência.
  - **Dúvidas e Suporte:** FAQ completo + links diretos para [GitHub Issues](https://github.com/paulohcprado/canarinho/issues), relato de bugs e Wiki.
  - **Sobre e Manifesto:** história do Canarinho, os 7 princípios de *Privacy by Design* (Ann Cavoukian / LGPD / GDPR), compromisso eterno com software livre e gratuito (cultura Linux / Licença MIT) e canais de contribuição no GitHub.
- **Documentação de Privacidade e Comunidade:** criados `PRIVACY.md`, `CONTRIBUTING.md`, `LICENSE` (MIT), templates do GitHub e páginas completas na Wiki.
- **Botão Flutuante Sob Demanda (`FloatingPillService` + `CanarinhoTileService`):** funciona com apenas `SYSTEM_ALERT_WINDOW`, sem Acessibilidade e sem interferir no teclado (Gboard/Samsung). Pode ser ocultado segurando a pílula por ~1 segundo ou pelo bloco **Pílula Canarinho** nas Configurações Rápidas.
- **Inicialização automática após reiniciar o celular (`BootReceiver`):** agenda o início da pílula com **atraso de 1 minuto (60 s)** após `BOOT_COMPLETED` / `QUICKBOOT_POWERON`, controlável por chave na tela inicial.
- **Fluxo Copiar + Enviar:** cópia automática para a área de transferência, card **Última Transcrição** no app e chip flutuante rápido com botões **Copiar** e **Enviar**.
- **Falas longas sem corte (1 min, 5 min+):** gravação em chunks primitivos (`ShortArray`) e divisão inteligente em blocos de até 26 s buscando pausas naturais de silêncio, contornando o limite de 30 s do Whisper.
- **Espectro de voz real a 60 FPS (`EqualizerView` + `PcmAudioRecorder`):** analisador Goertzel de 7 bandas da voz humana (160 Hz a 3600 Hz) com janela de Hann, *noise gate* adaptativo e seguidor de pico.
- **Anel de progresso com porcentagem real (`ProcessingProgressView`):** acompanha ao vivo de `0%` a `100%` o avanço do Whisper e da revisão contextual.
- **Corretor Contextual Offline com IA Local (`TextRefinerEngine` + MediaPipe):** suporte a **Qwen 2.5 0.5B / 1.5B INT8** com `LlmInferenceSession` determinístico (`topK = 1`, `temperature = 0.05`), trava matemática de fidelidade (Levenshtein + preservação de palavras) e campo de **Contexto / Termos Pessoais**.
- **Modo Automático / Híbrido (`Small` + `Turbo`):** usa `Small` apenas em comandos rápidos (`≤ 3.5 s`) e `Turbo` em frases mais longas ou complexas.
- **Teclado de Voz opcional (`CanarinhoInputMethodService`):** inserção direta via `commitText()`, seletor rápido de idioma (`PT`, `EN`, `ES`, `AUTO`) e retorno automático ao teclado anterior.
- **Assinatura de release (`v2`/`v3`)** e suporte completo a Android 15+ *edge-to-edge* (`WindowInsets`).

### Removido
- `FlowAccessibilityService` e permissão `BIND_ACCESSIBILITY_SERVICE` (eliminando bloqueio em apps bancários como o Nubank).
- `MANAGE_EXTERNAL_STORAGE` e `READ_EXTERNAL_STORAGE` (modelos migrados para `context.getExternalFilesDir("models")`).
