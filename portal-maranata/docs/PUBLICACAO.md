# Compilar, assinar e publicar

## Chave de assinatura

Ela prova que uma atualização é sua. **Guarde duas cópias fora do computador** e nunca a coloque no repositório.
Sem ela não dá para atualizar o app instalado; nas mãos erradas, dá para criar uma atualização falsa.

Crie um `keystore.properties` fora do projeto com `storeFile`, `storePassword`, `keyAlias` e `keyPassword`:

```bash
PORTAL_KEYSTORE_PROPERTIES=/caminho/keystore.properties ./gradlew :app:assembleRelease
```

O resultado sai em `app/build/outputs/apk/release/`. Confira com `apksigner verify --print-certs`: o SHA-256 tem de ser
igual a `portal.certificadoSha256`, em `gradle.properties`. Se trocar de chave, troque também esse valor.

## Atualizar bibliotecas

```bash
./gradlew --write-verification-metadata sha256 :app:assembleRelease :app:lintRelease :app:testDebugUnitTest :app:assembleDebugAndroidTest
scripts/verificar-dependencias.sh
```

Revise as mudanças em `gradle/verification-metadata.xml` antes de aceitar. Uma soma nova para uma versão que não mudou é sinal de alerta.

## Antes de distribuir para outras pessoas

O nome e a assinatura visual são da Igreja Cristã Maranata, e a API é dela. Para uso pessoal o app se identifica como
independente. **Peça autorização da igreja antes de publicar na Play Store ou distribuir.**
