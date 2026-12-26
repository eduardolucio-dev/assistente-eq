# Análise do Iriun Webcam e comparação com o SeisCam

Pesquisa feita em dezembro de 2026, com páginas do próprio Iriun, comparativos e relatos de usuários. O Iriun não foi instalado nem medido para esta análise.

## Como o Iriun funciona

Um app no celular envia a câmera por Wi‑Fi ou USB a um programa no computador, que a apresenta como webcam. É simples e gratuito para o básico. O próprio fabricante recomenda USB para mais estabilidade e começar em 720p a 30 quadros.

## Pontos fracos encontrados

| Ponto | O que as fontes dizem |
|---|---|
| Versão paga | Remove a marca d'água e libera ISO, exposição e branco manuais. As fontes **divergem** sobre limites da versão grátis e preço. |
| Quedas | Relatos no fórum do OBS de imagem que cai no meio da transmissão e só volta ao reconectar. |
| Atraso | Um relato de 4 segundos. A orientação oficial é desativar o buffer no OBS. |
| Várias câmeras | A quantidade é escolhida na instalação, segundo uma avaliação. |

## Como o SeisCam responde a isso

| Recurso | Solução no SeisCam |
|---|---|
| Várias câmeras | 6 posições fixas, com nome e posição lembrados por celular |
| Controle pelo computador | Lente, zoom, foco, ISO, obturador, compensação, branco, cor, lanterna, estabilização, resolução, quadros e taxa |
| Enquadramento | Joystick, zoom digital e 6 posições salvas por câmera, com movimento suave |
| Quedas | Reconexão automática na mesma posição; o OBS não perde a webcam, que mostra o número da câmera até a volta |
| Atraso | Quadros velhos são descartados em vez de acumular; a taxa baixa sozinha se a rede piorar e sobe depois |
| Corte ao vivo | Prévia e Programa, com aviso NO AR no celular |
| Gravação | Cada câmera em arquivo separado (MKV), na qualidade original, com som |
| Saúde do celular | Bateria, temperatura e quadros reais no painel; tela apagada para aquecer menos |
| Preço | Sem marca d'água e sem versão paga |

## Onde o Iriun ainda leva vantagem

- Também funciona com iPhone, macOS e Linux. O SeisCam é só Android e Windows.
- Já foi usado em milhares de modelos de celular. O SeisCam é novo.
- Oferece o microfone como dispositivo do Windows. No SeisCam o som vai pela fonte Navegador do OBS e pelas gravações.

## Fontes

- [Comparativo de apps](https://ivcam.pages.dev/alternatives) (feito por um concorrente)
- [FAQ do Iriun](https://iriun.github.io/faq.html), [OBS](https://iriun.github.io/obs-setup.html), [USB ou Wi‑Fi](https://iriun.github.io/usb-vs-wifi.html)
- [Desconexões no OBS](https://obsproject.com/forum/threads/iriun-webcam-disconnect-from-obs-pc-windows-10.159987), [sincronia e som](https://obsproject.com/forum/threads/video-synch-and-sound-quality-using-inriun-webcam-app.146740/)
- [Avaliações na App Store](https://justuseapp.com/en/app/1439303579/iriun-webcam-for-pc-and-mac/reviews), [Product Hunt](https://www.producthunt.com/posts/iriun-webcam)
