# Auditoria do SeisCam 1.1.0

Feita em 26/12/2026 pelo Claude, o mesmo assistente que escreveu o programa. **Não é uma auditoria independente.** Para uso com dados sensíveis, contrate uma empresa especializada.

## Falhas encontradas e corrigidas

| # | Falha | Gravidade | Correção |
|---|---|---|---|
| 1 | Na 1.0, vídeo, som e a senha do celular iam sem criptografia pela rede | alta | TLS obrigatório nos dois sentidos |
| 2 | Na 1.0, o celular não conferia se o computador era o verdadeiro | alta | a chave do computador é memorizada e conferida |
| 3 | Com endereço digitado, qualquer chave seria aceita em toda conexão (achada antes de publicar) | alta | só chave conhecida, ou novo toque em Conectar |
| 4 | O PowerShell do instalador, como administrador, herdava variáveis do usuário | média | ambiente mínimo e fixo |
| 5 | A chave do computador ficaria legível para quem copiasse o arquivo | média | cifrada pela conta do Windows (DPAPI) |
| 6 | Programas e DLLs do sistema chamados pelo nome, sem caminho | média | caminho completo e DLLs só do System32 |
| 7 | O computador podia religar o microfone desligado no celular | média | a escolha feita no celular vence |

## O que foi testado

| Teste | Resultado |
|---|---|
| Antivírus ClamAV, base de 26/12/2026 (3.642.897 assinaturas), com heurística: `.exe`, APK aberto e fechado, DLLs e código | nada encontrado. O arquivo de teste EICAR, incluído de propósito, foi detectado |
| Bibliotecas com falha conhecida (govulncheck, base oficial do Go de 25/12/2026) | nenhuma |
| Senhas ou chaves esquecidas no código e no histórico (gitleaks) | nenhuma |
| Integridade das bibliotecas (`go mod verify`) | todas conferem |
| `WebView2Loader.dll` embutida | código do arquivo confere com a assinatura digital da Microsoft |
| Compilação repetida | `.exe` e APK saem idênticos, byte a byte |
| Protocolos aceitos na porta 4860 (nmap) | só TLS 1.2 e 1.3, nota A. TLS 1.0, 1.1 e conexão sem criptografia são recusados |
| Portas abertas | só a 4860 na rede. 4861 e 4862 apenas no próprio computador |
| Computador impostor na mesma rede (redes isoladas de teste) | não recebeu imagem, nem usando o endereço do verdadeiro |
| Conexão automática com o firewall do computador fechado | conectou em 0,8 s nas vezes seguintes e 2,4 s na primeira |
| Entradas aleatórias em vídeo, pacotes, painel e gravação | cerca de 2,7 milhões, sem queda |
| Condições de corrida (`go test -race`) | nenhuma no programa |
| Memória do conversor de imagem em C++ (ASan e UBSan) | 500 combinações de tamanho, sem erro |
| Painel contra outros sites (`Host`, `Origin`, caminhos forjados) | recusados |
| Proteções do Windows no `.exe` e nas DLLs | ASLR e DEP ligados, nenhuma área gravável e executável |
| Android Lint | nenhum aviso de segurança |
| Análise de código (staticcheck, gosec) | staticcheck limpo. Dos 108 avisos do gosec, os de execução de programas e de arquivos foram revistos um a um; os demais são conversões de número e erros ignorados de propósito |
| APK em Android 11 emulado | conectou sozinho em 2 s, reconectou em 1 s, sem travar |

## Atraso medido

- **Do envio até o quadro decodificado no painel**, com 4 câmeras simuladas em 720p a 30 quadros por segundo no mesmo computador: 6 a 8 ms na mediana, até 16 ms em 95% dos quadros. Não inclui câmera, codificação no celular, Wi‑Fi nem tela.
- **Rede ruim simulada (6 Mb/s para um vídeo de 12 Mb/s):** o atraso subiu a 93 ms, a qualidade baixou em cerca de 2 s e o atraso voltou a menos de 40 ms. Depois de 1,5 s de rede parada, voltou ao normal em cerca de 1 s.

## O que não foi testado

- Celular de verdade, Windows de verdade, OBS e Estúdio ICM SL2. O `.exe` e as webcams foram testados no Wine.
- O caminho completo, da câmera à tela, com seis celulares no Wi‑Fi.
- Outros antivírus. Como o `.exe` não é assinado e a biblioteca da janela carrega uma DLL direto da memória, algum pode dar alarme falso.
- Ataque feito por especialistas humanos.
