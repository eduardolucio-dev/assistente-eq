package main

import (
	"encoding/binary"
	"encoding/json"
	"errors"
	"io"
)

// Protocolo entre celular e servidor: [tamanho uint32 BE][tipo][conteúdo].
// Vídeo e áudio: [tipo][pts µs uint64 BE][flags][dados]. O mesmo pacote segue, sem
// alterações, para o painel, o OBS e as webcams virtuais.
const (
	tOla     = 1
	tEstado  = 2
	tVideo   = 3 // H.264 Annex B; quadros-chave levam SPS/PPS
	tAudio   = 4 // PCM 16 bits, mono, 48 kHz
	tPong    = 5
	tSemSina = 6 // servidor -> consumidores: câmera sem sinal
	tComando = 10
	tRecebi  = 11 // servidor -> celular: pts do quadro que chegou

	maxPacote = 8 << 20
	portaLAN  = 4860 // celulares (TCP) e descoberta (UDP)
	portaWeb  = 4861 // painel e OBS, só neste computador
	portaCam  = 4862 // webcams virtuais, só neste computador
)

var errPacote = errors.New("pacote inválido")

func lerPacote(r io.Reader, max uint32) ([]byte, error) {
	var h [4]byte
	if _, err := io.ReadFull(r, h[:]); err != nil {
		return nil, err
	}
	n := binary.BigEndian.Uint32(h[:])
	if n < 1 || n > max {
		return nil, errPacote
	}
	b := make([]byte, n)
	_, err := io.ReadFull(r, b)
	return b, err
}

func escreverPacote(w io.Writer, p []byte) error {
	b := make([]byte, 4+len(p))
	binary.BigEndian.PutUint32(b, uint32(len(p)))
	copy(b[4:], p)
	_, err := w.Write(b)
	return err
}

func pacoteJSON(tipo byte, v any) []byte {
	b, _ := json.Marshal(v)
	return append([]byte{tipo}, b...)
}

func midiaValida(p []byte) bool { return len(p) > 10 }
func ehChave(p []byte) bool     { return p[0] == tVideo && p[9]&1 != 0 }
func ptsDe(p []byte) uint64     { return binary.BigEndian.Uint64(p[1:9]) }
