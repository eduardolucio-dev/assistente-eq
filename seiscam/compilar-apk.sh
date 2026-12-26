#!/bin/sh
# Gera dist/SeisCam.apk. Precisa de ANDROID_HOME, SEISCAM_KEYSTORE e SEISCAM_SENHA.
# Use sempre a mesma chave: com outra, o Android não aceita atualizar o app já instalado.
set -e
cd "$(dirname "$0")/android"
gradle assembleRelease --console=plain -q
mkdir -p ../dist && cp app/build/outputs/apk/release/app-release.apk ../dist/SeisCam.apk
ls -la ../dist/SeisCam.apk
