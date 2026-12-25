#!/bin/bash
# Liga a máquina uma vez e guarda o estado já pronto, para a página abrir sem espera.
# uso: estado.sh <trabalho> <saida>
set -e
AQUI=$(cd "$(dirname "$0")" && pwd)
node "$AQUI/estado.js" "$2" "$1/estado.bin"
zstd -q -f -19 -T0 "$1/estado.bin" -o "$2/estado.bin.zst"
sed -i "s/\"estado\":[0-9]*/\"estado\":$(stat -c %s "$2/estado.bin.zst")/" "$2/maquina.json"
