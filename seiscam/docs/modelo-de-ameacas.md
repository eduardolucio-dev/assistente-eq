# Modelo de ameaças do SeisCam 1.1

## O que é protegido

1. A imagem e o som do celular.
2. O controle da câmera.
3. O celular e o computador, contra código malicioso que chegue pela conexão.

## Ameaças e defesas

| Ameaça | Defesa |
|---|---|
| Alguém na rede assistir ao vídeo | TLS 1.3 (1.2 no Android 8 e 9) em toda conexão. Sem TLS, o servidor não responde |
| Computador falso se passar pelo seu | O celular memoriza a chave do computador no primeiro contato e só envia imagem a ela. Outro computador precisa de um toque na tela |
| Celular falso ocupar uma câmera | Cada celular tem uma senha própria. Ele não toma posição de outro. Quem foi removido não volta sem ser aceito. Com *Celulares novos entram sozinhos* desmarcado, nenhum aparelho novo entra sem você aceitar |
| Computador falso aprender a senha do celular | A senha é diferente para cada computador, derivada de uma chave do cofre do Android |
| Dados malformados derrubarem o programa | Tamanhos limitados, leitura testada com milhões de entradas aleatórias, limite de conexões por endereço |
| Ataque pela internet | O servidor recusa endereço de fora da rede local. O app não acessa sites |
| Site malicioso controlar o painel pelo navegador | O painel só atende o próprio computador e confere `Host` e `Origin`. CSP bloqueia scripts de fora |
| Programa falso ou DLL plantada ao lado do `.exe` | DLLs só da pasta do Windows, programas do sistema por caminho completo, instalação em *Arquivos de Programas* |
| Malware ganhar poder de administrador pelo instalador | O instalador usa só dados embutidos, e o PowerShell que cria o atalho não herda variáveis do usuário |
| Outro app cobrir a tela para enganar o toque | Janelas por cima bloqueadas (Android 12+); botões da conexão ignoram toque encoberto |
| Biblioteca com falha conhecida ou adulterada | App sem bibliotecas externas. No servidor são quatro, com versão e soma fixas, conferidas a cada alteração |

## O que NÃO é protegido

- **Primeiro contato.** A conexão é automática, sem autorização. Se, na primeira vez, um computador falso estiver na rede e o seu não, o celular pode memorizar o errado. Faça a primeira conexão numa rede de confiança e compare o código de 16 letras do painel (Segurança) com o do app (Conexão).
- **Celular novo na mesma rede.** Enquanto houver posição livre, qualquer celular com o app entra. Depois de conectar os seus, desmarque **Celulares novos entram sozinhos** em Segurança.
- **Aparelho já infectado.** Um malware dentro do celular ou do Windows pode ver a tela e os arquivos. Nenhum app impede isso de fora.
- **Outros programas do mesmo computador** podem abrir as webcams virtuais e o painel em `127.0.0.1`, como fariam com qualquer webcam.
- **Bloqueio do Wi‑Fi.** Interferência ou sobrecarga da rede derruba a conexão. O app volta sozinho depois.
- **Assinatura do `.exe`.** Não há certificado de editor. Confira o SHA‑256.
