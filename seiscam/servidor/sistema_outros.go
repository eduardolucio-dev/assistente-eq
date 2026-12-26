//go:build !windows

package main

import (
	"fmt"
	"os"
	"os/signal"
)

const ehWindows = false

func webcamsInstaladas() bool { return false }
func instalarWebcams() string { return "As webcams virtuais só existem no Windows." }
func acaoElevada(string) int  { return 1 }
func manterAcordado(bool)     {}
func abrirPasta(string)       {}
func confirmarSaida() bool    { return true }
func falhar(m string)         { fmt.Fprintln(os.Stderr, m); os.Exit(1) }
func abrirJanela(url string) {
	fmt.Println("Abra", url)
	s := make(chan os.Signal, 1)
	signal.Notify(s, os.Interrupt)
	<-s
}

func prioridade()                          {}
func proteger(b []byte) ([]byte, error)    { return b, nil } // só para testes: o arquivo já é 0600
func desproteger(b []byte) ([]byte, error) { return b, nil }
