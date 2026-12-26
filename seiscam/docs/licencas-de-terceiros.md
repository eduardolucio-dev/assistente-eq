# Componentes de terceiros

O app Android não inclui nenhuma biblioteca. O `SeisCam.exe` inclui:

| Componente | Versão | Licença |
|---|---|---|
| Go (biblioteca padrão) | 1.27.5 | BSD‑3‑Clause |
| github.com/coder/websocket | 1.8.17 | ISC |
| github.com/jchv/go-webview2 | 20260205173254‑56598839c808 | MIT |
| github.com/jchv/go-winloader | 20250406163304‑c1995be93bd1 | ISC |
| golang.org/x/sys | 0.51.0 | BSD‑3‑Clause |
| WebView2Loader.dll (Microsoft, embutida pela go‑webview2) | a da versão acima | BSD‑3‑Clause (Microsoft) |
| libstdc++ e libgcc (nas DLLs da webcam) | GCC 13 | GPL‑3.0 com a exceção de *runtime*, que permite uso em qualquer programa |

Os textos completos estão no código de cada componente. A licença do próprio SeisCam ainda não foi escolhida pelo dono do repositório; sem ela, valem os direitos autorais normais.
