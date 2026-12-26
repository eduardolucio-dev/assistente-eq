#!/usr/bin/env bash
# Procura vulnerabilidades conhecidas em tudo que vai dentro do APK.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
./gradlew -q --console=plain :app:dependencies --configuration releaseRuntimeClasspath \
  | grep -oE '[a-z][a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+:[0-9][^ ]*( -> [0-9][^ ]*)?' \
  | sed -E 's/:[^: ]+ -> /:/' | sort -u > "$tmp/deps.txt"
curl -fsS -o "$tmp/all.zip" https://osv-vulnerabilities.storage.googleapis.com/Maven/all.zip
python3 -I scripts/verificar-vulnerabilidades.py "$tmp/all.zip" "$tmp/deps.txt"
