# SeisCam

Transforma até **6 celulares Android** em câmeras para o OBS, o Estúdio ICM SL2 e qualquer programa do Windows que aceite webcam. Todos os controles (zoom, foco, exposição, cor, enquadramento) ficam no computador.

## Instalar

1. **Computador (Windows 10 ou 11, 64 bits):** abra o `SeisCam.exe`. Clique em **Usar no OBS e no Estúdio › Instalar webcams virtuais** e aceite o pedido de administrador. Isso é feito uma vez só. Feche e abra o OBS ou o Estúdio depois.
2. **Celular (Android 8 ou mais novo):** instale o `SeisCam.apk` e permita câmera e microfone.
3. Com os dois na mesma rede, abra o app. **A conexão é automática**, sem digitar nem autorizar nada, e o celular volta sempre para a mesma posição.
4. Com todos os celulares conectados, clique em **Segurança** no painel e desmarque **Celulares novos entram sozinhos**. Dali em diante, celular desconhecido só entra se você aceitar.

Atualize os dois juntos: a versão 1.1 não conversa com a 1.0.

O Windows pode avisar que o `.exe` é de editor desconhecido, porque ele não tem assinatura digital paga: **Mais informações › Executar assim mesmo**.

**Com cabo USB:** ligue a *Ancoragem USB* (tethering) no Android. Não precisa de modo desenvolvedor. A internet do computador pode passar a usar o celular; se isso acontecer, desligue os dados móveis dele.

**Para 6 câmeras:** use um roteador Wi‑Fi de 5 GHz com o computador ligado a ele por cabo de rede. Seis câmeras em 1080p somam cerca de 72 Mb/s. Quando o Wi‑Fi engasga, o SeisCam pula quadros e reduz a qualidade por instantes, em vez de atrasar ou quadricular a imagem. O painel mostra o atraso de cada câmera em milissegundos.

## Usar no Estúdio ICM SL2 e no OBS

- **Webcam:** escolha `SeisCam 1` a `SeisCam 6`. `SeisCam Programa` segue o corte feito no painel. A webcam leva só a imagem.
- **OBS com som:** fonte *Navegador* com `http://127.0.0.1:4861/cam/1` (até `6`, ou `programa`), 1920 × 1080, e *Controlar áudio via OBS* marcado. Com `?audio=0` no fim, sai só a imagem.

O SeisCam precisa ficar aberto enquanto as câmeras estiverem em uso.

## Atalhos do painel

| Tecla | Ação |
|---|---|
| `1` a `6` | escolhe a câmera da prévia |
| `Espaço` ou `Enter` | corta a prévia para o Programa |
| Setas | move o enquadramento (com zoom digital) |
| `+` e `-` | zoom contínuo |

Na prévia: clique foca, arrastar enquadra, a roda do mouse dá zoom.

## Portas e segurança

- `4860` TCP e UDP: celulares, só pela rede local. A mesma porta fica aberta no celular enquanto o app está na tela, para o computador poder iniciar a conexão.
- `4861` e `4862`: painel, OBS e webcams, acessíveis apenas no próprio computador.
- Vídeo, som e comandos são criptografados (TLS). O celular memoriza a chave do seu computador e não envia imagem a outro sem um toque seu.

Detalhes: [segurança](../SECURITY.md), [modelo de ameaças](docs/modelo-de-ameacas.md), [auditoria](docs/auditoria-1.1.0.md) e [privacidade](docs/privacidade.md).

## Estrutura

| Pasta | O que é |
|---|---|
| `servidor/` | programa do computador (Go) e painel (`servidor/ui`) |
| `webcam-virtual/` | driver DirectShow das webcams (C++), 32 e 64 bits |
| `android/` | aplicativo do celular (Java, sem bibliotecas externas) |
| `docs/analise-iriun.md` | análise do Iriun e comparação |

Compilar: `./compilar-exe.sh` (Linux com Go e `mingw-w64`) e `gradle assembleRelease` em `android/`. Testes: `go test ./...` em `servidor/`. Para simular celulares: `go run ./simcel -n 6`.
