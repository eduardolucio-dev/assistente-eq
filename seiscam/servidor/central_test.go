package main

import (
	"net"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func novoCel(t *testing.T, c *Central, k string) (*Celular, net.Conn) {
	a, b := net.Pipe()
	cel := &Celular{c: c, con: a, id: idDoSegredo(k), ola: Ola{Nome: k}, saida: make(chan []byte, 256), fim: make(chan struct{})}
	c.entrar(cel)
	t.Cleanup(func() { a.Close(); b.Close() })
	return cel, b
}

func quadro(chave bool) []byte {
	p := make([]byte, 20)
	p[0] = tVideo
	if chave {
		p[9] = 1
	}
	return p
}

func TestVagas(t *testing.T) {
	c := novaCentral(t.TempDir(), t.TempDir())
	cels := []*Celular{}
	for i := 0; i < 7; i++ {
		cel, _ := novoCel(t, c, strings.Repeat(string(rune('a'+i)), 40))
		cels = append(cels, cel)
	}
	// sem aprovação o vídeo não passa
	s := c.inscrever(1, false)
	c.publicar(cels[0], quadro(true))
	if len(s.ch) != 0 {
		t.Fatal("vídeo de celular não autorizado passou")
	}
	for i := 0; i < 6; i++ {
		if m := c.aprovar(cels[i].id); m != "" || cels[i].vaga != i+1 {
			t.Fatalf("vaga %d: %q %d", i+1, m, cels[i].vaga)
		}
	}
	if m := c.aprovar(cels[6].id); m == "" {
		t.Fatal("aceitou a sétima câmera")
	}
	// só começa no quadro-chave
	c.publicar(cels[0], quadro(false))
	c.publicar(cels[0], quadro(true))
	c.publicar(cels[0], quadro(false))
	if len(s.ch) != 2 {
		t.Fatalf("esperava 2 quadros, vieram %d", len(s.ch))
	}
	// consumidor lento não trava nem recebe vídeo quebrado
	for i := 0; i < 200; i++ {
		c.publicar(cels[0], quadro(false))
	}
	if !s.espera {
		t.Fatal("deveria esperar novo quadro-chave")
	}
	// queda e volta: mesma vaga, sem nova aprovação
	c.sair(cels[2])
	volta, _ := novoCel(t, c, strings.Repeat("c", 40))
	if volta.vaga != 3 {
		t.Fatalf("voltou na vaga %d", volta.vaga)
	}
	// desligada há mais tempo cede a vaga quando não há outra
	c.sair(cels[4])
	if m := c.aprovar(cels[6].id); m != "" || cels[6].vaga != 5 {
		t.Fatalf("reaproveitar vaga: %q %d", m, cels[6].vaga)
	}
}

func TestCorteEsperaQuadroChave(t *testing.T) {
	c := novaCentral(t.TempDir(), t.TempDir())
	a, _ := novoCel(t, c, strings.Repeat("a", 40))
	b, _ := novoCel(t, c, strings.Repeat("b", 40))
	c.aprovar(a.id)
	c.aprovar(b.id)
	s := c.inscrever(0, false)
	c.cortar(1)
	c.publicar(a, quadro(true))
	c.cortar(2)
	c.publicar(b, quadro(false)) // ainda não é chave: a câmera 1 segue no ar
	c.publicar(a, quadro(false))
	if c.programa != 1 || len(s.ch) != 2 {
		t.Fatalf("programa=%d quadros=%d", c.programa, len(s.ch))
	}
	c.publicar(b, quadro(true))
	if c.programa != 2 || len(s.ch) != 3 || b.tally != "programa" {
		t.Fatalf("programa=%d quadros=%d tally=%s", c.programa, len(s.ch), b.tally)
	}
}

func TestConfigRuimNaoDerruba(t *testing.T) {
	d := t.TempDir()
	os.WriteFile(filepath.Join(d, "config.json"), []byte("{quebrado"), 0o600)
	if c := novaCentral(d, d); c.cfg.Aparelhos == nil {
		t.Fatal("sem mapa")
	}
}

func TestSoLocal(t *testing.T) {
	h := novaCentral(t.TempDir(), t.TempDir()).rotas()
	for _, x := range []struct {
		host, origem string
		cod          int
	}{{"127.0.0.1:4861", "", 200}, {"evil.com:4861", "", 403}, {"127.0.0.1:4861", "http://evil.com", 403}, {"localhost:4861", "http://localhost:4861", 200}} {
		r := httptest.NewRequest("GET", "/", nil)
		r.Host = x.host
		if x.origem != "" {
			r.Header.Set("Origin", x.origem)
		}
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != x.cod {
			t.Errorf("%+v: %d", x, w.Code)
		}
	}
}

func TestPacoteInvalido(t *testing.T) {
	c := novaCentral(t.TempDir(), t.TempDir())
	a, b := net.Pipe()
	fim := make(chan bool)
	go func() { c.atender(b); close(fim) }()
	a.Write([]byte{0xff, 0xff, 0xff, 0xff})
	select {
	case <-fim:
	case <-time.After(2 * time.Second):
		t.Fatal("não encerrou conexão inválida")
	}
	a.Close()
}
