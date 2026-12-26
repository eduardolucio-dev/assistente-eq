package main

import (
	"encoding/json"
	"log"
	"net"
	"strings"
	"sync"
	"time"
)

type Ola struct {
	Proto   int    `json:"proto"`
	Segredo string `json:"segredo"`
	Nome    string `json:"nome"`
	Modelo  string `json:"modelo"`
}

// Celular é uma conexão ativa de um aparelho. vaga, tally, estado e rtt são protegidos por Central.mu.
type Celular struct {
	c      *Central
	con    net.Conn
	ip     string
	id     string
	ola    Ola
	vaga   int
	tally  string
	estado json.RawMessage
	rtt    int64
	saida  chan []byte
	fim    chan struct{}
	uma    sync.Once
}

func (t *Celular) enviar(p []byte) {
	select {
	case t.saida <- p:
	case <-t.fim:
	default: // fila cheia: a conexão está travada
		t.fechar()
	}
}
func (t *Celular) fechar() { t.uma.Do(func() { close(t.fim); t.con.Close() }) }
func (t *Celular) ping() {
	t.enviar(pacoteJSON(tComando, map[string]any{"cmd": "ping", "t": time.Now().UnixMilli()}))
}

func limpar(s string, max int) string {
	s = strings.TrimSpace(strings.Map(func(r rune) rune {
		if r < 32 || r == 127 {
			return -1
		}
		return r
	}, s))
	if r := []rune(s); len(r) > max {
		s = string(r[:max])
	}
	return s
}

func (c *Central) ouvirCelulares(l net.Listener) {
	vagas := make(chan struct{}, 32) // limite de conexões simultâneas
	for {
		con, err := l.Accept()
		if err != nil {
			return
		}
		select {
		case vagas <- struct{}{}:
			go func() { defer func() { <-vagas }(); c.atender(con) }()
		default:
			con.Close()
		}
	}
}

func (c *Central) atender(con net.Conn) {
	defer con.Close()
	if t, ok := con.(*net.TCPConn); ok {
		t.SetNoDelay(true)
		t.SetReadBuffer(1 << 20)
	}
	con.SetReadDeadline(time.Now().Add(5 * time.Second))
	p, err := lerPacote(con, 4096)
	if err != nil || p[0] != tOla {
		return
	}
	ip, _, _ := net.SplitHostPort(con.RemoteAddr().String())
	t := &Celular{c: c, con: con, ip: ip, saida: make(chan []byte, 256), fim: make(chan struct{})}
	if json.Unmarshal(p[1:], &t.ola) != nil || t.ola.Proto != 1 || len(t.ola.Segredo) < 32 {
		escreverPacote(con, pacoteJSON(tComando, map[string]any{"cmd": "versao"}))
		return
	}
	t.ola.Nome, t.ola.Modelo = limpar(t.ola.Nome, 40), limpar(t.ola.Modelo, 60)
	if t.ola.Nome == "" {
		t.ola.Nome = t.ola.Modelo
	}
	t.id = idDoSegredo(t.ola.Segredo)
	defer t.fechar()
	go func() {
		for {
			select {
			case p := <-t.saida:
				con.SetWriteDeadline(time.Now().Add(5 * time.Second))
				if escreverPacote(con, p) != nil {
					t.fechar()
					return
				}
			case <-t.fim:
				return
			}
		}
	}()
	c.entrar(t)
	defer c.sair(t)
	log.Printf("celular %q conectou de %s", t.ola.Nome, ip)
	for {
		c.mu.Lock()
		max, prazo := uint32(maxPacote), 8*time.Second
		if t.vaga == 0 { // sem autorização só aceita pacotes pequenos
			max, prazo = 64<<10, 30*time.Second
		}
		c.mu.Unlock()
		con.SetReadDeadline(time.Now().Add(prazo))
		p, err := lerPacote(con, max)
		if err != nil {
			log.Printf("celular %q saiu: %v", t.ola.Nome, err)
			return
		}
		switch p[0] {
		case tVideo, tAudio:
			if midiaValida(p) {
				c.publicar(t, p)
			}
		case tEstado:
			if len(p) < 64<<10 && json.Valid(p[1:]) {
				c.mu.Lock()
				t.estado = json.RawMessage(p[1:])
				c.mu.Unlock()
				c.avisar()
			}
		case tPong:
			var v struct{ T int64 }
			if json.Unmarshal(p[1:], &v) == nil {
				c.mu.Lock()
				t.rtt = max64(0, time.Now().UnixMilli()-v.T)
				c.mu.Unlock()
			}
		}
	}
}

func max64(a, b int64) int64 {
	if a > b {
		return a
	}
	return b
}

// descoberta responde aos celulares que procuram o servidor na rede.
func descoberta(u net.PacketConn, nome string) {
	b := make([]byte, 512)
	resp := append([]byte("SEISCAM!"), pacoteJSON(0, map[string]any{"nome": nome, "porta": portaLAN})[1:]...)
	for {
		n, de, err := u.ReadFrom(b)
		if err != nil {
			return
		}
		if string(b[:n]) == "SEISCAM?1" {
			u.WriteTo(resp, de)
		}
	}
}

// ouvirWebcams atende as webcams virtuais (uma conexão por programa que abriu a câmera).
func (c *Central) ouvirWebcams(l net.Listener) {
	for {
		con, err := l.Accept()
		if err != nil {
			return
		}
		go func() {
			defer con.Close()
			var id [1]byte
			con.SetReadDeadline(time.Now().Add(3 * time.Second))
			if _, err := con.Read(id[:]); err != nil || id[0] > nVagas {
				return
			}
			con.SetReadDeadline(time.Time{})
			s := c.inscrever(int(id[0]), false)
			defer c.desinscrever(s)
			fim := make(chan struct{})
			go func() { con.Read(id[:]); close(fim) }() // detecta o fechamento
			for {
				select {
				case p := <-s.ch:
					con.SetWriteDeadline(time.Now().Add(3 * time.Second))
					if escreverPacote(con, p) != nil {
						return
					}
				case <-fim:
					return
				}
			}
		}()
	}
}
