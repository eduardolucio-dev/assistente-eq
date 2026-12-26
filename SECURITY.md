# Política de segurança

Vale para o SeisCam (pasta `seiscam/`).

## Versões atendidas

| Versão | Situação |
|---|---|
| 1.1.x | recebe correções |
| 1.0.x | **não use**: o vídeo ia sem criptografia pela rede |

## Como avisar sobre uma falha

Use **Security › Report a vulnerability** neste repositório do GitHub. Não abra uma *issue* pública antes da correção. Conte a versão, o que acontece e como repetir. Se o botão não aparecer, o dono do repositório precisa ligar *Settings › Security › Private vulnerability reporting*.

## Como conferir se o arquivo é o verdadeiro

Os códigos de cada versão ficam em [`seiscam/SHA256SUMS`](seiscam/SHA256SUMS).

- **Windows (PowerShell):** `Get-FileHash .\SeisCam.exe`
- **APK assinado:** a impressão SHA‑256 do certificado é `01526971b4315f183488e2c9b8e1f78f7571e7ba8547d809250191918955e919`. O Android recusa atualizar o app com um APK de outra chave.

O `.exe` não tem assinatura digital de editor. O código SHA‑256 é a forma de conferi-lo.

## Documentos

- [Modelo de ameaças](seiscam/docs/modelo-de-ameacas.md): o que é protegido, como, e o que não é
- [Auditoria da 1.1.0](seiscam/docs/auditoria-1.1.0.md)
- [Privacidade](seiscam/docs/privacidade.md)
- [Componentes (SBOM CycloneDX)](seiscam/docs/sbom.cdx.json) e [licenças de terceiros](seiscam/docs/licencas-de-terceiros.md)
