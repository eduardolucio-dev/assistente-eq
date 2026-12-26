package main

import "bytes"

// Muitos celulares não dizem no vídeo que os quadros já saem na ordem certa. Sem esse aviso, o
// decodificador do computador segura vários quadros "por garantia" (o atraso chega a 4 ou mais).
// semEspera acrescenta o aviso ao SPS (bitstream_restriction do H.264, anexo E) e não toca na imagem.

type leitorSPS struct {
	b    []byte
	p    int
	erro bool
}

func (l *leitorSPS) u(n int) (v uint32) {
	for ; n > 0; n-- {
		if l.p >= len(l.b)*8 {
			l.erro = true
			return 0
		}
		v = v<<1 | uint32(l.b[l.p>>3]>>(7-l.p&7)&1)
		l.p++
	}
	return
}

func (l *leitorSPS) ue() uint32 {
	z := 0
	for l.u(1) == 0 {
		if z++; z > 31 || l.erro {
			l.erro = true
			return 0
		}
	}
	return 1<<z - 1 + l.u(z)
}

func (l *leitorSPS) se() int32 {
	v := l.ue()
	if v&1 == 1 {
		return int32(v/2 + 1)
	}
	return -int32(v / 2)
}

type escritorSPS struct {
	b []byte
	n int
}

func (e *escritorSPS) u(v uint32, n int) {
	for n--; n >= 0; n-- {
		if e.n&7 == 0 {
			e.b = append(e.b, 0)
		}
		e.b[e.n>>3] |= byte(v>>n&1) << (7 - e.n&7)
		e.n++
	}
}

func (e *escritorSPS) ue(v uint32) {
	v++
	t := 0
	for x := v; x > 1; x >>= 1 {
		t++
	}
	e.u(0, t)
	e.u(v, t+1)
}

// lerCabecalhoSPS avança até a marca de VUI e devolve o número de quadros de referência.
func lerCabecalhoSPS(l *leitorSPS) (refs uint32) {
	perfil := l.u(8)
	l.u(16)
	l.ue()
	switch perfil {
	case 100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135:
		croma := l.ue()
		if croma == 3 {
			l.u(1)
		}
		l.ue()
		l.ue()
		l.u(1)
		if l.u(1) == 1 {
			listas := 8
			if croma == 3 {
				listas = 12
			}
			for i := 0; i < listas && !l.erro; i++ {
				if l.u(1) == 0 {
					continue
				}
				tam := 16
				if i >= 6 {
					tam = 64
				}
				ult, prox := int32(8), int32(8)
				for j := 0; j < tam && !l.erro; j++ {
					if prox != 0 {
						prox = (ult + l.se()%256 + 256) % 256
					}
					if prox != 0 {
						ult = prox
					}
				}
			}
		}
	}
	l.ue() // log2_max_frame_num
	switch l.ue() {
	case 0:
		l.ue()
	case 1:
		l.u(1)
		l.ue()
		l.ue()
		for n := l.ue(); n > 0 && !l.erro; n-- {
			l.ue()
		}
	}
	refs = l.ue()
	l.u(1)
	l.ue()
	l.ue()
	if l.u(1) == 0 {
		l.u(1)
	}
	l.u(1)
	if l.u(1) == 1 {
		for i := 0; i < 4; i++ {
			l.ue()
		}
	}
	return
}

func pularHRD(l *leitorSPS) {
	n := l.ue() + 1
	l.u(8)
	for ; n > 0 && !l.erro; n-- {
		l.ue()
		l.ue()
		l.u(1)
	}
	l.u(20)
}

// semEspera recebe um SPS (sem o código inicial). Na dúvida, devolve o original.
func semEspera(sps []byte) []byte {
	if len(sps) < 5 || len(sps) > 512 || sps[0]&31 != 7 {
		return sps
	}
	l := &leitorSPS{b: bytes.ReplaceAll(sps[1:], []byte{0, 0, 3}, []byte{0, 0})}
	refs := lerCabecalhoSPS(l)
	marca := l.p
	temVUI := l.u(1) == 1
	hrd := false
	if temVUI {
		if l.u(1) == 1 && l.u(8) == 255 {
			l.u(32)
		}
		if l.u(1) == 1 {
			l.u(1)
		}
		if l.u(1) == 1 {
			l.u(4)
			if l.u(1) == 1 {
				l.u(24)
			}
		}
		if l.u(1) == 1 {
			l.ue()
			l.ue()
		}
		if l.u(1) == 1 {
			l.u(32)
			l.u(32)
			l.u(1)
		}
		for i := 0; i < 2; i++ {
			if l.u(1) == 1 {
				pularHRD(l)
				hrd = true
			}
		}
		if hrd {
			l.u(1)
		}
		l.u(1)
	}
	restr := l.p
	if temVUI && l.u(1) == 1 || l.erro || refs > 16 { // já informa, ou não entendemos
		return sps
	}
	e := &escritorSPS{}
	c := &leitorSPS{b: l.b}
	if temVUI {
		for i := 0; i < restr; i++ {
			e.u(c.u(1), 1)
		}
	} else {
		for i := 0; i < marca; i++ {
			e.u(c.u(1), 1)
		}
		e.u(1, 1) // VUI presente
		e.u(0, 5) // sem proporção, overscan, vídeo, croma e tempo
		e.u(0, 3) // sem HRD nem pic_struct
	}
	e.u(1, 1) // bitstream_restriction
	e.u(1, 1)
	e.ue(2)
	e.ue(1)
	e.ue(15)
	e.ue(15)
	e.ue(0) // nenhum quadro fora de ordem
	e.ue(max(refs, 1))
	e.u(1, 1) // fim
	r := []byte{sps[0]}
	z := 0
	for _, x := range e.b { // bytes de proteção do H.264
		if z >= 2 && x <= 3 {
			r = append(r, 3)
			z = 0
		}
		if x == 0 {
			z++
		} else {
			z = 0
		}
		r = append(r, x)
	}
	return r
}

// adiantar troca o SPS dentro de um pacote de vídeo com quadro-chave.
func adiantar(p []byte) []byte {
	d := p[10:]
	for i := 0; i+4 < len(d) && i < 256; i++ {
		if d[i] != 0 || d[i+1] != 0 || d[i+2] != 1 || d[i+3]&31 != 7 {
			continue
		}
		ini, fim := i+3, -1
		for j := ini + 1; j+2 < len(d) && j < ini+512; j++ {
			if d[j] == 0 && d[j+1] == 0 && d[j+2] <= 1 {
				fim = j
				break
			}
		}
		if fim < 0 {
			return p
		}
		novo := semEspera(d[ini:fim])
		if len(novo) == fim-ini {
			return p
		}
		r := make([]byte, 0, len(p)+16)
		r = append(r, p[:10+ini]...)
		r = append(r, novo...)
		return append(r, p[10+fim:]...)
	}
	return p
}
