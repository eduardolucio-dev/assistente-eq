# Assistente de Som

App da equipe de som (mesa DBR de 24 canais), nas cores da igreja. Funciona no navegador e como aplicativo Android.

**Baixar o APK:** [apk/AssistenteDeSom.apk](apk/AssistenteDeSom.apk)

## O que tem

- **Assistente de EQ:** ouve o som pelo microfone do celular e diz o que ajustar
  - *Canal:* LOW CUT, HIGH 12 kHz, MID + FREQ, LOW 80 Hz, com perfis de pregação, vozes, coral e instrumentos
  - *Retorno (AUX 1–4):* mapa dos knobs AUX por canal, sugestões em marcas e frequências de microfonia guardadas
  - *PA · EQ gráfico:* posições sugeridas para os 9 faders (63 Hz a 16 kHz)
  - Detector de microfonia e dicas faladas em português
- **Manual interativo da mesa:** seção master, canal completo, conexões e receitas passo a passo
- **Curso de sonorização e mixagem:** 8 módulos com aulas e testes, progresso salvo no aparelho
- **Checklist do culto** e ordem certa para ligar/desligar

## Estrutura

- `index.html`, `app.css`, `js/`: o app (é o mesmo código no site e no APK)
- `android/`: projeto Android que empacota o app (WebView com microfone e voz nativa)

## Gerar o APK

Com Android SDK e Gradle instalados:

```
cd android
KS_FILE=/caminho/som.keystore KS_PASS=senha gradle assembleRelease
```

Use sempre a mesma chave (`som.keystore`) para que o app atualize sem precisar desinstalar.

Powered by Eduardo
