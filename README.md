\# ðŸ¤ Canarinho â€” Ditado por Voz 100% Offline para Android / 100% Offline Voice-to-Text for Android



\[!\[Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64)-3DDC84?logo=android\&logoColor=white)](https://github.com/paulohcprado/canarinho)

\[!\[Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin\&logoColor=white)](https://kotlinlang.org/)

\[!\[Sherpa-ONNX](https://img.shields.io/badge/Engine-Sherpa--ONNX%20%2B%20Whisper-FF6D00)](https://github.com/k2-fsa/sherpa-onnx)

\[!\[License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)



\[ðŸ‡§ðŸ‡· PortuguÃªs](#-portuguÃªs) | \[ðŸ‡ºðŸ‡¸ English](#-english)



\---



\## ðŸ‡§ðŸ‡· PortuguÃªs



\*\*Canarinho\*\* Ã© um aplicativo de acessibilidade e produtividade para Android que adiciona um botÃ£o flutuante inteligente sobre qualquer campo de texto (WhatsApp, e-mails, navegadores, notas) para ditar mensagens com \*\*transcriÃ§Ã£o 100% local e offline\*\*, utilizando modelos \*\*OpenAI Whisper (INT8)\*\* executados via \*\*Sherpa-ONNX\*\*.



Nenhum dado de Ã¡udio Ã© enviado para servidores externos: todo o processamento acontece diretamente no processador do celular, com detecÃ§Ã£o automÃ¡tica de hardware para escalar o nÃºmero ideal de threads.



\### âœ¨ Principais Funcionalidades



\* \*\*Privacidade Total (100% Offline):\*\* Todo o reconhecimento de fala ocorre localmente no dispositivo via `sherpa-onnx` com bibliotecas nativas `arm64-v8a` alinhadas a 16 KB.

\* \*\*BotÃ£o Flutuante Universal:\*\* Aparece automaticamente sempre que um campo de texto recebe foco (via `AccessibilityService`), permitindo arrastar para qualquer posiÃ§Ã£o na tela.

\* \*\*Equalizador em Tempo Real (60 FPS):\*\* AnimaÃ§Ã£o fluida reativa Ã  amplitude real da voz captada pelo microfone durante a gravaÃ§Ã£o.

\* \*\*SeleÃ§Ã£o de Modelos Whisper INT8:\*\*

&#x20; \* \*\*Whisper Small (\~240 MB):\*\* Baixa latÃªncia, ideal para respostas rÃ¡pidas e aparelhos intermediÃ¡rios.

&#x20; \* \*\*Whisper Turbo (\~800 MB):\*\* MÃ¡xima precisÃ£o de pontuaÃ§Ã£o e vocabulÃ¡rio, recomendado para chips topo de linha.

\* \*\*Gerenciador de Download Integrado:\*\* Baixa os modelos diretamente pelo app com barra de progresso em tempo real para `/sdcard/Canarinho/models/`.

\* \*\*OtimizaÃ§Ã£o DinÃ¢mica de Hardware (`HardwareProfiler`):\*\* Detecta automaticamente o SoC (Snapdragon, Dimensity, Exynos, Tensor), nÃºcleos de CPU e memÃ³ria RAM para configurar a contagem ideal de threads, alÃ©m de aplicar corte automÃ¡tico de silÃªncio (\*trim\*) antes da inferÃªncia.

\* \*\*Multi-idioma:\*\* Suporte a \*\*PortuguÃªs (`pt`)\*\*, \*\*InglÃªs (`en`)\*\*, \*\*Espanhol (`es`)\*\* (com trava de idioma para mÃ¡xima velocidade) ou \*\*DetecÃ§Ã£o AutomÃ¡tica (`auto`)\*\*.

\* \*\*Interface PersonalizÃ¡vel:\*\* Ajuste ao vivo do tamanho (`36 dp` a `84 dp`) e da opacidade (`20%` a `100%`) do botÃ£o flutuante.



\### ðŸ“² InstalaÃ§Ã£o (APK)



1\. Acesse a aba \*\*\[Releases](../../releases)\*\* deste repositÃ³rio e baixe o arquivo `Canarinho-v1.0-arm64.apk`.

2\. Instale o APK no seu aparelho Android (`arm64-v8a`, Android 8.0 ou superior).

3\. \*\*Android 13 / 14 / 15+ (ConfiguraÃ§Ã£o Restrita):\*\* Como o aplicativo Ã© instalado fora da Play Store e utiliza ServiÃ§o de Acessibilidade, o Android pode bloquear a chave na primeira tentativa. Para liberar:

&#x20;  \* Abra \*\*ConfiguraÃ§Ãµes â†’ Aplicativos â†’ Canarinho\*\*.

&#x20;  \* Toque no menu \*\*â‹®\*\* (canto superior direito) e selecione \*\*Permitir configuraÃ§Ãµes restritas\*\*.

4\. Abra o \*\*Canarinho\*\*, conceda as permissÃµes de \*\*Microfone\*\*, \*\*Armazenamento\*\* e \*\*Acessibilidade\*\*, escolha o modelo (\*\*Small\*\* ou \*\*Turbo\*\*) e toque em \*\*Baixar Modelo Selecionado\*\*.



\### ðŸ› ï¸ CompilaÃ§Ã£o a partir do CÃ³digo-Fonte



\*\*PrÃ©-requisitos:\*\* JDK 17+, Android SDK (`compileSdk 35`, `NDK`), Gradle 8.7+.



```bash

git clone \[https://github.com/paulohcprado/canarinho.git](https://github.com/paulohcprado/canarinho.git)

cd canarinho

./gradlew assembleDebug

adb install -r app/build/outputs/apk/debug/app-debug.apk


