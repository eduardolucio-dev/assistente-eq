package main

import (
	"bufio"
	"bytes"
	"encoding/binary"
	"fmt"
	"log"
	"math"
	"os"
	"path/filepath"
	"strings"
	"time"
)

// Gravador salva o H.264 original de uma câmera (sem recodificar) em MKV, com áudio PCM.
// O arquivo continua legível mesmo se o computador desligar no meio.
type Gravador struct {
	inicio time.Time
	s      *Inscrito
	parar  chan struct{}
	pronto chan struct{}
	erro   func(string)
}

func ebmlTam(n uint64) []byte { // tamanho em 8 bytes
	b := make([]byte, 8)
	binary.BigEndian.PutUint64(b, n|1<<56)
	return b
}
func idB(id uint32) []byte {
	b := binary.BigEndian.AppendUint32(nil, id)
	for b[0] == 0 {
		b = b[1:]
	}
	return b
}
func el(id uint32, partes ...[]byte) []byte {
	d := bytes.Join(partes, nil)
	return append(append(idB(id), ebmlTam(uint64(len(d)))...), d...)
}
func elU(id uint32, v uint64) []byte  { return el(id, binary.BigEndian.AppendUint64(nil, v)) }
func elF(id uint32, v float64) []byte { return elU(id, math.Float64bits(v)) }
func elS(id uint32, s string) []byte  { return el(id, []byte(s)) }

func nals(b []byte) [][]byte {
	var r [][]byte
	ini := -1
	for i := 0; i+2 < len(b); i++ {
		if b[i] == 0 && b[i+1] == 0 && b[i+2] == 1 {
			if ini >= 0 {
				r = append(r, bytes.TrimRight(b[ini:i], "\x00"))
			}
			ini = i + 3
			i += 2
		}
	}
	if ini >= 0 && ini < len(b) {
		r = append(r, b[ini:])
	}
	return r
}

type leitorBits struct {
	b []byte
	p int
}

func (l *leitorBits) u(n int) (v uint) {
	for ; n > 0; n-- {
		v <<= 1
		if l.p>>3 < len(l.b) {
			v |= uint(l.b[l.p>>3]>>(7-l.p&7)) & 1
		}
		l.p++
	}
	return
}
func (l *leitorBits) ue() uint {
	z := 0
	for l.u(1) == 0 && z < 32 {
		z++
	}
	return 1<<z - 1 + l.u(z)
}
func (l *leitorBits) se() int {
	v := l.ue()
	if v&1 == 1 {
		return int(v+1) / 2
	}
	return -int(v / 2)
}

// dimensoes lê largura e altura do SPS.
func dimensoes(sps []byte) (int, int) {
	if len(sps) < 5 {
		return 0, 0
	}
	l := &leitorBits{b: bytes.ReplaceAll(sps[1:], []byte{0, 0, 3}, []byte{0, 0})}
	perfil := l.u(8)
	l.u(16)
	l.ue()
	croma := uint(1)
	switch perfil {
	case 100, 110, 122, 244, 44, 83, 86, 118, 128:
		if croma = l.ue(); croma == 3 {
			l.u(1)
		}
		l.ue()
		l.ue()
		l.u(1)
		if l.u(1) == 1 {
			n := 8
			if croma == 3 {
				n = 12
			}
			for i := 0; i < n; i++ {
				if l.u(1) == 1 {
					t, ult, prox := 16, 8, 8
					if i > 5 {
						t = 64
					}
					for j := 0; j < t; j++ {
						if prox != 0 {
							prox = (ult + l.se() + 256) % 256
						}
						if prox != 0 {
							ult = prox
						}
					}
				}
			}
		}
	}
	l.ue()
	if t := l.ue(); t == 0 {
		l.ue()
	} else if t == 1 {
		l.u(1)
		l.se()
		l.se()
		for n := l.ue(); n > 0 && n < 256; n-- {
			l.se()
		}
	}
	l.ue()
	l.u(1)
	w := int(l.ue()+1) * 16
	h := int(l.ue()+1) * 16
	quadro := l.u(1)
	h *= 2 - int(quadro)
	if quadro == 0 {
		l.u(1)
	}
	l.u(1)
	if l.u(1) == 1 {
		e, d, c, b := l.ue(), l.ue(), l.ue(), l.ue()
		w -= int(e+d) * 2
		h -= int(c+b) * 2 * (2 - int(quadro))
	}
	return w, h
}

type mkv struct {
	f       *os.File
	w       *bufio.Writer
	pos     int64
	seg     int64 // início do conteúdo do Segment
	durPos  int64
	seekPos int64
	base    uint64
	cluster int64
	aberto  bool
	ultimo  int64 // fim do arquivo, contando som e imagem
	ultimoV int64 // última imagem; o som chega antes dela e não serve para notar relógio reiniciado
	cues    []byte
	param   []byte
	tamPos  int64 // onde corrigir o tamanho do Cluster atual
}

func (m *mkv) esc(b []byte) error { n, err := m.w.Write(b); m.pos += int64(n); return err }

func criarMKV(nome string, sps, pps []byte, base uint64) (*mkv, error) {
	f, err := os.OpenFile(nome, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o644)
	if err != nil {
		return nil, err
	}
	m := &mkv{f: f, w: bufio.NewWriterSize(f, 1<<20), base: base, param: append(append([]byte{}, sps...), pps...)}
	w, h := dimensoes(sps)
	avcC := append([]byte{1, sps[1], sps[2], sps[3], 0xFF, 0xE1, byte(len(sps) >> 8), byte(len(sps))}, sps...)
	avcC = append(append(avcC, 1, byte(len(pps)>>8), byte(len(pps))), pps...)
	m.esc(el(0x1A45DFA3, elU(0x4286, 1), elU(0x42F7, 1), elU(0x42F2, 4), elU(0x42F3, 8), elS(0x4282, "matroska"), elU(0x4287, 4), elU(0x4285, 2)))
	m.esc(idB(0x18538067))
	m.esc([]byte{1, 255, 255, 255, 255, 255, 255, 255}) // tamanho desconhecido, corrigido ao fechar
	m.seg = m.pos
	m.seekPos = m.pos
	m.esc(el(0xEC, make([]byte, 60))) // espaço para o SeekHead
	info := el(0x1549A966, elU(0x2AD7B1, 1000000), elS(0x4D80, "SeisCam"), elS(0x5741, "SeisCam "+versao), elF(0x4489, 0))
	m.durPos = m.pos + int64(len(info)) - 8
	m.esc(info)
	m.esc(el(0x1654AE6B,
		el(0xAE, elU(0xD7, 1), elU(0x73C5, 1), elU(0x83, 1), elU(0x9C, 0), elS(0x86, "V_MPEG4/ISO/AVC"), el(0x63A2, avcC),
			el(0xE0, elU(0xB0, uint64(w)), elU(0xBA, uint64(h)))),
		el(0xAE, elU(0xD7, 2), elU(0x73C5, 2), elU(0x83, 2), elU(0x9C, 0), elS(0x86, "A_PCM/INT/LIT"),
			el(0xE1, elF(0xB5, 48000), elU(0x9F, 1), elU(0x6264, 16)))))
	return m, m.w.Flush()
}

func (m *mkv) bloco(trilha byte, pts uint64, chave bool, d []byte) error {
	if pts < m.base {
		return nil
	}
	t := int64((pts - m.base) / 1000)
	if !m.aberto || chave && trilha == 1 || t-m.cluster > 30000 || t < m.cluster-30000 {
		if err := m.fecharCluster(); err != nil {
			return err
		}
		if chave {
			m.cues = append(m.cues, el(0xBB, elU(0xB3, uint64(t)), el(0xB7, elU(0xF7, 1), elU(0xF1, uint64(m.pos-m.seg))))...)
		}
		m.esc(idB(0x1F43B675))
		m.tamPos = m.pos
		m.esc([]byte{1, 255, 255, 255, 255, 255, 255, 255})
		m.esc(elU(0xE7, uint64(t)))
		m.cluster, m.aberto = t, true
	}
	fl := byte(0)
	if chave || trilha == 2 {
		fl = 0x80
	}
	r := t - m.cluster
	m.esc(append(idB(0xA3), ebmlTam(uint64(len(d)+4))...))
	m.esc([]byte{0x80 | trilha, byte(r >> 8), byte(r), fl})
	if t > m.ultimo {
		m.ultimo = t
	}
	if trilha == 1 {
		m.ultimoV = t
	}
	return m.esc(d)
}

func (m *mkv) fecharCluster() error {
	if err := m.w.Flush(); err != nil || m.tamPos == 0 {
		return err
	}
	_, err := m.f.WriteAt(ebmlTam(uint64(m.pos-m.tamPos-8)), m.tamPos)
	return err
}

func (m *mkv) fechar() error {
	m.fecharCluster()
	cp := m.pos
	m.esc(el(0x1C53BB6B, m.cues))
	err := m.w.Flush()
	var b [8]byte
	binary.BigEndian.PutUint64(b[:], math.Float64bits(float64(m.ultimo+33)))
	m.f.WriteAt(b[:], m.durPos)
	// 69 bytes reservados: SeekHead + Void
	sh := el(0x114D9B74, el(0x4DBB, el(0x53AB, idB(0x1C53BB6B)), elU(0x53AC, uint64(cp-m.seg))))
	if resto := 69 - len(sh); resto >= 9 {
		m.f.WriteAt(append(sh, el(0xEC, make([]byte, resto-9))...), m.seekPos)
	}
	m.f.WriteAt(ebmlTam(uint64(m.pos-m.seg)), m.seg-8)
	if e := m.f.Close(); err == nil {
		err = e
	}
	return err
}

func (c *Central) gravar(n int, ligar bool) string {
	c.mu.Lock()
	v := &c.vagas[n]
	if !ligar {
		g := v.gravador
		v.gravador = nil
		c.mu.Unlock()
		if g != nil {
			close(g.parar)
			<-g.pronto
			c.avisar()
		}
		return ""
	}
	if v.gravador != nil || v.cel == nil {
		c.mu.Unlock()
		return ""
	}
	nome := fmt.Sprintf("Cam%d", n)
	if _, a := c.aparelhoDa(n); a != nil {
		nome += " " + a.Nome
	}
	g := &Gravador{inicio: time.Now(), parar: make(chan struct{}), pronto: make(chan struct{})}
	v.gravador = g
	c.mu.Unlock()
	if err := os.MkdirAll(c.pastaRec, 0o755); err != nil {
		c.mu.Lock()
		v.gravador = nil
		c.mu.Unlock()
		return "Não consegui criar a pasta de gravações: " + err.Error()
	}
	g.s = c.inscreverFila(n, true, 800) // o disco pode engasgar sem perder quadros
	g.erro = func(m string) {
		c.mu.Lock()
		if v.gravador == g {
			v.gravador = nil
		}
		c.mu.Unlock()
		c.paraPaineis(pacoteJSON(0, map[string]any{"tipo": "aviso", "texto": m})[1:])
		c.avisar()
	}
	go g.laco(c, nome)
	c.avisar()
	return ""
}

func nomeSeguro(s string) string {
	return strings.TrimRight(strings.Map(func(r rune) rune {
		if strings.ContainsRune(`<>:"/\|?*`, r) || r < 32 {
			return '-'
		}
		return r
	}, s), ". ")
}

func (g *Gravador) laco(c *Central, nome string) {
	defer close(g.pronto)
	defer c.desinscrever(g.s)
	var m *mkv
	fechar := func() {
		if m != nil {
			if err := m.fechar(); err != nil {
				log.Print("gravação: ", err)
			}
			m = nil
		}
	}
	defer fechar()
	for {
		var p []byte
		select {
		case p = <-g.s.ch:
		case <-g.parar:
			return
		}
		if !midiaValida(p) {
			continue
		}
		var err error
		if p[0] == tVideo {
			var sps, pps []byte
			var q bytes.Buffer
			for _, n := range nals(p[10:]) {
				if len(n) == 0 {
					continue
				}
				switch n[0] & 31 {
				case 7:
					sps = n
				case 8:
					pps = n
				case 9:
				default:
					binary.Write(&q, binary.BigEndian, uint32(len(n)))
					q.Write(n)
				}
			}
			if ehChave(p) && len(sps) > 3 && len(sps) < 1<<16 && pps != nil && len(pps) < 1<<16 {
				// Resolução ou codificador mudou, ou o celular reiniciou o relógio: novo arquivo.
				if m != nil && (!bytes.Equal(m.param, append(append([]byte{}, sps...), pps...)) || ptsDe(p) < m.base+uint64(m.ultimoV)*1000) {
					fechar()
				}
				for i := 1; m == nil && err == nil && i < 100; i++ {
					suf := ""
					if i > 1 {
						suf = fmt.Sprintf(" (%d)", i)
					}
					arq := filepath.Join(c.pastaRec, nomeSeguro(time.Now().Format("2006-01-02 15-04-05")+" "+nome+suf)+".mkv")
					if m, err = criarMKV(arq, sps, pps, ptsDe(p)); os.IsExist(err) {
						m, err = nil, nil
					}
				}
			}
			if err == nil && m != nil && q.Len() > 0 {
				err = m.bloco(1, ptsDe(p), ehChave(p), q.Bytes())
			}
		} else if p[0] == tAudio && m != nil {
			err = m.bloco(2, ptsDe(p), false, p[10:])
		}
		if err != nil {
			g.erro("A gravação da câmera parou: " + err.Error())
			return
		}
	}
}
