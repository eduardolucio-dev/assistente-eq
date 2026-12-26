# Portal Maranata: tudo o que foi feito e o que se sabe

Atualizado em 26/12/2026, versão 1.1.0. Serve para retomar o trabalho em qualquer conversa ou com outro programador.
Não contém senhas, chaves nem dados de pessoas.

## 1. O pedido

Aplicativo Android ligado ao Portal ICM (`https://portal.presbiterio.org.br/v2/#/login`), com o visual da Igreja Cristã
Maranata, que:

- separe os comunicados e permita ler e compartilhar dentro do app;
- tenha as funções de gestão de igreja e de grupos de assistência;
- seja protegido, testado e auditado, com os arquivos de segurança do projeto;
- mostre todos os comunicados do dashboard de **Secretários** na tela inicial, em **Comunicados** (pedido posterior).

## 2. Situação

| Parte | Situação |
|---|---|
| Login, termo de uso, bloqueio por digital ou PIN | Pronto. Login testado só com portal simulado; tela da digital não testada |
| Comunicados da Comissão do Exterior e da Semente Preciosa | Prontos, testados com dados fictícios |
| Dashboard de Secretários na tela inicial | Mostra a página do próprio site; não testado com conta real |
| Comunicados de Secretários como lista no visual do app | **Falta.** Depende de conhecer a página (seção 7) |
| Igreja: dados, censo, obreiros, pastores, secretários, busca de membros | Pronto, testado com dados fictícios |
| Grupos: membros, funções, seminários, criar, trocar responsável, desativar | Pronto, testado com dados fictícios |
| Demais módulos | Abrem no navegador interno; não testados com conta real |
| Segurança e auditoria | Feitas; resultados e limites em [SEGURANCA.md](SEGURANCA.md) |

**Ninguém entrou com uma conta real ainda.** Os nomes dos campos vieram do código público do site e podem precisar de ajuste.
Criar grupo, trocar responsável e desativar alteram o portal de verdade: comece só consultando.

## 3. Como o app é feito

Kotlin e Jetpack Compose, Android 9 ou mais novo. Fala direto com a API do portal, sem servidor no meio.

| Pasta em `app/src/main/java/portalmaranata/` | O que tem |
|---|---|
| `dados/` | `ClientePortal` (rede), `Repositorio` (cada consulta), `Modelos`, `RelatorioIntegracao` |
| `ui/` | Telas: `Entrada`, `Inicio` (abas), `Igreja`, `Visualizadores` (navegador interno, PDF e imagem), `Tema` |
| `seguranca/` | `CofreSessao`, `Dominios` (endereços permitidos), `VerificacaoAparelho` |
| `web/`, `arquivos/` | `NavegadorSeguro`; download e conferência de documentos |

Testes em `app/src/test` (computador) e `app/src/androidTest` (celular ou emulador). Verificações em `scripts/`.
A automação fica em `.github/`, na raiz do repositório.

## 4. O que se sabe do portal

- O site é uma aplicação Angular. API: `https://portal.presbiterio.org.br/v2/api`.
- Login: `POST /entrar` com `email`, `senha`, `atualizarTermo`. Devolve `accessToken`, usado como `Bearer`.
  Resposta 403 significa termo de uso pendente (`GET /termo-de-usuario-portal-icm`).
- O site guarda a sessão no `localStorage`, na chave `loggedInUser`.
- Módulos da conta: `GET /meus-modulos`. Módulos antigos (v1): `GET /obter-url-v1?ModuloId=` devolve o endereço.

| Assunto | Endereço na API |
|---|---|
| Mensagens da Comissão do Exterior | `/secretaria/cexterior/mensagem` (`tipoMensagemId` 1 reunião, 2 comunicado) |
| Notícias da Semente Preciosa | `/grupostrab/noticias/semente-preciosa-ultimasnoticias` |
| Igrejas e grupos que a conta administra | `/sgi/sgi-acessos` |
| Dados de um nível | `/sgi/{regiao,area,polo,igreja}/{id}/info` e `/sgi/grupoassistencia/{id}/grupo-info` |
| Censo, obreiros, secretários | `/sgi/{rapi-censo,rapi-funcoes,rapi-secretarios}/{nível}/{id}` |
| Grupos, possíveis responsáveis, pastores | `/sgi/igreja/{id}/{grupos,responsaveis-ga,pastores-ungidos}` |
| Membros do grupo | `/sgi/grupoassistencia/{id}/listagem`, `/membro/{id}`, `/funcao/{id}` |
| Seminários do membro | `/sgi/membro/{grupo}/seminarios/{membro}` |
| Criar grupo | `POST /sgi/igreja/novo-grupo/4/{id}` |
| Trocar responsável, desativar | `POST /sgi/igreja/{id}/{atualiza-resp-ga,baixa-ga}?GrupoAssistenciaId=` |

Níveis: 1 Região, 2 Área, 3 Polo, 4 Igreja, 5 Grupo de assistência.

**Secretários:** o módulo não aparece no código novo do site. A conclusão é que seja da versão antiga (v1), que só abre
depois do login. O módulo 28, "Apoio Secretaria", é outro: trata de transmissões de seminário. O app procura um módulo com
"Secretário" ou "Secretaria" no nome; se tiver outro nome, o painel não abre sozinho.

**Cuidados:** a tela de verificação em duas etapas do site é só demonstração, e o site carrega uma biblioteca de um
endereço externo sem conferir a integridade. Detalhes em [SEGURANCA.md](SEGURANCA.md).

## 5. Testes

- 30 de 30 testes automáticos; Lint sem erros; CodeQL concluído na automação (os alertas dele não foram lidos: faltou permissão).
- ClamAV sem infecções no APK; 120 bibliotecas sem falhas conhecidas no banco OSV.
- Android 14 (emulador): certificado do portal aceito, certificado de outra autoridade recusado, HTTP bloqueado, cofre só
  abre após o PIN, app alterado ou assinado por outra chave barrado, página que cai não fecha o app.
- **Não testado:** conta real, celular físico, tela da digital, leitor de PDF e o portal dentro do navegador interno (o
  WebView antigo do emulador quebra com o site, inclusive fora do app).

## 6. Problemas já resolvidos

- A automação falhou por faltarem somas de dependências. Ao atualizar bibliotecas, gere a lista com um `GRADLE_USER_HOME`
  vazio, senão ela sai incompleta.
- O CodeQL só analisa Kotlin compilando (`build-mode: manual`).
- Campo de texto dentro de `AlertDialog` trava os testes do Robolectric; por isso o formulário de grupo fica na página.
- Página do portal que caía deixava a tela em branco; agora aparece "Tentar de novo".

## 7. O que falta

1. Instalar a 1.1.0 num celular, entrar com a conta e ver se os comunicados aparecem.
2. Conhecer o dashboard de Secretários: página salva com Ctrl+S (só HTML), ou descrição feita pelo Claude no Chrome. Uma foto
   ajuda no visual. Não envie senha nem listas de membros, e confira se há nomes ou códigos de sessão.
3. Com isso, mostrar esses comunicados como lista em `AbaComunicados` (`ui/Inicio.kt`), com a leitura em `dados/Repositorio.kt`.
4. No app, Módulos → Relatório de integração: enviar o texto para conferir os campos de Igreja e Grupos.
5. Rodar `PainelTest` e `AparelhoTest` num celular.
6. Decidir se o projeto vai para a branch principal. A verificação semanal só roda lá.
7. Pedir autorização da igreja antes de distribuir, pelo uso da marca.

## 8. Guardar

- **Chave de assinatura** (`portal-maranata.jks` e `keystore.properties`): entregue na conversa, fora do repositório. Sem ela
  não há como atualizar o app instalado. Veja [PUBLICACAO.md](PUBLICACAO.md).
- **Código:** `eduardolucio-dev/assistente-eq`, branch `claude/nifty-tesla-gtgoiq`, pasta `portal-maranata/`. O repositório é
  público. O `index.html` da raiz é outro projeto (assistente de EQ) e não foi alterado.

## 9. Para continuar em outra conversa

> Leia `portal-maranata/docs/PROJETO.md` e `SEGURANCA.md`, na branch `claude/nifty-tesla-gtgoiq`. Quero continuar o app Portal
> Maranata a partir da seção 7. Nunca me peça a senha e não altere nada no portal sem eu confirmar.
