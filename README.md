# Assistente de EQ ao vivo

App web (um único arquivo, `index.html`) que ouve o som pelo microfone do celular ou do notebook e sugere ajustes na mesa de som.

- **Canal (PA):** LOW CUT 75 Hz, HIGH 12 kHz, MID + FREQ (100 Hz–8 kHz) e LOW 80 Hz. Tem perfis para voz, violão, guitarra, teclado, baixo, bumbo e mix geral.
- **Retorno (AUX 1–4):** guarda a posição dos knobs AUX de cada canal, sugere quantas marcas subir ou baixar em cada canal e registra as frequências de microfonia de cada retorno.
- Detector de microfonia, botão para congelar a leitura, análise de gravação e dicas faladas em português.

## Como usar

Abra pelo GitHub Pages (HTTPS, necessário para o microfone funcionar no celular) ou abra o `index.html` no Chrome.

As sugestões são um ponto de partida: o microfone do celular não capta todas as frequências por igual, e quem decide é o ouvido.

## Linux no navegador

A pasta `linux-no-navegador/` é um projeto à parte: um computador com Linux que roda dentro da página. Veja o README dela.
