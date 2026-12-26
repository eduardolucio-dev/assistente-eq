package main

import (
	"encoding/binary"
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
	c.cfg.Trancado = true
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

// Num celular de verdade o som chega antes da imagem do mesmo instante. Isso não pode picotar a gravação.
func TestGravacaoContinuaComSomAdiantado(t *testing.T) {
	pasta := t.TempDir()
	c := novaCentral(t.TempDir(), pasta)
	cel, _ := novoCel(t, c, strings.Repeat("g", 40))
	c.aprovar(cel.id)
	if m := c.gravar(1, true); m != "" {
		t.Fatal(m)
	}
	pacote := func(tipo byte, ms int, chave bool, d []byte) {
		p := binary.BigEndian.AppendUint64([]byte{tipo}, uint64(ms)*1000)
		p = append(p, 0)
		if chave {
			p[9] = 1
		}
		c.publicar(cel, append(p, d...))
		time.Sleep(time.Millisecond)
	}
	sps := []byte{0, 0, 0, 1, 0x67, 0x42, 0xC0, 0x1E, 0xDA, 0x02, 0x80, 0xBF, 0xE5, 0, 0, 0, 1, 0x68, 0xCE, 0x3C, 0x80}
	arquivos := func() int { l, _ := filepath.Glob(filepath.Join(pasta, "*.mkv")); return len(l) }
	video := func(ms int) {
		if ms%1000 == 0 {
			pacote(tVideo, ms, true, append(append([]byte{}, sps...), 0, 0, 0, 1, 0x65, 1, 2, 3))
		} else {
			pacote(tVideo, ms, false, []byte{0, 0, 0, 1, 0x41, 1, 2, 3})
		}
	}
	for ms := 10000; ms < 15000; ms += 100 {
		pacote(tAudio, ms+150, false, make([]byte, 64))
		video(ms)
	}
	if n := arquivos(); n != 1 {
		t.Fatalf("gravação contínua virou %d arquivos", n)
	}
	// O relógio do celular voltou atrás (reiniciou): aí sim, arquivo novo.
	video(2000)
	video(2100)
	c.gravar(1, false)
	if n := arquivos(); n != 2 {
		t.Fatalf("depois de reiniciar esperava 2 arquivos, vieram %d", n)
	}
}
