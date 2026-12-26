#!/usr/bin/env bash
# Confere se o certificado que o portal usa hoje ainda bate com os pins do app.
# Se falhar, publique versão nova com o pin atualizado ANTES de o portal trocar de autoridade.
set -euo pipefail
cd "$(dirname "$0")/.."
host=portal.presbiterio.org.br
xml=app/src/main/res/xml/seguranca_rede.xml
proxy=(); [ -n "${HTTPS_PROXY:-}" ] && proxy=(-proxy "$(echo "$HTTPS_PROXY" | sed -E 's#^[a-z]+://##; s#/$##')")
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
openssl s_client -showcerts "${proxy[@]}" -connect $host:443 -servername $host -verify_return_error -verify_hostname $host \
  </dev/null 2>/dev/null | awk -v d="$tmp" '/BEGIN CERT/{n++} /BEGIN CERT/,/END CERT/{print > (d "/" n ".pem")}'
ok=1
for c in "$tmp"/*.pem; do
  pin=$(openssl x509 -in "$c" -pubkey -noout | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | base64)
  if grep -qF "$pin" $xml; then echo "confere: $(openssl x509 -in "$c" -noout -subject)"; ok=0; fi
done
[ $ok -eq 0 ] || echo "ATENÇÃO: nenhum pin do app confere com o certificado atual." >&2
echo "validade dos pins no app: $(grep -oE 'expiration="[^"]+' $xml | cut -d'"' -f2)"
exit $ok
