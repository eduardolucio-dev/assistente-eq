// SeisCam: transforma até 6 celulares Android em câmeras para o OBS, o Estúdio ICM SL2
// e qualquer programa que aceite webcam.
package main

import (
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"time"
)

var versao = "1.1.0"

func main() {
	semJanela := flag.Bool("sem-janela", false, "só o servidor, sem abrir o painel")
	dados := flag.String("dados", "", "pasta de configuração")
	grav := flag.String("gravacoes", "", "pasta das gravações")
	acao := flag.String("acao", "", "uso interno: instalar ou desinstalar")
	flag.Parse()
	if *acao != "" {
		os.Exit(acaoElevada(*acao))
	}
	if *dados == "" {
		d, err := os.UserConfigDir()
		if err != nil {
			d = "."
		}
		*dados = filepath.Join(d, "SeisCam")
	}
	if *grav == "" {
		h, _ := os.UserHomeDir()
		*grav = filepath.Join(h, "Videos", "SeisCam")
	}
	os.MkdirAll(*dados, 0o700)
	if f, err := os.Create(filepath.Join(*dados, "registro.txt")); err == nil && !*semJanela {
		log.SetOutput(f)
	}
	url := fmt.Sprintf("http://127.0.0.1:%d/", portaWeb)

	web, err := net.Listen("tcp4", fmt.Sprintf("127.0.0.1:%d", portaWeb))
	if err != nil {
		if r, e := http.Get(url + "cam.html"); e == nil { // já está aberto: só mostra outra janela
			r.Body.Close()
			if !*semJanela {
				abrirJanela(url)
				return
			}
		}
		falhar(fmt.Sprintf("A porta %d está ocupada por outro programa.\n\n%v", portaWeb, err))
	}
	lan, err := net.Listen("tcp4", fmt.Sprintf(":%d", portaLAN))
	if err != nil {
		falhar(fmt.Sprintf("A porta %d está ocupada por outro programa.\n\n%v", portaLAN, err))
	}
	cam, err := net.Listen("tcp4", fmt.Sprintf("127.0.0.1:%d", portaCam))
	if err != nil {
		falhar(fmt.Sprintf("A porta %d está ocupada por outro programa.\n\n%v", portaCam, err))
	}
	c := novaCentral(*dados, *grav)
	if c.ident, err = abrirIdentidade(*dados); err != nil {
		falhar("Não consegui preparar a chave de segurança deste computador.\n\n" + err.Error())
	}
	prioridade()
	nome, _ := os.Hostname()
	go c.descoberta(limpar(nome, 40))
	go c.laco()
	go c.ouvirCelulares(lan)
	go c.ouvirWebcams(cam)
	srv := &http.Server{Handler: c.rotas(), ReadHeaderTimeout: 5 * time.Second, MaxHeaderBytes: 16 << 10}
	go srv.Serve(web)
	log.Print("SeisCam ", versao, " em ", url)

	sinal := make(chan os.Signal, 1)
	signal.Notify(sinal, os.Interrupt)
	if *semJanela {
		<-sinal
	} else {
		for {
			abrirJanela(url)
			if c.aoVivo() == 0 || confirmarSaida() {
				break
			}
		}
	}
	for n := 1; n <= nVagas; n++ {
		c.gravar(n, false) // fecha os arquivos direito
	}
}

func (c *Central) aoVivo() (n int) {
	c.mu.Lock()
	defer c.mu.Unlock()
	for i := range c.vagas {
		if c.vagas[i].cel != nil {
			n++
		}
	}
	return
}
