// simcel finge ser um ou mais celulares, para testar o servidor sem aparelhos (precisa do ffmpeg).
//
//	go run ./simcel -n 6
package main

import (
	"bufio"
	"bytes"
	"crypto/tls"
	"encoding/binary"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"log"
	"math"
	"net"
	"os/exec"
	"strings"
	"sync"
	"time"
)

var srv = flag.String("servidor", "127.0.0.1:4860", "")
var res = flag.Int("res", 1080, "altura do vídeo")

func main() {
	n := flag.Int("n", 6, "quantidade")
	flag.Parse()
	for i := 1; i <= *n; i++ {
		go func() {
			for {
				log.Printf("sim%d: %v", i, rodar(i))
				time.Sleep(time.Second)
			}
		}()
	}
	select {}
}

type cel struct {
	mu  sync.Mutex
	con net.Conn
	s   map[string]any
}

func (c *cel) env(t byte, p []byte) error {
	b := binary.BigEndian.AppendUint32(nil, uint32(len(p)+1))
	c.mu.Lock()
	defer c.mu.Unlock()
	_, err := c.con.Write(append(append(b, t), p...))
	return err
}

func (c *cel) estado() {
	c.mu.Lock()
	b, _ := json.Marshal(map[string]any{"bat": 78, "carregando": true, "temp": 34.5, "termico": 0, "s": c.s, "caps": map[string]any{
		"lentes": []map[string]any{{"id": "0", "nome": "Traseira", "zMin": 0.6, "zMax": 8}, {"id": "1", "nome": "Frontal", "zMin": 1, "zMax": 4}},
		"iso":    []int{50, 3200}, "obt": []int{100000, 41000000}, "ev": []float64{-12, 12, 0.1667}, "focoManual": true, "luz": true, "estab": true, "nitidez": true, "ruido": true,
		"wb": []string{"auto", "incandescente", "fluorescente", "dia", "nublado", "manual"}, "res": []int{720, 1080, 2160}, "fps": []int{24, 30, 60}}})
	c.mu.Unlock()
	c.env(2, b)
}

func midia(chave bool, d []byte) []byte {
	b := binary.BigEndian.AppendUint64(nil, uint64(time.Now().UnixMicro()))
	f := byte(0)
	if chave {
		f = 1
	}
	return append(append(b, f), d...)
}

func rodar(i int) error {
	con, err := tls.Dial("tcp", *srv, &tls.Config{InsecureSkipVerify: true}) // só testes: o app de verdade confere a chave
	if err != nil {
		return err
	}
	defer con.Close()
	c := &cel{con: con, s: map[string]any{"lente": "0", "zoom": 1.0, "dz": 1.0, "px": 0.0, "py": 0.0, "ev": 0, "exp": "auto", "iso": 200, "obt": 16666666, "aeTrava": false,
		"foco": "auto", "focoPos": 0.0, "wb": "auto", "wbK": 5200, "wbTrava": false, "luz": false, "estab": true, "cintila": "60", "ruido": true, "nitidez": 1, "res": *res, "fps": 30, "kbps": 9000,
		"gira": 0, "espelha": false, "vertical": false, "brilho": 0.0, "contraste": 1.0, "satur": 1.0, "calor": 0.0, "mic": true, "ganho": 1.0, "tela": "normal"}}
	nomes := []string{"Púlpito", "Geral", "Louvor", "Teclado", "Bateria", "Entrada"}
	ola, _ := json.Marshal(map[string]any{"proto": 2, "segredo": strings.Repeat(fmt.Sprint(i%10), 40), "nome": nomes[(i-1)%6], "modelo": "Simulado"})
	if err := c.env(1, ola); err != nil {
		return err
	}
	aceito, fim := make(chan bool, 1), make(chan error, 3)
	go func() {
		r := bufio.NewReader(con)
		for {
			var n uint32
			if err := binary.Read(r, binary.BigEndian, &n); err != nil {
				fim <- err
				return
			}
			b := make([]byte, n)
			if _, err := io.ReadFull(r, b); err != nil {
				fim <- err
				return
			}
			if b[0] != 10 {
				continue
			}
			var m struct {
				Cmd string
				V   json.RawMessage
			}
			json.Unmarshal(b[1:], &m)
			switch m.Cmd {
			case "aceito":
				select {
				case aceito <- true:
				default:
				}
				c.estado()
			case "ajustar":
				c.mu.Lock()
				json.Unmarshal(m.V, &c.s)
				c.mu.Unlock()
				c.estado()
			case "ping":
				c.env(5, b[1:])
			case "chave":
			default:
				log.Printf("sim%d: %s", i, b[1:])
			}
		}
	}()
	select {
	case <-aceito:
	case err := <-fim:
		return err
	}
	w := *res * 16 / 9
	cor := []string{"red", "green", "blue", "orange", "purple", "teal"}[(i-1)%6]
	cmd := exec.Command("ffmpeg", "-loglevel", "error", "-re", "-stream_loop", "-1", "-f", "lavfi", "-i",
		fmt.Sprintf("testsrc2=s=%dx%d:r=30,drawbox=w=%d:h=%d:color=%s:t=fill,drawbox=x=0:y=0:w=iw:h=ih:color=%s:t=20", w, *res, w/5, *res/5, cor, cor),
		"-c:v", "libx264", "-threads", "1", "-preset", "ultrafast", "-tune", "zerolatency", "-pix_fmt", "yuv420p", "-b:v", "4M", "-g", "15", "-x264-params", "aud=1:sliced-threads=0:repeat-headers=1", "-f", "h264", "-")
	out, _ := cmd.StdoutPipe()
	if err := cmd.Start(); err != nil {
		return err
	}
	defer func() { cmd.Process.Kill(); cmd.Wait() }()
	t0 := time.Now()
	go func() { // tom de 440 Hz
		for k := 0; ; k++ {
			b := make([]byte, 960*2)
			for j := 0; j < 960; j++ {
				binary.LittleEndian.PutUint16(b[j*2:], uint16(int16(6000*math.Sin(float64(k*960+j)*2*math.Pi*440/48000))))
			}
			time.Sleep(time.Until(t0.Add(time.Duration(k) * 20 * time.Millisecond)))
			if c.env(4, midia(false, b)) != nil {
				return
			}
		}
	}()
	go func() {
		aud := []byte{0, 0, 0, 1, 9}
		var ac []byte
		b := make([]byte, 1<<16)
		for {
			n, err := out.Read(b)
			if err != nil {
				fim <- err
				return
			}
			ac = append(ac, b[:n]...)
			for {
				k := bytes.Index(ac[min(len(ac), 5):], aud)
				if k < 0 {
					break
				}
				q := ac[:k+5]
				if err := c.env(3, midia(bytes.Contains(q, []byte{0, 0, 1, 0x65}), q)); err != nil {
					fim <- err
					return
				}
				ac = append([]byte{}, ac[k+5:]...)
			}
		}
	}()
	return <-fim
}
