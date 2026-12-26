# Segurança do Portal Maranata

Auditoria de 26/12/2026, versão 1.1.0. Todo item "testado" pode ser repetido com os comandos do final.

## O que o app promete, e o que não promete

O app protege **a sua conta do portal e os dados que passam por ele**. Nenhum app comum consegue proteger o
celular inteiro: o Android isola os aplicativos uns dos outros, e por isso este não enxerga nem remove vírus de
outros. Para isso existem o Play Protect e as atualizações do sistema. Nenhum sistema é invulnerável.

## Ameaças e defesas

| Ameaça | Defesa | Situação |
|---|---|---|
| Cópia falsa do app (cavalo de Troia) | O Android recusa atualização com outra assinatura. O app confere o próprio certificado e não abre se for outro | Testado no Android 14 |
| APK corrompido ou alterado | Assinatura v3, RSA 4096 | Testado: 1 bit trocado impede a instalação |
| Wi-Fi que intercepta tráfego | Só HTTPS, pins da autoridade certificadora da igreja, certificados instalados pelo usuário são ignorados | Testado no Android 14: portal real aceito; certificado legítimo de outra autoridade recusado; HTTP bloqueado |
| Roubo da sessão guardada | AES-256-GCM com chave no chip de segurança, liberada por 15 s após digital ou PIN. A senha nunca é guardada | Testado no Android 14 (emulador, sem chip físico): sem autenticação recente não abre, e dado alterado é recusado |
| App espião que lê a tela | Prints e gravação bloqueados, janelas sobrepostas escondidas (Android 12+), conteúdo oculto para serviços de acessibilidade que não sejam leitores de tela (Android 14+) | Print e sobreposição testados; acessibilidade só configurada |
| Celular com root | Aviso, e a sessão não é gravada | Testado |
| Celular esquecido aberto | Bloqueio após 1 minuto fora do app; a sessão sai da memória | Bloqueio testado; o tempo de 1 minuto, não |
| Arquivo malicioso disfarçado de circular | Só PDF, JPG e PNG, conferidos pelo conteúdo. APK, ZIP, HTML e executáveis são recusados | Testado |
| Link falso num comunicado | O app mostra o endereço real e pede confirmação; só abre `https` | Regra de endereços testada |
| Página maliciosa no navegador interno | Só abre `*.presbiterio.org.br`; sem acesso a arquivos, câmera, microfone ou localização; sem ponte JavaScript | Regra de endereços testada; páginas reais dependem de login |
| Biblioteca adulterada | Soma SHA-256 de cada dependência e do Gradle conferida a cada compilação | Ativo |
| Vazamento por backup | Backup em nuvem e transferência entre aparelhos desligados | Testado no manifesto |

Permissões: internet, biometria e esconder janelas sobrepostas. Nada de contatos, arquivos, localização, câmera,
SMS ou telefone. Sem anúncios, sem rastreadores e sem servidor intermediário.

## Resultado da auditoria

| Verificação | Resultado |
|---|---|
| Testes automáticos | 30 de 30, mais 5 de 6 no emulador Android 14 (ver limite 9) |
| Android Lint (regras de segurança como erro) | 0 erros, 5 avisos, nenhum de segurança |
| ClamAV, 3,6 milhões de assinaturas, no APK final | 0 infecções (o detector acusou o arquivo de teste EICAR) |
| Banco OSV, 120 dependências do APK | 0 vulnerabilidades conhecidas (o detector acusou uma versão antiga de propósito) |
| Segredos no repositório | Nenhum |

## Limites conhecidos

1. **Portal sem segundo fator.** Existe uma tela de MFA no site, mas o código dela é só demonstração: a chave é fixa e
   qualquer código, exceto `000000`, é aceito. Use uma senha exclusiva e forte.
2. **O site do portal carrega a biblioteca `axios` de um CDN externo sem conferir a integridade.** Se o CDN fosse
   invadido, o site também seria. O navegador interno deste app bloqueia esse CDN; o Chrome, não.
3. Com um módulo ou o painel Secretários aberto, a sessão fica no armazenamento privado do WebView até você sair dele.
4. A API não é documentada. Os endereços e campos foram lidos do código público do site e podem mudar.
5. Detecção de root e conferência de assinatura podem ser removidas por quem reescrever o app. Instale só o arquivo
   original.
6. Os pins valem até 31/01/2028. Depois disso o Android volta à validação comum de certificados.
7. PDFs são abertos pelo componente do próprio Android. Mantenha o sistema atualizado.
8. Esta foi uma autoavaliação. Não substitui um teste de invasão feito por terceiros.
9. O portal dentro do navegador interno não foi visto funcionando: o WebView antigo do emulador (versão 113) quebra ao
   abrir o site, inclusive fora deste app. Falta rodar `PainelTest` num celular.
10. O módulo Secretários só existe depois do login e não foi testado com uma conta real.

## Como repetir

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease
./gradlew :app:connectedDebugAndroidTest   # TLS, pins e cofre; aparelho com PIN; bloqueie e desbloqueie a tela durante o teste
scripts/verificar-dependencias.sh
scripts/verificar-pins.sh
scripts/verificar-segredos.sh
```

A CI roda tudo isso, menos o teste no aparelho, a cada mudança e toda segunda-feira, junto com CodeQL e ClamAV.
