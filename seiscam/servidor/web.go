package main

import (
	"context"
	"embed"
	"encoding/json"
	"io/fs"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/coder/websocket"
)

//go:embed ui
var uiFS embed.FS

// soLocal aceita apenas acessos feitos por este computador e pelas próprias páginas do SeisCam.
func soLocal(h http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		ok := func(host string) bool {
			p := strconv.Itoa(portaWeb)
			return host == "127.0.0.1:"+p || host == "localhost:"+p
		}
		o := r.Header.Get("Origin")
		if !ok(r.Host) || o != "" && !ok(strings.TrimPrefix(o, "http://")) {
			http.Error(w, "acesso negado", http.StatusForbidden)
			return
		}
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Referrer-Policy", "no-referrer")
		w.Header().Set("X-Frame-Options", "SAMEORIGIN")
		w.Header().Set("Cross-Origin-Resource-Policy", "same-origin")
		w.Header().Set("Cross-Origin-Opener-Policy", "same-origin")
		w.Header().Set("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
		w.Header().Set("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "+
			"connect-src 'self' ws://127.0.0.1:4861 ws://localhost:4861; base-uri 'none'; form-action 'none'; frame-ancestors 'self'")
		h.ServeHTTP(w, r)
	})
}

func (c *Central) rotas() http.Handler {
	sub, _ := fs.Sub(uiFS, "ui")
	m := http.NewServeMux()
	m.Handle("/", http.FileServerFS(sub))
	m.HandleFunc("GET /cam/{n}", func(w http.ResponseWriter, r *http.Request) {
		if n, err := strconv.Atoi(r.PathValue("n")); r.PathValue("n") != "programa" && (err != nil || n < 1 || n > nVagas) {
			http.NotFound(w, r)
			return
		}
		http.ServeFileFS(w, r, sub, "cam.html")
	})
	m.HandleFunc("GET /ws/painel", c.wsPainel)
	m.HandleFunc("GET /ws/video", c.wsVideo)
	return soLocal(m)
}

func (c *Central) wsVideo(w http.ResponseWriter, r *http.Request) {
	n, err := strconv.Atoi(r.URL.Query().Get("cam"))
	if err != nil || n < 0 || n > nVagas {
		http.Error(w, "câmera inválida", 400)
		return
	}
	ws, err := websocket.Accept(w, r, &websocket.AcceptOptions{CompressionMode: websocket.CompressionDisabled})
	if err != nil {
		return
	}
	defer ws.CloseNow()
	ws.SetReadLimit(64)
	ctx, parar := context.WithCancel(r.Context())
	defer parar()
	s := c.inscrever(n, r.URL.Query().Get("audio") == "1")
	defer c.desinscrever(s)
	go func() { // qualquer mensagem da página significa "atrasei, mande um quadro completo"
		defer parar()
		for {
			if _, _, err := ws.Read(ctx); err != nil {
				return
			}
			c.mu.Lock()
			s.espera = true
			cam := s.cam
			if cam == 0 {
				cam = c.programa
			}
			c.pedirChave(cam)
			c.mu.Unlock()
		}
	}()
	for {
		select {
		case <-ctx.Done():
			return
		case p := <-s.ch:
			t, fim := context.WithTimeout(ctx, 3*time.Second)
			err := ws.Write(t, websocket.MessageBinary, p)
			fim()
			if err != nil {
				return
			}
		}
	}
}

type pedido struct {
	Op    string          `json:"op"`
	Vaga  int             `json:"vaga"`
	Para  int             `json:"para"`
	ID    string          `json:"id"`
	Nome  string          `json:"nome"`
	Ligar bool            `json:"ligar"`
	Cmd   json.RawMessage `json:"cmd"`
}

func (c *Central) wsPainel(w http.ResponseWriter, r *http.Request) {
	ws, err := websocket.Accept(w, r, nil)
	if err != nil {
		return
	}
	defer ws.CloseNow()
	ws.SetReadLimit(64 << 10)
	ctx, fim := context.WithCancel(r.Context())
	defer fim()
	ch := make(chan []byte, 16)
	c.mu.Lock()
	c.paineis[ch] = true
	c.mu.Unlock()
	defer func() { c.mu.Lock(); delete(c.paineis, ch); c.mu.Unlock() }()
	ch <- c.estado()
	go func() {
		defer fim()
		for {
			select {
			case <-ctx.Done():
				return
			case b := <-ch:
				t, f := context.WithTimeout(ctx, 5*time.Second)
				err := ws.Write(t, websocket.MessageText, b)
				f()
				if err != nil {
					return
				}
			}
		}
	}()
	for {
		_, b, err := ws.Read(ctx)
		if err != nil {
			return
		}
		var p pedido
		if json.Unmarshal(b, &p) != nil {
			continue
		}
		if m := c.executar(p); m != "" {
			select {
			case ch <- pacoteJSON(0, map[string]any{"tipo": "aviso", "texto": m})[1:]:
			default:
			}
		}
	}
}

// executar aplica um pedido do painel; devolve uma mensagem para o operador, se houver.
func (c *Central) executar(p pedido) string {
	vagaOk := p.Vaga >= 1 && p.Vaga <= nVagas
	switch p.Op {
	case "cmd": // repassa o comando de câmera ao celular
		if !vagaOk || len(p.Cmd) == 0 {
			return ""
		}
		c.mu.Lock()
		if cel := c.vagas[p.Vaga].cel; cel != nil {
			cel.enviar(append([]byte{tComando}, p.Cmd...))
		}
		c.mu.Unlock()
	case "cortar":
		c.cortar(p.Vaga)
	case "previa":
		if vagaOk {
			c.mu.Lock()
			c.previa = p.Vaga
			c.tally()
			c.mu.Unlock()
			c.avisar()
		}
	case "aprovar":
		return c.aprovar(p.ID)
	case "recusar":
		c.recusar(p.ID)
	case "esquecer":
		if vagaOk {
			c.gravar(p.Vaga, false)
			c.esquecer(p.Vaga)
		}
	case "trocar":
		return c.trocar(p.Vaga, p.Para)
	case "nome":
		c.mu.Lock()
		if _, a := c.aparelhoDa(p.Vaga); a != nil {
			if n := limpar(p.Nome, 40); n != "" {
				a.Nome = n
				c.salvar()
			}
		}
		c.mu.Unlock()
		c.avisar()
	case "preset": // cmd vazio apaga
		c.mu.Lock()
		if _, a := c.aparelhoDa(p.Vaga); a != nil && len(p.ID) == 1 && len(p.Cmd) < 4096 {
			if a.Presets == nil {
				a.Presets = map[string]json.RawMessage{}
			}
			if len(p.Cmd) == 0 || string(p.Cmd) == "null" {
				delete(a.Presets, p.ID)
			} else {
				a.Presets[p.ID] = p.Cmd
			}
			c.salvar()
		}
		c.mu.Unlock()
		c.avisar()
	case "trancar":
		c.mu.Lock()
		c.cfg.Trancado = p.Ligar
		c.salvar()
		c.mu.Unlock()
		c.avisar()
	case "audio":
		if p.Para >= -1 && p.Para <= nVagas {
			c.mu.Lock()
			c.cfg.Audio = p.Para
			c.salvar()
			c.mu.Unlock()
			c.avisar()
		}
	case "gravar":
		if vagaOk {
			return c.gravar(p.Vaga, p.Ligar)
		}
		for n := 1; n <= nVagas; n++ {
			if m := c.gravar(n, p.Ligar); m != "" {
				return m
			}
		}
	case "pasta":
		abrirPasta(c.pastaRec)
	case "instalar":
		m := instalarWebcams()
		c.avisar()
		return m
	}
	return ""
}
