package main

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"log"
	"net"
	"os"
	"path/filepath"
	"slices"
	"sort"
	"sync"
	"time"
)

const nVagas = 6

// Aparelho é um celular autorizado, lembrado entre sessões.
type Aparelho struct {
	Vaga     int                        `json:"vaga"`
	Nome     string                     `json:"nome"`
	Modelo   string                     `json:"modelo"`
	Presets  map[string]json.RawMessage `json:"presets,omitempty"`
	UltimoEm int64                      `json:"ultimo"`
}

type Config struct {
	Aparelhos map[string]*Aparelho `json:"aparelhos"`
	Audio     int                  `json:"audio"`               // 0 = segue o Programa; 1..6 = câmera fixa; -1 = mudo
	Trancado  bool                 `json:"trancado"`            // celular novo só entra com Aceitar
	Removidos []string             `json:"removidos,omitempty"` // recusados ou removidos: não voltam sozinhos
}

type Inscrito struct {
	cam    int // 0 = Programa
	audio  bool
	ch     chan []byte
	espera bool // aguardando quadro-chave
}

type Vaga struct {
	cel         *Celular
	quadros     int
	bytes       int
	fps, kbps   float64
	gravador    *Gravador
	ultimaChave time.Time
	chavePend   bool
}

type Central struct {
	mu        sync.Mutex
	cfg       Config
	arquivo   string
	vagas     [nVagas + 1]Vaga
	inscritos map[*Inscrito]bool
	pendentes map[string]*Celular
	programa  int
	proximo   int
	previa    int
	mudou     chan struct{}
	paineis   map[chan []byte]bool
	pastaRec  string
	ident     *Identidade
	conexoes  chan struct{}
	porIP     Limite
}

func novaCentral(pastaCfg, pastaRec string) *Central {
	c := &Central{inscritos: map[*Inscrito]bool{}, pendentes: map[string]*Celular{}, mudou: make(chan struct{}, 1),
		paineis: map[chan []byte]bool{}, arquivo: filepath.Join(pastaCfg, "config.json"), pastaRec: pastaRec, previa: 1,
		conexoes: make(chan struct{}, 32), porIP: Limite{max: 8}}
	if b, err := os.ReadFile(c.arquivo); err == nil {
		if err := json.Unmarshal(b, &c.cfg); err != nil {
			log.Print("configuração ilegível, começando do zero: ", err)
			os.Rename(c.arquivo, c.arquivo+".ruim")
		}
	}
	if c.cfg.Aparelhos == nil {
		c.cfg.Aparelhos = map[string]*Aparelho{}
	}
	for id, a := range c.cfg.Aparelhos {
		if a == nil || a.Vaga < 1 || a.Vaga > nVagas {
			delete(c.cfg.Aparelhos, id)
		}
	}
	return c
}

func (c *Central) salvar() { // com c.mu
	b, _ := json.MarshalIndent(c.cfg, "", " ")
	os.MkdirAll(filepath.Dir(c.arquivo), 0o700)
	tmp := c.arquivo + ".tmp"
	if err := os.WriteFile(tmp, b, 0o600); err == nil {
		err = os.Rename(tmp, c.arquivo)
		if err != nil {
			log.Print("não salvei a configuração: ", err)
		}
	}
}

func (c *Central) avisar() {
	select {
	case c.mudou <- struct{}{}:
	default:
	}
}

func idDoSegredo(s string) string {
	h := sha256.Sum256([]byte(s))
	return hex.EncodeToString(h[:])
}

// entrar registra um celular que acabou de conectar.
func (c *Central) entrar(cel *Celular) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if a := c.cfg.Aparelhos[cel.id]; a != nil {
		c.ocupar(cel, a)
		return
	}
	if v := c.vagaLivre(); v > 0 && !c.cfg.Trancado && !slices.Contains(c.cfg.Removidos, cel.id) {
		a := &Aparelho{Vaga: v, Nome: cel.ola.Nome}
		c.cfg.Aparelhos[cel.id] = a
		c.ocupar(cel, a)
		log.Printf("celular novo %q entrou sozinho como câmera %d", cel.ola.Nome, v)
		return
	}
	if len(c.pendentes) >= 12 {
		cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "lotado"}))
		return
	}
	if v := c.pendentes[cel.id]; v != nil && v != cel {
		v.fechar()
	}
	c.pendentes[cel.id] = cel
	cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "aguarde"}))
	c.avisar()
}

func (c *Central) ocupar(cel *Celular, a *Aparelho) { // com c.mu
	v := &c.vagas[a.Vaga]
	if v.cel != nil && v.cel != cel {
		v.cel.fechar()
	}
	v.cel = cel
	cel.vaga = a.Vaga
	a.Modelo, a.UltimoEm = cel.ola.Modelo, time.Now().Unix()
	c.salvar()
	cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "aceito", "vaga": a.Vaga, "nome": a.Nome}))
	c.tally()
	c.avisar()
}

func (c *Central) sair(cel *Celular) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.pendentes[cel.id] == cel {
		delete(c.pendentes, cel.id)
	}
	if n := cel.vaga; n > 0 && c.vagas[n].cel == cel {
		c.esvaziar(n)
	}
	c.avisar()
}

func (c *Central) esvaziar(n int) { // com c.mu
	v := &c.vagas[n]
	v.cel, v.fps, v.kbps = nil, 0, 0
	for s := range c.inscritos {
		if s.cam == n || s.cam == 0 && c.programa == n {
			c.semSinal(s)
		}
	}
}

func (c *Central) semSinal(s *Inscrito) {
	s.espera = true
	select {
	case s.ch <- []byte{tSemSina}:
	default:
	}
}

func (c *Central) vagaLivre() int { // com c.mu
	for n := 1; n <= nVagas; n++ {
		if id, _ := c.aparelhoDa(n); id == "" {
			return n
		}
	}
	return 0
}

// remover impede que o celular volte sozinho; só com Aceitar.
func (c *Central) remover(id string) { // com c.mu
	if !slices.Contains(c.cfg.Removidos, id) {
		c.cfg.Removidos = append(c.cfg.Removidos, id)
	}
	if n := len(c.cfg.Removidos); n > 100 {
		c.cfg.Removidos = c.cfg.Removidos[n-100:]
	}
	c.salvar()
}

func (c *Central) aprovar(id string) string {
	c.mu.Lock()
	defer c.mu.Unlock()
	cel := c.pendentes[id]
	if cel == nil {
		return "Esse celular já não está mais esperando."
	}
	vaga := c.vagaLivre()
	if vaga == 0 { // todas reservadas: reaproveita a desligada há mais tempo
		var velho *Aparelho
		for _, a := range c.cfg.Aparelhos {
			if c.vagas[a.Vaga].cel == nil && (velho == nil || a.UltimoEm < velho.UltimoEm) {
				velho = a
			}
		}
		if velho == nil {
			return "As 6 câmeras já estão em uso. Remova uma para aceitar outro celular."
		}
		vaga = velho.Vaga
		velhoID, _ := c.aparelhoDa(vaga)
		delete(c.cfg.Aparelhos, velhoID)
	}
	delete(c.pendentes, id)
	c.cfg.Removidos = slices.DeleteFunc(c.cfg.Removidos, func(x string) bool { return x == id })
	a := &Aparelho{Vaga: vaga, Nome: cel.ola.Nome}
	c.cfg.Aparelhos[id] = a
	c.ocupar(cel, a)
	return ""
}

func (c *Central) recusar(id string) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if cel := c.pendentes[id]; cel != nil {
		delete(c.pendentes, id)
		c.remover(id)
		cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "recusado"}))
		time.AfterFunc(500*time.Millisecond, cel.fechar)
	}
	c.avisar()
}

func (c *Central) aparelhoDa(n int) (string, *Aparelho) { // com c.mu
	for id, a := range c.cfg.Aparelhos {
		if a.Vaga == n {
			return id, a
		}
	}
	return "", nil
}

func (c *Central) esquecer(n int) {
	c.mu.Lock()
	defer c.mu.Unlock()
	id, _ := c.aparelhoDa(n)
	if id == "" {
		return
	}
	delete(c.cfg.Aparelhos, id)
	c.remover(id)
	if cel := c.vagas[n].cel; cel != nil {
		cel.vaga = 0
		c.esvaziar(n)
		cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "recusado"}))
		time.AfterFunc(500*time.Millisecond, cel.fechar)
	}
	c.avisar()
}

func (c *Central) trocar(a, b int) string {
	c.mu.Lock()
	defer c.mu.Unlock()
	if a < 1 || b < 1 || a > nVagas || b > nVagas || a == b {
		return ""
	}
	if c.vagas[a].gravador != nil || c.vagas[b].gravador != nil {
		return "Pare a gravação antes de trocar as posições."
	}
	_, x := c.aparelhoDa(a)
	_, y := c.aparelhoDa(b)
	if x != nil {
		x.Vaga = b
	}
	if y != nil {
		y.Vaga = a
	}
	c.vagas[a], c.vagas[b] = c.vagas[b], c.vagas[a]
	for _, n := range []int{a, b} {
		if cel := c.vagas[n].cel; cel != nil {
			cel.vaga = n
			_, ap := c.aparelhoDa(n)
			cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "aceito", "vaga": n, "nome": ap.Nome}))
			c.pedirChave(n)
		}
		for s := range c.inscritos {
			if s.cam == n || s.cam == 0 && c.programa == n {
				c.semSinal(s)
			}
		}
	}
	c.salvar()
	c.tally()
	c.avisar()
	return ""
}

// ---- distribuição

func (c *Central) inscrever(cam int, audio bool) *Inscrito {
	return c.inscreverFila(cam, audio, map[bool]int{false: 10, true: 30}[audio]) // ao vivo: fila curta
}

func (c *Central) inscreverFila(cam int, audio bool, fila int) *Inscrito {
	c.mu.Lock()
	defer c.mu.Unlock()
	s := &Inscrito{cam: cam, audio: audio, ch: make(chan []byte, fila), espera: true}
	c.inscritos[s] = true
	n := cam
	if cam == 0 {
		n = c.programa
	}
	c.pedirChave(n)
	return s
}

func (c *Central) desinscrever(s *Inscrito) {
	c.mu.Lock()
	delete(c.inscritos, s)
	c.mu.Unlock()
}

// pedirChave pede um quadro-chave ao celular, no máximo um a cada 250 ms.
func (c *Central) pedirChave(n int) { // com c.mu
	if n < 1 || n > nVagas || c.vagas[n].cel == nil || c.vagas[n].chavePend {
		return
	}
	v := &c.vagas[n]
	pedir := func() {
		v.ultimaChave = time.Now()
		if v.cel != nil {
			v.cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "chave"}))
		}
	}
	if d := time.Since(v.ultimaChave); d < 250*time.Millisecond {
		v.chavePend = true
		time.AfterFunc(250*time.Millisecond-d, func() { c.mu.Lock(); v.chavePend = false; pedir(); c.mu.Unlock() })
		return
	}
	pedir()
}

func (c *Central) publicar(cel *Celular, p []byte) {
	c.mu.Lock()
	defer c.mu.Unlock()
	n := cel.vaga
	if n < 1 || c.vagas[n].cel != cel {
		return // ainda não autorizado, ou substituído por outra conexão
	}
	v := &c.vagas[n]
	v.bytes += len(p)
	video, chave := p[0] == tVideo, ehChave(p)
	if video {
		v.quadros++
		if c.proximo == n && chave { // corte limpo: só troca quando a nova câmera tem quadro completo
			c.aplicarCorte()
		}
	}
	audioDe := c.cfg.Audio
	if audioDe == 0 {
		audioDe = c.programa
	}
	for s := range c.inscritos {
		if video {
			if s.cam != n && !(s.cam == 0 && c.programa == n) {
				continue
			}
			if s.espera && !chave {
				continue
			}
			s.espera = false
		} else if !s.audio || !(s.cam == n || s.cam == 0 && audioDe == n) {
			continue
		}
		select {
		case s.ch <- p:
		default: // consumidor lento: descarta até o próximo quadro-chave
			if video {
				s.espera = true
				c.pedirChave(n)
			}
		}
	}
}

func (c *Central) cortar(n int) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if n < 0 || n > nVagas || n == c.programa && c.proximo == 0 {
		return
	}
	c.proximo = n
	if n == 0 || c.vagas[n].cel == nil {
		c.aplicarCorte()
		for s := range c.inscritos {
			if s.cam == 0 {
				c.semSinal(s)
			}
		}
		return
	}
	c.pedirChave(n)
	time.AfterFunc(700*time.Millisecond, func() {
		c.mu.Lock()
		if c.proximo == n {
			c.aplicarCorte()
		}
		c.mu.Unlock()
	})
}

func (c *Central) aplicarCorte() { // com c.mu
	c.programa, c.proximo = c.proximo, 0
	for s := range c.inscritos {
		if s.cam == 0 {
			s.espera = true
		}
	}
	c.tally()
	c.avisar()
}

func (c *Central) tally() { // com c.mu
	for n := 1; n <= nVagas; n++ {
		if cel := c.vagas[n].cel; cel != nil {
			e := "livre"
			if n == c.programa {
				e = "programa"
			} else if n == c.previa {
				e = "previa"
			}
			if cel.tally != e {
				cel.tally = e
				cel.enviar(pacoteJSON(tComando, map[string]any{"cmd": "tally", "v": e}))
			}
		}
	}
}

// ---- estado enviado ao painel

type camJSON struct {
	Vaga     int                        `json:"vaga"`
	Online   bool                       `json:"online"`
	Conhecid bool                       `json:"conhecido"`
	Nome     string                     `json:"nome"`
	Modelo   string                     `json:"modelo"`
	IP       string                     `json:"ip"`
	FPS      float64                    `json:"fps"`
	Kbps     float64                    `json:"kbps"`
	RTT      int64                      `json:"rtt"`
	Gravando int64                      `json:"gravando"` // segundos; -1 = não
	Uso      int                        `json:"uso"`      // programas usando a webcam/vista
	Estado   json.RawMessage            `json:"estado,omitempty"`
	Presets  map[string]json.RawMessage `json:"presets"`
}

func (c *Central) estado() []byte {
	ips, instalado := ipsLocais(), webcamsInstaladas() // chamadas ao sistema ficam fora da trava do vídeo
	c.mu.Lock()
	defer c.mu.Unlock()
	cams := []camJSON{}
	for n := 1; n <= nVagas; n++ {
		v := &c.vagas[n]
		j := camJSON{Vaga: n, Gravando: -1, FPS: v.fps, Kbps: v.kbps}
		if _, a := c.aparelhoDa(n); a != nil {
			j.Conhecid, j.Nome, j.Modelo, j.Presets = true, a.Nome, a.Modelo, a.Presets
		}
		if v.cel != nil {
			j.Online, j.IP, j.RTT, j.Estado = true, v.cel.ip, v.cel.rtt, v.cel.estado
		}
		if v.gravador != nil {
			j.Gravando = int64(time.Since(v.gravador.inicio).Seconds())
		}
		cams = append(cams, j)
	}
	pend := []map[string]string{}
	for id, p := range c.pendentes {
		pend = append(pend, map[string]string{"id": id, "nome": p.ola.Nome, "modelo": p.ola.Modelo, "ip": p.ip})
	}
	sort.Slice(pend, func(i, j int) bool { return pend[i]["id"] < pend[j]["id"] })
	b, _ := json.Marshal(map[string]any{"tipo": "estado", "cams": cams, "pendentes": pend, "programa": c.programa,
		"previa": c.previa, "audio": c.cfg.Audio, "ips": ips, "pasta": c.pastaRec, "instalado": instalado,
		"trancado": c.cfg.Trancado, "codigo": codigo(c.ident.impressao),
		"windows": ehWindows, "versao": versao})
	return b
}

func (c *Central) paraPaineis(b []byte) {
	c.mu.Lock()
	defer c.mu.Unlock()
	for ch := range c.paineis {
		select {
		case ch <- b:
		default:
		}
	}
}

func (c *Central) laco() {
	seg := time.NewTicker(time.Second)
	for {
		select {
		case <-c.mudou:
			time.Sleep(60 * time.Millisecond) // agrupa mudanças próximas
		case <-seg.C:
			c.mu.Lock()
			algum := false
			for n := 1; n <= nVagas; n++ {
				v := &c.vagas[n]
				v.fps, v.kbps = float64(v.quadros), float64(v.bytes)*8/1000
				v.quadros, v.bytes = 0, 0
				if v.cel != nil {
					algum = true
					v.cel.ping()
				}
			}
			for _, p := range c.pendentes {
				p.ping()
			}
			c.mu.Unlock()
			manterAcordado(algum)
		}
		c.paraPaineis(c.estado())
	}
}

func ipsLocais() []string {
	r := []string{}
	ifs, _ := net.Interfaces()
	for _, i := range ifs {
		if i.Flags&net.FlagUp == 0 || i.Flags&net.FlagLoopback != 0 {
			continue
		}
		as, _ := i.Addrs()
		for _, a := range as {
			if n, ok := a.(*net.IPNet); ok {
				if v4 := n.IP.To4(); v4 != nil && !v4.IsLinkLocalUnicast() {
					r = append(r, v4.String())
				}
			}
		}
	}
	return r
}
