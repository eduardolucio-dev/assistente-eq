#!/usr/bin/env bash
# Falha se houver chave, senha ou pacote compilado versionado.
set -uo pipefail
cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
falhou=0
if git ls-files | grep -E '\.(jks|keystore|p12|pfx|pem|apk|aab|env)$|(^|/)keystore\.properties$'; then echo "arquivo proibido acima" >&2; falhou=1; fi
if git grep -nIE 'BEGIN [A-Z ]*PRIVATE KEY-----|AIza[0-9A-Za-z_-]{35}|gh[pousr]_[0-9A-Za-z]{36}|(store|key)Password=[^ $"]{6,}' ; then echo "segredo acima" >&2; falhou=1; fi
[ $falhou -eq 0 ] && echo "nenhum segredo versionado"
exit $falhou
