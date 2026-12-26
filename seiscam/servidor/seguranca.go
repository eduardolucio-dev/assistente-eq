package main

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/base32"
	"encoding/hex"
	"errors"
	"log"
	"math/big"
	"net"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

// Identidade é a chave deste computador. O celular memoriza a impressão dela no primeiro
// contato e, dali em diante, só transmite para quem provar que tem a mesma chave.
type Identidade struct {
	cfg       *tls.Config
	impressao string // SHA-256 da chave pública, em hexadecimal
}

const arqIdentidade = "identidade.chave"

func abrirIdentidade(pasta string) (*Identidade, error) {
	arq := filepath.Join(pasta, arqIdentidade)
	var k *ecdsa.PrivateKey
	b, err := os.ReadFile(arq)
	switch {
	case err == nil:
		var der []byte
		if der, err = desproteger(b); err == nil {
			k, err = x509.ParseECPrivateKey(der)
		}
		if err != nil { // copiada de outro computador ou corrompida
			log.Print("identidade ilegível, criando outra: ", err)
			os.Rename(arq, arq+".ruim")
			k = nil
		}
	case !errors.Is(err, os.ErrNotExist):
		return nil, err
	}
	if k == nil {
		if k, err = ecdsa.GenerateKey(elliptic.P256(), rand.Reader); err != nil {
			return nil, err
		}
		der, err := x509.MarshalECPrivateKey(k)
		if err != nil {
			return nil, err
		}
		if der, err = proteger(der); err != nil {
			return nil, err
		}
		if err := os.MkdirAll(pasta, 0o700); err != nil {
			return nil, err
		}
		if err := os.WriteFile(arq, der, 0o600); err != nil {
			return nil, err
		}
	}
	n, err := rand.Int(rand.Reader, new(big.Int).Lsh(big.NewInt(1), 120))
	if err != nil {
		return nil, err
	}
	m := &x509.Certificate{SerialNumber: n, Subject: pkix.Name{CommonName: "SeisCam"}, NotBefore: time.Now().AddDate(-1, 0, 0),
		NotAfter: time.Now().AddDate(30, 0, 0), KeyUsage: x509.KeyUsageDigitalSignature, ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth}}
	cert, err := x509.CreateCertificate(rand.Reader, m, m, &k.PublicKey, k)
	if err != nil {
		return nil, err
	}
	pub, err := x509.MarshalPKIXPublicKey(&k.PublicKey)
	if err != nil {
		return nil, err
	}
	h := sha256.Sum256(pub)
	return &Identidade{impressao: hex.EncodeToString(h[:]), cfg: &tls.Config{
		Certificates: []tls.Certificate{{Certificate: [][]byte{cert}, PrivateKey: k}},
		MinVersion:   tls.VersionTLS12, // Android 8 e 9 não têm TLS 1.3; os demais usam 1.3
		CipherSuites: []uint16{tls.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256, tls.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384, tls.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256},
	}}, nil
}

// codigo resume a impressão em 16 letras e números (80 bits), para conferir a olho nas duas telas.
func codigo(impressao string) string {
	b, err := hex.DecodeString(impressao)
	if err != nil || len(b) < 10 {
		return ""
	}
	s := base32.StdEncoding.EncodeToString(b[:10])
	return strings.Join([]string{s[:4], s[4:8], s[8:12], s[12:]}, " ")
}

// redeLocal diz se o endereço é da própria rede. O SeisCam nunca conversa com a internet.
func redeLocal(a net.Addr) bool {
	p, err := netip.ParseAddrPort(a.String())
	if err != nil {
		return false
	}
	ip := p.Addr().Unmap()
	return ip.IsPrivate() || ip.IsLoopback() || ip.IsLinkLocalUnicast() || netip.MustParsePrefix("100.64.0.0/10").Contains(ip)
}

// Limite conta conexões por endereço, para um aparelho não ocupar o lugar dos outros.
type Limite struct {
	mu  sync.Mutex
	por map[string]int
	max int
}

func (l *Limite) entrar(ip string) bool {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.por == nil {
		l.por = map[string]int{}
	}
	if l.por[ip] >= l.max {
		return false
	}
	l.por[ip]++
	return true
}

func (l *Limite) sair(ip string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.por[ip]--; l.por[ip] <= 0 {
		delete(l.por, ip)
	}
}
