# iStyle — emojis iPhone + fontes

## Como gerar o APK
**Sem computador (pelo celular):** crie um repositório no GitHub, envie o conteúdo desta pasta, abra a aba *Actions* → *Build APK* → *Run workflow*. Ao terminar, baixe `iStyle-apk` (contém `app-debug.apk`).

**Android Studio:** abra a pasta, aguarde o Sync e use *Build > Build APK(s)*.

## Como usar
1. Instale o APK e abra o iStyle.
2. Toque em "Ativar nas configurações de Acessibilidade" e ligue o **iStyle**.
   Android 13+: se a opção estiver cinza, vá em Informações do app → ⋮ → *Permitir configurações restritas*.
3. Pronto: emojis na tela passam a ser desenhados no estilo iPhone (3.800+ emojis, com tons de pele, bandeiras e famílias).

## Fontes
42 famílias (Google Fonts, licença OFL). Sem root a fonte vale só para o app; com root o botão cria um módulo Magisk/KernelSU que troca a fonte do sistema (reinicie depois).

## Limites
- O emoji aparece por cima do original; apps que não informam a posição do texto (jogos, alguns Compose/WebView, telas protegidas) não são trocados.
- Ao rolar a tela, os emojis originais aparecem por uma fração de segundo até a varredura terminar.
- "Esconder o emoji original" usa captura de tela (Android 11+) para copiar a cor do fundo.
- As imagens de emoji vêm do pacote `emoji-datasource-apple` (arte da Apple). Uso pessoal; não publique em loja.
