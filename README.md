# TV Cast (sem anúncios)

App Android (Kotlin + Jetpack Compose). Sem anúncios, sem login, sem internet externa: tudo roda no seu Wi-Fi.

## Funções
- Busca automática de TVs na rede (DLNA, DIAL/YouTube, Roku) + adicionar por IP
- Links do YouTube abrem direto no app YouTube da TV (também pelo Compartilhar do YouTube)
- Links diretos de vídeo/áudio/foto (mp4, mkv, m3u8, mp3, jpg…) via DLNA
- Enviar vídeos, fotos e músicas do celular (servidor local com avanço/retrocesso)
- Espelhar tela: atalho para o espelhamento nativo do Android + espelhamento pelo navegador da TV
- Controle: play/pause/stop, ±10s, barra de progresso, volume, mudo; controle direcional completo para Roku
- Favoritos e histórico de links

## Como gerar o APK
1. Android Studio: abrir esta pasta > Build > Build APK(s); ou
2. Terminal (JDK 17 + Android SDK): `gradle assembleRelease` (Gradle 8.9) -> app/build/outputs/apk/release/
3. Sem PC: suba a pasta num repositório do GitHub; a aba Actions gera o APK (.github/workflows/build.yml).
