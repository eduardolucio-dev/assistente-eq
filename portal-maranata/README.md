# Portal Maranata (Android)

Aplicativo independente para usar o [Portal ICM](https://portal.presbiterio.org.br/v2/#/login) no celular.
Não é um produto oficial da Igreja Cristã Maranata.

- **Comunicados:** o painel do módulo Secretários abre primeiro. Os demais ficam separados em comunicados, reuniões e notícias, com
  leitura e compartilhamento dentro do app.
- **Igreja:** dados, censo, obreiros, pastores e secretários; busca de membros por região, área e polo.
- **Grupos de assistência:** membros, funções e seminários; criar grupo, trocar responsável e desativar.
- **Módulos:** os demais abrem num navegador interno que só acessa o domínio da igreja.

Cada pessoa vê apenas o que a conta dela já permite no portal. Android 9 ou mais novo.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug   # JDK 21 e Android SDK
```

[Tudo sobre o projeto](docs/PROJETO.md) · [Segurança e auditoria](docs/SEGURANCA.md) · [Privacidade](docs/PRIVACIDADE.md) · [Assinatura e publicação](docs/PUBLICACAO.md)
