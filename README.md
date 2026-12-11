# Two Games

Escolha dois apps já instalados e rode os dois dentro do Two Games. Um botão no topo troca entre eles sem fechar o outro.

## Como compilar o APK

**Opção 1 – GitHub (sem instalar nada):** crie um repositório, envie estes arquivos, abra a aba *Actions* → *Build APK* → *Run workflow*. Ao terminar, baixe o artefato `TwoGames-apk` (contém `app-debug.apk`).

**Opção 2 – Android Studio:** abra a pasta, aguarde o sync e use *Build → Build APK(s)*.

## Como usar

1. Instale o **Shizuku** (Play Store ou GitHub) e inicie-o: Opções do desenvolvedor → Depuração sem fio → siga o passo a passo do próprio Shizuku. Precisa reiniciar o Shizuku após reiniciar o celular.
2. Abra o Two Games, toque em *Permitir no Shizuku*.
3. Selecione o primeiro e o segundo aplicativo e toque em **Executar**.
4. Use **⇄ Trocar** no topo para alternar. **◀** (ou o botão voltar do sistema) manda "voltar" ao app que está aparecendo. **✕** fecha os dois.

## Por que precisa do Shizuku

O Android não permite que um app mostre outro app dentro de si. O Two Games cria dois displays virtuais, abre cada app em um deles e desenha o resultado na tela. Abrir app em display virtual e enviar toques para ele exige permissão de shell, que o Shizuku fornece.

## Limitações

- Funciona do Android 10 em diante; o comportamento varia entre fabricantes e versões. Não foi testado em aparelho.
- Alguns jogos recusam rodar em display virtual (proteção anti-trapaça, tela protegida, DRM) e ficam pretos ou fecham.
- Os dois apps rodam ao mesmo tempo, então o consumo de bateria e de memória sobe.
- Ao fechar o Two Games, os dois apps são encerrados (force-stop).
- Durante o uso o app liga as opções "forçar redimensionamento" e "janelas não redimensionáveis" do desenvolvedor e restaura os valores anteriores ao sair.
- O toque é um só por vez por app dependendo do aparelho; teclado e gestos do sistema dentro do app não são repassados.
