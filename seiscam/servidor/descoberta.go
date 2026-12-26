package main

import (
	"encoding/json"
	"log"
	"net"
	"strings"
	"sync"
	"time"
)

// Busca automática, nos dois sentidos:
//
//	celular -> rede   "SEISCAM?2"           e este computador responde "SEISCAM!{...}"
//	computador -> rede "SEISCAM@{...}"      e o celular livre responde "SEISCAM+{...}": o computador liga para ele
//
// O segundo caminho funciona mesmo com o firewall do Windows fechado, porque a ligação sai daqui.
// Nada nestas mensagens é de confiança: quem prova a identidade é o TLS.
func (c *Central) descoberta(nome string) {
	eu := pacoteJSON(0, map[string]any{"nome": nome, "porta": portaLAN, "chave": c.ident.impressao})[1:]
	if u, err := net.ListenPacket("udp4", ":4860"); err == nil {
		go c.ouvirBusca(u, append([]byte("SEISCAM!"), eu...))
	} else {
		log.Print("resposta à busca indisponível: ", err)
	}
	u, err := net.ListenPacket("udp4", ":0")
	if err != nil {
		log.Print("busca indisponível: ", err)
		return
	}
	go c.ouvirBusca(u, append([]byte("SEISCAM!"), eu...))
	for aviso := append([]byte("SEISCAM@"), eu...); ; time.Sleep(time.Second) {
		for _, d := range difusoes() {
			u.WriteTo(aviso, &net.UDPAddr{IP: d, Port: portaLAN})
		}
	}
}

func (c *Central) ouvirBusca(u net.PacketConn, resp []byte) {
	b := make([]byte, 512)
	var falhas int
	for {
		n, de, err := u.ReadFrom(b)
		if err != nil { // o Windows devolve aqui recusas de envios anteriores
			if falhas++; falhas > 1000 {
				log.Print("busca parou: ", err)
				return
			}
			time.Sleep(20 * time.Millisecond)
			continue
		}
		falhas = 0
		if !redeLocal(de) {
			continue
		}
		switch m := string(b[:n]); {
		case strings.HasPrefix(m, "SEISCAM?2"):
			u.WriteTo(resp, de)
		case strings.HasPrefix(m, "SEISCAM+"):
			var v struct{ Chave string }
			if json.Unmarshal(b[8:n], &v) == nil && v.Chave == c.ident.impressao {
				go c.ligar(de.(*net.UDPAddr).IP.String())
			}
		}
	}
}

var ligando sync.Map

// ligar chama um celular que pediu conexão. Depois de aberta, a conversa é igual à de quem ligou para cá.
func (c *Central) ligar(ip string) {
	if _, ja := ligando.LoadOrStore(ip, true); ja {
		return
	}
	con, err := net.DialTimeout("tcp4", net.JoinHostPort(ip, "4860"), 2*time.Second)
	time.AfterFunc(time.Second, func() { ligando.Delete(ip) })
	if err == nil {
		c.receber(con)
	}
}

// difusoes lista os endereços de difusão de todas as redes ligadas (Wi-Fi, cabo, ancoragem USB).
func difusoes() (r []net.IP) {
	ifs, _ := net.Interfaces()
	for _, i := range ifs {
		if i.Flags&net.FlagUp == 0 || i.Flags&net.FlagLoopback != 0 || i.Flags&net.FlagBroadcast == 0 {
			continue
		}
		as, _ := i.Addrs()
		for _, a := range as {
			n, ok := a.(*net.IPNet)
			if !ok || n.IP.To4() == nil || !redeLocal(&net.TCPAddr{IP: n.IP}) {
				continue
			}
			if d := difusaoDe(n); d != nil {
				r = append(r, d)
			}
		}
	}
	return
}

func difusaoDe(n *net.IPNet) net.IP {
	ip, m := n.IP.To4(), n.Mask
	if len(m) == 16 {
		m = m[12:]
	}
	if ip == nil || len(m) != 4 || m[3] == 255 {
		return nil
	}
	d := make(net.IP, 4)
	for i := range d {
		d[i] = ip[i] | ^m[i]
	}
	return d
}
