# Linux no navegador

Um PC x86 emulado em WebAssembly ([v86](https://github.com/copy/v86)) que roda um Linux próprio dentro da página: kernel 6.8 enxuto, base Ubuntu 18.04 de 32 bits e área de trabalho JWM em português.

- `pagina/`: a página (monitor, controles, envio e retirada de arquivos, salvar a máquina).
- `sistema/`: arquivos que vão para dentro do disco do Linux (inicialização, área de trabalho, canal com a página).
- `ferramentas/`: montagem do kernel, do disco e do estado já ligado.

## Montar

Num Ubuntu 24.04, como root (as dependências estão no topo do script):

    ferramentas/montar.sh /tmp/trabalho /tmp/publicar

A pasta `publicar` sai completa, com pouco mais de 100 MB, e funciona em qualquer hospedagem estática:

    cd /tmp/publicar && python3 -m http.server 8000

Depois da primeira vez, mudanças em `sistema/` pedem só `disco.sh` e `estado.sh`. Mudanças em `pagina/` pedem só copiar os arquivos.

## Como funciona

- O disco (384 MB) é dividido em pedaços de 8 MB, baixados só quando o Linux lê aquela parte.
- `estado.bin.zst` é a máquina já ligada, para abrir sem espera. O botão de energia faz a inicialização completa (também com `#frio` no endereço).
- "Salvar máquina" guarda a máquina inteira no IndexedDB do navegador. Ela é descartada quando o disco publicado muda.
- A página fala com o Linux pela segunda porta serial (`/usr/local/bin/canal`). A pasta Compartilhada é um sistema de arquivos 9p.
- A máquina não tem acesso à internet.
