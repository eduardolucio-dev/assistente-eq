package main

import (
	"bytes"
	"crypto/sha256"
	"crypto/tls"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"net"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func servidorTeste(t *testing.T) (*Central, string) {
	pasta := t.TempDir()
	c := novaCentral(pasta, t.TempDir())
	var err error
	if c.ident, err = abrirIdentidade(pasta); err != nil {
		t.Fatal(err)
	}
	l, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { l.Close() })
	go c.ouvirCelulares(l)
	return c, l.Addr().String()
}

func conectar(t *testing.T, end, segredo string, proto int) *tls.Conn {
	con, err := tls.Dial("tcp", end, &tls.Config{InsecureSkipVerify: true})
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { con.Close() })
	escreverPacote(con, pacoteJSON(tOla, map[string]any{"proto": proto, "segredo": segredo, "nome": "Teste"}))
	return con
}

func comando(t *testing.T, con net.Conn) string {
	con.SetReadDeadline(time.Now().Add(3 * time.Second))
	for {
		p, err := lerPacote(con, 1<<16)
		if err != nil {
			return "fechou"
		}
		var v struct{ Cmd string }
		if p[0] == tComando && json.Unmarshal(p[1:], &v) == nil && v.Cmd != "ping" && v.Cmd != "tally" && v.Cmd != "chave" {
			return v.Cmd
		}
	}
}

func TestEntradaAutomatica(t *testing.T) {
	c, end := servidorTeste(t)
	c.porIP.mu.Lock()
	c.porIP.max = 20 // aqui todos vêm de 127.0.0.1
	c.porIP.mu.Unlock()
	if m := comando(t, conectar(t, end, strings.Repeat("a", 40), 2)); m != "aceito" {
		t.Fatal("celular novo deveria entrar sozinho: ", m)
	}
	c.executar(pedido{Op: "trancar", Ligar: true})
	if m := comando(t, conectar(t, end, strings.Repeat("b", 40), 2)); m != "aguarde" {
		t.Fatal("trancado, o desconhecido deveria esperar: ", m)
	}
	if m := comando(t, conectar(t, end, strings.Repeat("a", 40), 2)); m != "aceito" {
		t.Fatal("trancado, o conhecido deveria entrar: ", m)
	}
	c.executar(pedido{Op: "trancar", Ligar: false})
	c.executar(pedido{Op: "esquecer", Vaga: 1})
	if m := comando(t, conectar(t, end, strings.Repeat("a", 40), 2)); m != "aguarde" {
		t.Fatal("removido não pode voltar sozinho: ", m)
	}
	if m := c.aprovar(idDoSegredo(strings.Repeat("a", 40))); m != "" {
		t.Fatal(m)
	}
	for _, k := range "cdefg" {
		if m := comando(t, conectar(t, end, strings.Repeat(string(k), 40), 2)); m != "aceito" {
			t.Fatal(string(k), m)
		}
	}
	if m := comando(t, conectar(t, end, strings.Repeat("h", 40), 2)); m != "aguarde" {
		t.Fatal("com as 6 reservadas, ninguém pode tomar a posição de outro: ", m)
	}
}

func TestSoFalaCriptografado(t *testing.T) {
	c, end := servidorTeste(t)
	con, _ := net.Dial("tcp", end)
	defer con.Close()
	escreverPacote(con, pacoteJSON(tOla, map[string]any{"proto": 2, "segredo": strings.Repeat("a", 40)}))
	con.SetReadDeadline(time.Now().Add(3 * time.Second))
	b := make([]byte, 200)
	n, _ := con.Read(b)
	if n > 0 && b[0] != 21 { // 21 = alerta do TLS
		t.Fatalf("respondeu sem criptografia: %q", b[:n])
	}
	for _, v := range []uint16{tls.VersionTLS10, tls.VersionTLS11} {
		if x, err := tls.Dial("tcp", end, &tls.Config{InsecureSkipVerify: true, MinVersion: v, MaxVersion: v}); err == nil {
			x.Close()
			t.Fatal("aceitou TLS antigo")
		}
	}
	x, err := tls.Dial("tcp", end, &tls.Config{InsecureSkipVerify: true})
	if err != nil {
		t.Fatal(err)
	}
	defer x.Close()
	h := sha256.Sum256(x.ConnectionState().PeerCertificates[0].RawSubjectPublicKeyInfo)
	if hex.EncodeToString(h[:]) != c.ident.impressao || x.ConnectionState().Version != tls.VersionTLS13 {
		t.Fatal("identidade ou versão diferente")
	}
}

func TestIdentidade(t *testing.T) {
	p := t.TempDir()
	a, _ := abrirIdentidade(p)
	b, _ := abrirIdentidade(p)
	if a.impressao != b.impressao {
		t.Fatal("a identidade mudou ao reabrir")
	}
	if i, _ := os.Stat(filepath.Join(p, arqIdentidade)); i.Mode().Perm() != 0o600 {
		t.Fatal("arquivo da chave legível por outros")
	}
	os.WriteFile(filepath.Join(p, arqIdentidade), []byte("estragado"), 0o600)
	if d, err := abrirIdentidade(p); err != nil || d.impressao == a.impressao {
		t.Fatal("chave estragada deveria gerar outra", err)
	}
	if codigo(strings.Repeat("00", 32)) != "AAAA AAAA AAAA AAAA" {
		t.Fatal(codigo(strings.Repeat("00", 32)))
	}
}

func TestLimites(t *testing.T) {
	_, end := servidorTeste(t)
	var cs []net.Conn
	for i := 0; i < 14; i++ { // conexões mudas não podem ocupar o servidor
		if x, err := net.Dial("tcp", end); err == nil {
			cs = append(cs, x)
			defer x.Close()
		}
	}
	time.Sleep(200 * time.Millisecond)
	vivas := 0
	for _, x := range cs {
		x.SetReadDeadline(time.Now().Add(50 * time.Millisecond))
		if _, err := x.Read(make([]byte, 1)); err != nil && strings.Contains(err.Error(), "timeout") {
			vivas++
		}
	}
	if vivas > 8 {
		t.Fatalf("%d conexões do mesmo endereço", vivas)
	}
	for e, ok := range map[string]bool{"192.168.0.5:1": true, "10.1.1.1:1": true, "172.20.0.1:1": true, "169.254.3.3:1": true, "100.70.0.1:1": true,
		"8.8.8.8:1": false, "172.32.0.1:1": false, "100.128.0.1:1": false, "200.10.2.3:1": false} {
		a, _ := net.ResolveTCPAddr("tcp", e)
		if redeLocal(a) != ok {
			t.Fatal(e)
		}
	}
	_, n, _ := net.ParseCIDR("192.168.8.0/22")
	n.IP = net.IP{192, 168, 9, 7}
	if d := difusaoDe(n); !d.Equal(net.IP{192, 168, 11, 255}) {
		t.Fatal(d)
	}
}

func TestPainelCabecalhosEOrigem(t *testing.T) {
	c := novaCentral(t.TempDir(), t.TempDir())
	for _, x := range []struct {
		host, origem string
		cod          int
	}{{"127.0.0.1:4861", "", 200}, {"localhost:4861", "http://localhost:4861", 200}, {"127.0.0.1:4861", "https://site-malicioso.com", 403},
		{"rebinding.com:4861", "", 403}, {"127.0.0.1:4861", "null", 403}, {"192.168.0.2:4861", "", 403}, {"127.0.0.1:4861", "https://127.0.0.1:4861", 403}} {
		r := httptest.NewRequest("GET", "/", nil)
		r.Host = x.host
		if x.origem != "" {
			r.Header.Set("Origin", x.origem)
		}
		w := httptest.NewRecorder()
		c.rotas().ServeHTTP(w, r)
		if w.Code != x.cod {
			t.Fatalf("%+v: %d", x, w.Code)
		}
		if x.cod == 200 && !strings.Contains(w.Header().Get("Content-Security-Policy"), "script-src 'self'") {
			t.Fatal("sem CSP")
		}
	}
	for _, u := range []string{"/../main.go", "/..%2fconfig.json", "/cam/7", "/cam/..%2f..%2fx"} {
		r := httptest.NewRequest("GET", u, nil)
		r.Host = "127.0.0.1:4861"
		w := httptest.NewRecorder()
		c.rotas().ServeHTTP(w, r)
		if w.Code == 200 {
			t.Fatal("serviu ", u)
		}
	}
}

// SPS High 1920x1080 sem VUI, como o de vários celulares.
func spsSemVUI() []byte {
	e := &escritorSPS{}
	e.u(100, 8)
	e.u(0, 8)
	e.u(42, 8)
	for _, v := range []uint32{0, 1, 0, 0} {
		e.ue(v)
	}
	e.u(0, 2)
	e.ue(0)
	e.ue(0)
	e.ue(0) // POC tipo 0, o que faz o decodificador esperar
	e.ue(1)
	e.u(0, 1)
	e.ue(119)
	e.ue(67)
	e.u(1, 1)
	e.u(1, 1)
	e.u(1, 1)
	for _, v := range []uint32{0, 0, 0, 4} {
		e.ue(v)
	}
	e.u(0, 1)
	e.u(1, 1)
	return append([]byte{0x67}, e.b...)
}

func TestSemEspera(t *testing.T) {
	s := spsSemVUI()
	n := semEspera(s)
	if bytes.Equal(n, s) {
		t.Fatal("não mudou")
	}
	if w, h := dimensoes(n); w != 1920 || h != 1080 {
		t.Fatal(w, h)
	}
	if !bytes.Equal(semEspera(n), n) {
		t.Fatal("mexeu num SPS que já informa")
	}
	p := append(make([]byte, 10), append(append([]byte{0, 0, 0, 1}, s...), 0, 0, 0, 1, 0x68, 1, 0, 0, 0, 1, 0x65, 9)...)
	q := adiantar(p)
	if !bytes.Contains(q, append(n, 0, 0, 0, 1, 0x68, 1)) || !bytes.HasSuffix(q, []byte{0x65, 9}) {
		t.Fatalf("%x", q)
	}
}

func FuzzVideo(f *testing.F) {
	f.Add(append([]byte{0, 0, 0, 1}, spsSemVUI()...))
	f.Add([]byte{0, 0, 1, 0x67, 0x42, 0xC0, 0x1E, 0xDA, 0, 0, 1, 0x68})
	f.Fuzz(func(t *testing.T, d []byte) {
		p := append(make([]byte, 10), d...)
		p[0], p[9] = tVideo, 1
		q := adiantar(p)
		if len(q) > len(p)+64 {
			t.Fatal("cresceu demais")
		}
		for _, n := range nals(q[10:]) {
			dimensoes(n)
		}
	})
}

func FuzzPacote(f *testing.F) {
	f.Add([]byte{0, 0, 0, 2, 1, 2})
	f.Fuzz(func(t *testing.T, d []byte) {
		if p, err := lerPacote(bytes.NewReader(d), 1<<16); err == nil && len(p) == 0 {
			t.Fatal("vazio")
		}
	})
}

func FuzzPainel(f *testing.F) {
	f.Add([]byte(`{"op":"preset","vaga":1,"id":"1","cmd":{"a":1}}`))
	f.Add([]byte(`{"op":"trocar","vaga":1,"para":6}`))
	c := novaCentral(f.TempDir(), f.TempDir())
	c.ident = &Identidade{}
	f.Fuzz(func(t *testing.T, d []byte) {
		var p pedido
		if json.Unmarshal(d, &p) == nil && p.Op != "gravar" {
			c.executar(p)
			c.estado()
		}
	})
}

func FuzzGravacao(f *testing.F) {
	f.Add(append(append([]byte{0, 0, 0, 1}, spsSemVUI()...), 0, 0, 0, 1, 0x68, 1, 0, 0, 0, 1, 0x65, 9), uint64(5000), uint64(1))
	c := novaCentral(f.TempDir(), f.TempDir())
	f.Fuzz(func(t *testing.T, d []byte, a, b uint64) {
		c.pastaRec = t.TempDir()
		g := &Gravador{s: &Inscrito{ch: make(chan []byte, 8)}, parar: make(chan struct{}), pronto: make(chan struct{}), erro: func(string) {}}
		for _, pts := range []uint64{a, b, a + b} {
			for _, tipo := range []byte{tVideo, tAudio} {
				p := append(make([]byte, 10), d...)
				p[0], p[9] = tipo, 1
				binary.BigEndian.PutUint64(p[1:], pts)
				g.s.ch <- p
			}
		}
		go func() {
			for len(g.s.ch) > 0 {
				time.Sleep(50 * time.Microsecond)
			}
			close(g.parar)
		}()
		g.laco(c, "../x")
	})
}
