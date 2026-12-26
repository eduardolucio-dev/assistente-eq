package main

import (
	_ "embed"
	"errors"
	"fmt"
	"log"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"syscall"
	"time"
	"unsafe"

	webview "github.com/jchv/go-webview2"
	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

const ehWindows = true

//go:embed dll/seiscam64.dll
var dll64 []byte

//go:embed dll/seiscam32.dll
var dll32 []byte

const (
	clsidCam1  = `CLSID\{5E15CA30-6C1A-4B7E-9D21-3A7F10C4E801}\InprocServer32`
	chaveDesin = `SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\SeisCam`
	regraFw    = "SeisCam"
)

var (
	user32   = windows.NewLazySystemDLL("user32.dll")
	kernel32 = windows.NewLazySystemDLL("kernel32.dll")
	shell32  = windows.NewLazySystemDLL("shell32.dll")
)

func init() { // DLLs só da pasta do Windows, nunca da pasta de onde o programa foi aberto
	windows.SetDefaultDllDirectories(windows.LOAD_LIBRARY_SEARCH_SYSTEM32)
}

// prioridade evita que a imagem engasgue quando o OBS ou o Estúdio ocupam o processador.
func prioridade() {
	windows.SetPriorityClass(windows.CurrentProcess(), windows.ABOVE_NORMAL_PRIORITY_CLASS)
}

// proteger cifra com a conta do Windows (DPAPI): copiado para outro computador, o arquivo não abre.
func proteger(b []byte) ([]byte, error) {
	var out windows.DataBlob
	if err := windows.CryptProtectData(&windows.DataBlob{Size: uint32(len(b)), Data: &b[0]}, nil, nil, 0, nil, windows.CRYPTPROTECT_UI_FORBIDDEN, &out); err != nil {
		return nil, err
	}
	defer windows.LocalFree(windows.Handle(unsafe.Pointer(out.Data)))
	return append([]byte{}, unsafe.Slice(out.Data, out.Size)...), nil
}
func desproteger(b []byte) ([]byte, error) {
	if len(b) == 0 {
		return nil, errors.New("arquivo vazio")
	}
	var out windows.DataBlob
	if err := windows.CryptUnprotectData(&windows.DataBlob{Size: uint32(len(b)), Data: &b[0]}, nil, nil, 0, nil, windows.CRYPTPROTECT_UI_FORBIDDEN, &out); err != nil {
		return nil, err
	}
	defer windows.LocalFree(windows.Handle(unsafe.Pointer(out.Data)))
	return append([]byte{}, unsafe.Slice(out.Data, out.Size)...), nil
}

// doWindows devolve o caminho completo de um programa do sistema, para nunca abrir um impostor.
func doWindows(p ...string) string {
	win, err := windows.GetSystemWindowsDirectory()
	if err != nil {
		win = `C:\Windows`
	}
	return filepath.Join(append([]string{win}, p...)...)
}

func caixa(texto string, tipo uintptr) uintptr {
	t, _ := windows.UTF16PtrFromString(texto)
	c, _ := windows.UTF16PtrFromString("SeisCam")
	r, _, _ := user32.NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(t)), uintptr(unsafe.Pointer(c)), tipo)
	return r
}
func falhar(m string) { caixa(m, 0x10); os.Exit(1) }
func confirmarSaida() bool {
	return caixa("Há câmeras conectadas. Se você fechar o SeisCam, elas saem do ar no OBS e no Estúdio.\n\nFechar mesmo assim?", 0x34|0x100) == 6
}

func pastaInstalacao() string {
	p, err := windows.KnownFolderPath(windows.FOLDERID_ProgramFiles, 0)
	if err != nil {
		p = `C:\Program Files`
	}
	return filepath.Join(p, "SeisCam")
}

func webcamsInstaladas() bool {
	k, err := registry.OpenKey(registry.CLASSES_ROOT, clsidCam1, registry.QUERY_VALUE|registry.WOW64_64KEY)
	if err != nil {
		return false
	}
	defer k.Close()
	s, _, err := k.GetStringValue("")
	if err != nil {
		return false
	}
	_, err = os.Stat(s)
	return err == nil
}

// instalarWebcams abre este mesmo programa como administrador para registrar as webcams.
func instalarWebcams() string {
	exe, err := os.Executable()
	if err != nil {
		return err.Error()
	}
	if err := elevado(exe, "-acao instalar"); err != nil {
		if errors.Is(err, windows.ERROR_CANCELLED) {
			return "A instalação foi cancelada."
		}
		return "Não consegui instalar: " + err.Error()
	}
	return "Webcams instaladas. Feche e abra o OBS ou o Estúdio para elas aparecerem."
}

type shellExec struct {
	size                        uint32
	mask                        uint32
	hwnd                        uintptr
	verbo, arquivo, args, pasta *uint16
	mostrar                     int32
	inst, idl                   uintptr
	classe                      *uint16
	hkey                        uintptr
	hot                         uint32
	icone                       uintptr
	proc                        windows.Handle
}

func elevado(exe, args string) error {
	v, _ := windows.UTF16PtrFromString("runas")
	e, _ := windows.UTF16PtrFromString(exe)
	a, _ := windows.UTF16PtrFromString(args)
	s := shellExec{mask: 0x40, verbo: v, arquivo: e, args: a}
	s.size = uint32(unsafe.Sizeof(s))
	if r, _, err := shell32.NewProc("ShellExecuteExW").Call(uintptr(unsafe.Pointer(&s))); r == 0 {
		return err
	}
	if s.proc == 0 {
		return nil
	}
	defer windows.CloseHandle(s.proc)
	if r, _ := windows.WaitForSingleObject(s.proc, 120000); r != windows.WAIT_OBJECT_0 {
		return errors.New("a instalação demorou demais")
	}
	var cod uint32
	windows.GetExitCodeProcess(s.proc, &cod)
	if cod != 0 {
		return fmt.Errorf("código %d (veja %s)", cod, arqLog())
	}
	return nil
}

func arqLog() string { return filepath.Join(pastaInstalacao(), "instalacao.txt") }

func rodar(nome string, args ...string) error {
	c := exec.Command(nome, args...)
	c.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	out, err := c.CombinedOutput()
	log.Printf("%s %q: %v %s", nome, args, err, out)
	return err
}

// trocarArquivo grava mesmo se a versão anterior estiver em uso (o Windows permite renomeá-la).
func trocarArquivo(dest string, b []byte) error {
	if _, err := os.Stat(dest); err == nil {
		velho := fmt.Sprintf("%s.%d.velho", dest, time.Now().UnixNano())
		if err := os.Rename(dest, velho); err != nil {
			return err
		}
		os.Remove(velho)
	}
	return os.WriteFile(dest, b, 0o755)
}

func acaoElevada(acao string) int {
	if !windows.GetCurrentProcessToken().IsElevated() { // ex.: "Desinstalar" nas Configurações do Windows
		if eu, err := os.Executable(); err == nil && elevado(eu, "-acao "+acao) == nil {
			return 0
		}
		return 1
	}
	os.MkdirAll(pastaInstalacao(), 0o755)
	if f, err := os.Create(arqLog()); err == nil {
		defer f.Close()
		log.SetOutput(f)
	}
	dir := pastaInstalacao()
	exe := filepath.Join(dir, "SeisCam.exe")
	d64, d32 := filepath.Join(dir, "seiscam64.dll"), filepath.Join(dir, "seiscam32.dll")
	reg64, reg32 := doWindows("System32", "regsvr32.exe"), doWindows("SysWOW64", "regsvr32.exe")
	netsh := doWindows("System32", "netsh.exe")
	menu, _ := windows.KnownFolderPath(windows.FOLDERID_CommonPrograms, 0)
	atalho := filepath.Join(menu, "SeisCam.lnk")

	switch acao {
	case "instalar":
		if err := os.MkdirAll(dir, 0o755); err != nil {
			log.Print(err)
			return 2
		}
		if v, _ := filepath.Glob(filepath.Join(dir, "*.velho")); v != nil {
			for _, a := range v {
				os.Remove(a)
			}
		}
		eu, _ := os.Executable()
		b, err := os.ReadFile(eu)
		if err == nil && !mesmoArquivo(eu, exe) {
			err = trocarArquivo(exe, b)
		}
		if err == nil {
			err = trocarArquivo(d64, dll64)
		}
		if err == nil {
			err = trocarArquivo(d32, dll32)
		}
		if err != nil {
			log.Print(err)
			return 3
		}
		if rodar(reg64, "/s", d64) != nil {
			return 4
		}
		if _, err := os.Stat(reg32); err == nil && rodar(reg32, "/s", d32) != nil {
			return 5
		}
		rodar(netsh, "advfirewall", "firewall", "delete", "rule", "name="+regraFw)
		// Só o programa instalado, cuja pasta exige administrador para ser alterada. Os demais casos
		// não precisam de regra: o computador é quem liga para o celular.
		for _, proto := range []string{"TCP", "UDP"} {
			rodar(netsh, "advfirewall", "firewall", "add", "rule", "name="+regraFw, "dir=in", "action=allow",
				"program="+exe, "protocol="+proto, fmt.Sprintf("localport=%d", portaLAN), "remoteip=localsubnet", "profile=any")
		}
		if err := criarAtalho(atalho, exe); err != nil {
			log.Print("atalho: ", err)
		}
		if k, _, err := registry.CreateKey(registry.LOCAL_MACHINE, chaveDesin, registry.SET_VALUE); err == nil {
			k.SetStringValue("DisplayName", "SeisCam")
			k.SetStringValue("DisplayVersion", versao)
			k.SetStringValue("DisplayIcon", exe)
			k.SetStringValue("InstallLocation", dir)
			k.SetStringValue("UninstallString", `"`+exe+`" -acao desinstalar`)
			k.SetDWordValue("NoModify", 1)
			k.SetDWordValue("NoRepair", 1)
			k.Close()
		}
		return 0
	case "desinstalar":
		if caixa("Remover as webcams virtuais e o SeisCam deste computador?\n\nSuas gravações não serão apagadas.", 0x24) != 6 {
			return 1
		}
		rodar(reg64, "/u", "/s", d64)
		rodar(reg32, "/u", "/s", d32)
		rodar(netsh, "advfirewall", "firewall", "delete", "rule", "name="+regraFw)
		os.Remove(atalho)
		registry.DeleteKey(registry.LOCAL_MACHINE, chaveDesin)
		// Arquivos em uso (inclusive este .exe) saem na próxima reinicialização.
		arqs, _ := filepath.Glob(filepath.Join(dir, "*"))
		for _, a := range append(arqs, dir) {
			if os.Remove(a) != nil {
				p, _ := windows.UTF16PtrFromString(a)
				windows.MoveFileEx(p, nil, windows.MOVEFILE_DELAY_UNTIL_REBOOT)
			}
		}
		caixa("SeisCam removido.", 0x40)
		return 0
	}
	return 1
}

func mesmoArquivo(a, b string) bool {
	x, e1 := os.Stat(a)
	y, e2 := os.Stat(b)
	return e1 == nil && e2 == nil && os.SameFile(x, y)
}

func criarAtalho(lnk, alvo string) error {
	c := exec.Command(doWindows("System32", "WindowsPowerShell", "v1.0", "powershell.exe"), "-NoProfile", "-NonInteractive", "-Command",
		"$s=(New-Object -ComObject WScript.Shell).CreateShortcut($env:SC_LNK);$s.TargetPath=$env:SC_ALVO;$s.Save()")
	// Ambiente mínimo: este processo é administrador, e variáveis do usuário (PSModulePath, COR_PROFILER)
	// poderiam fazê-lo carregar código de outro programa.
	win := doWindows()
	c.Env = []string{"SystemRoot=" + win, "windir=" + win, "SystemDrive=" + filepath.VolumeName(win), "PATH=" + doWindows("System32"),
		"PSModulePath=" + doWindows("System32", "WindowsPowerShell", "v1.0", "Modules"), "TEMP=" + doWindows("Temp"), "TMP=" + doWindows("Temp"),
		"SC_LNK=" + lnk, "SC_ALVO=" + alvo}
	c.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	return c.Run()
}

func abrirPasta(p string) {
	os.MkdirAll(p, 0o755)
	exec.Command(doWindows("explorer.exe"), p).Start()
}

func manterAcordado(sim bool) {
	if sim { // reinicia o contador de suspensão do sistema e do monitor
		kernel32.NewProc("SetThreadExecutionState").Call(0x1 | 0x2)
	}
}

func abrirJanela(url string) {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	dir, _ := os.UserCacheDir()
	w := webview.NewWithOptions(webview.WebViewOptions{AutoFocus: true, DataPath: filepath.Join(dir, "SeisCam", "janela"),
		WindowOptions: webview.WindowOptions{Title: "SeisCam", Width: 1440, Height: 900, Center: true, IconId: 1}})
	if w != nil {
		defer w.Destroy()
		w.Navigate(url)
		w.Run()
		return
	}
	// Sem WebView2: usa o navegador e mantém o servidor aberto por uma caixa de aviso.
	if rodar(doWindows("System32", "rundll32.exe"), "url.dll,FileProtocolHandler", url) == nil {
		caixa("O painel do SeisCam abriu no navegador:\n"+url+"\n\nDeixe esta janela aberta enquanto usar as câmeras. Clique em OK para encerrar.", 0x40)
		return
	}
	falhar("Não consegui abrir o painel. Acesse " + url + " no navegador.")
}
