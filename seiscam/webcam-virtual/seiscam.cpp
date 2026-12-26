// SeisCam - webcams virtuais DirectShow (6 cameras + Programa).
// O filtro recebe H.264 do servidor em 127.0.0.1:4862, decodifica com o Media Foundation
// e entrega I420/YUY2/NV12 ao programa que abriu a webcam.
#define WIN32_LEAN_AND_MEAN
#include <winsock2.h>
#include <windows.h>
#include <dshow.h>
#include <dvdmedia.h>
#include <ks.h>
#include <ksmedia.h>
#include <ksproxy.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mftransform.h>
#include <mferror.h>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <string>
#include <thread>
#include "imagem.h"

static const GUID IID_IKsPS = {0x31EFAC30, 0x515C, 0x11D0, {0xA9, 0xAA, 0x00, 0xAA, 0x00, 0x61, 0xBE, 0x93}};
static const GUID PSET_PIN = {0x9B00F101, 0x1567, 0x11D1, {0xB3, 0xF1, 0x00, 0xAA, 0x00, 0x37, 0x61, 0xC5}};
static const GUID CAT_CAPTURE = {0xFB6C4281, 0x0353, 0x11D1, {0x90, 0x5F, 0x00, 0x00, 0xC0, 0xCC, 0x16, 0xBA}};
static const GUID SUB_I420 = {0x30323449, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71}};
static const GUID CLSID_DecH264 = {0x62CE7E72, 0x4C71, 0x4D20, {0xB1, 0x5D, 0x45, 0x28, 0x31, 0xA8, 0x7D, 0x9D}};
static const GUID ATR_BAIXA_LAT = {0x9C27891A, 0xED7A, 0x40E1, {0x88, 0xE8, 0xB2, 0x27, 0x27, 0xA0, 0x24, 0xEE}};
static const int N_CAMS = 7;  // 0 = Programa, 1..6 = cameras
static const int PORTA = 4862;

static GUID clsidCam(int n) {
  GUID g = {0x5E15CA30, 0x6C1A, 0x4B7E, {0x9D, 0x21, 0x3A, 0x7F, 0x10, 0xC4, 0xE8, 0x00}};
  g.Data4[7] = (BYTE)n;
  return g;
}
static std::wstring nomeCam(int n) { return n ? L"SeisCam " + std::to_wstring(n) : std::wstring(L"SeisCam Programa"); }

static HINSTANCE g_inst;
static std::atomic<long> g_objetos{0};

template <class T> static void soltar(T*& p) { if (p) { p->Release(); p = nullptr; } }

// ---------------------------------------------------------------- tipos de mídia
struct Modo { int w, h, fps; };
static const Modo MODOS[] = {{1920, 1080, 30}, {1280, 720, 30}, {1920, 1080, 60}, {1280, 720, 60}, {640, 360, 30}, {640, 480, 30}, {3840, 2160, 30}};
static const int N_MODOS = sizeof(MODOS) / sizeof(MODOS[0]);
static const int N_TIPOS = N_MODOS * 3;

static void limparMT(AM_MEDIA_TYPE& m) {
  if (m.cbFormat && m.pbFormat) CoTaskMemFree(m.pbFormat);
  if (m.pUnk) m.pUnk->Release();
  ZeroMemory(&m, sizeof m);
}
static bool copiarMT(AM_MEDIA_TYPE& d, const AM_MEDIA_TYPE& s) {
  d = s; d.pbFormat = nullptr;
  if (s.cbFormat) {
    d.pbFormat = (BYTE*)CoTaskMemAlloc(s.cbFormat);
    if (!d.pbFormat) { d.cbFormat = 0; d.pUnk = nullptr; return false; }
    memcpy(d.pbFormat, s.pbFormat, s.cbFormat);
  }
  if (d.pUnk) d.pUnk->AddRef();
  return true;
}
static AM_MEDIA_TYPE* novoMT(const AM_MEDIA_TYPE& s) {
  AM_MEDIA_TYPE* p = (AM_MEDIA_TYPE*)CoTaskMemAlloc(sizeof *p);
  if (p && !copiarMT(*p, s)) { CoTaskMemFree(p); p = nullptr; }
  return p;
}
static bool criarMT(AM_MEDIA_TYPE& m, int idx) {
  if (idx < 0 || idx >= N_TIPOS) return false;
  const Modo& o = MODOS[idx / 3]; int f = idx % 3;
  ZeroMemory(&m, sizeof m);
  VIDEOINFOHEADER* v = (VIDEOINFOHEADER*)CoTaskMemAlloc(sizeof *v);
  if (!v) return false;
  ZeroMemory(v, sizeof *v);
  v->bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
  v->bmiHeader.biWidth = o.w; v->bmiHeader.biHeight = o.h; v->bmiHeader.biPlanes = 1;
  v->bmiHeader.biBitCount = f == FMT_YUY2 ? 16 : 12;
  v->bmiHeader.biCompression = f == FMT_I420 ? MAKEFOURCC('I', '4', '2', '0') : f == FMT_YUY2 ? MAKEFOURCC('Y', 'U', 'Y', '2') : MAKEFOURCC('N', 'V', '1', '2');
  v->bmiHeader.biSizeImage = (DWORD)tamanhoFormato(f, o.w, o.h);
  v->AvgTimePerFrame = 10000000 / o.fps;
  v->dwBitRate = (DWORD)(((ULONGLONG)v->bmiHeader.biSizeImage * 8 * o.fps) & 0xFFFFFFFF);
  SetRect(&v->rcSource, 0, 0, o.w, o.h); v->rcTarget = v->rcSource;
  m.majortype = MEDIATYPE_Video;
  m.subtype = f == FMT_I420 ? SUB_I420 : f == FMT_YUY2 ? MEDIASUBTYPE_YUY2 : MEDIASUBTYPE_NV12;
  m.bFixedSizeSamples = TRUE; m.lSampleSize = v->bmiHeader.biSizeImage;
  m.formattype = FORMAT_VideoInfo; m.cbFormat = sizeof *v; m.pbFormat = (BYTE*)v;
  return true;
}
// Lê um tipo recebido de fora e diz se conseguimos produzi-lo.
struct Saida { int fmt = 0, w = 0, h = 0; LONGLONG dur = 333333; };
static bool lerMT(const AM_MEDIA_TYPE& m, Saida& s) {
  if (m.majortype != MEDIATYPE_Video || !m.pbFormat) return false;
  const BITMAPINFOHEADER* b; LONGLONG dur;
  if (m.formattype == FORMAT_VideoInfo && m.cbFormat >= sizeof(VIDEOINFOHEADER)) {
    auto v = (const VIDEOINFOHEADER*)m.pbFormat; b = &v->bmiHeader; dur = v->AvgTimePerFrame;
  } else if (m.formattype == FORMAT_VideoInfo2 && m.cbFormat >= sizeof(VIDEOINFOHEADER2)) {
    auto v = (const VIDEOINFOHEADER2*)m.pbFormat; b = &v->bmiHeader; dur = v->AvgTimePerFrame;
  } else return false;
  if (m.subtype == SUB_I420) s.fmt = FMT_I420;
  else if (m.subtype == MEDIASUBTYPE_YUY2) s.fmt = FMT_YUY2;
  else if (m.subtype == MEDIASUBTYPE_NV12) s.fmt = FMT_NV12;
  else return false;
  s.w = b->biWidth; s.h = b->biHeight < 0 ? -b->biHeight : b->biHeight;
  if (s.w < 16 || s.h < 16 || s.w > 4096 || s.h > 4096 || (s.w & 1) || (s.h & 1)) return false;
  s.dur = dur >= 160000 && dur <= 2000000 ? dur : 333333;
  return true;
}
static bool modoConhecido(const Saida& s) {
  for (auto& o : MODOS) if (o.w == s.w && o.h == s.h) return true;
  return false;
}

// ---------------------------------------------------------------- decodificador H.264
typedef HRESULT(WINAPI* PStartup)(ULONG, DWORD);
typedef HRESULT(WINAPI* PShutdown)();
typedef HRESULT(WINAPI* PMediaType)(IMFMediaType**);
typedef HRESULT(WINAPI* PSample)(IMFSample**);
typedef HRESULT(WINAPI* PBuffer)(DWORD, IMFMediaBuffer**);

class Decodificador {
  HMODULE dll = nullptr; PStartup pStart = nullptr; PShutdown pStop = nullptr;
  PMediaType pMT = nullptr; PSample pSample = nullptr; PBuffer pBuf = nullptr;
  IMFTransform* t = nullptr; bool mf = false;
  int cw = 0, ch = 0, stride = 0, vx = 0, vy = 0, vw = 0, vh = 0;  // codificado e visível
  bool escolherSaida() {
    for (DWORD i = 0;; i++) {
      IMFMediaType* mt = nullptr;
      if (FAILED(t->GetOutputAvailableType(0, i, &mt))) return false;
      GUID sub = {}; mt->GetGUID(MF_MT_SUBTYPE, &sub);
      if (sub != MFVideoFormat_NV12) { mt->Release(); continue; }
      HRESULT hr = t->SetOutputType(0, mt, 0);
      UINT64 fs = 0; mt->GetUINT64(MF_MT_FRAME_SIZE, &fs);
      cw = (int)(fs >> 32); ch = (int)(fs & 0xFFFFFFFF);
      UINT32 st = 0; stride = SUCCEEDED(mt->GetUINT32(MF_MT_DEFAULT_STRIDE, &st)) && (INT32)st >= cw ? (int)st : cw;
      vx = vy = 0; vw = cw; vh = ch;
      MFVideoArea a; UINT32 n = 0;
      if (SUCCEEDED(mt->GetBlob(MF_MT_MINIMUM_DISPLAY_APERTURE, (UINT8*)&a, sizeof a, &n)) && n == sizeof a) {
        vx = a.OffsetX.value; vy = a.OffsetY.value; vw = a.Area.cx; vh = a.Area.cy;
      }
      if (vh == 1088) vh = 1080;
      if (vx < 0 || vy < 0 || vw < 2 || vh < 2 || vx + vw > cw || vy + vh > ch) { vx = vy = 0; vw = cw; vh = ch; }
      vx &= ~1; vy &= ~1; vw &= ~1; vh &= ~1;
      mt->Release();
      return SUCCEEDED(hr);
    }
  }
  bool copiar(IMFMediaBuffer* b, Quadro& q) {
    BYTE* p = nullptr; DWORD max = 0, len = 0;
    if (cw < 2 || ch < 2 || FAILED(b->Lock(&p, &max, &len))) return false;
    // Alguns decodificadores usam linhas alinhadas; o tamanho do buffer confirma o layout.
    int st = stride; bool ok = len >= (DWORD)((size_t)st * ch * 3 / 2);
    if (!ok && len >= (DWORD)((size_t)cw * ch * 3 / 2)) { st = cw; ok = true; }
    if (ok) {
      q.w = vw; q.h = vh; q.nv12.resize((size_t)vw * vh * 3 / 2);
      BYTE* d = q.nv12.data();
      for (int y = 0; y < vh; y++, d += vw) memcpy(d, p + (size_t)(vy + y) * st + vx, vw);
      const BYTE* uv = p + (size_t)st * ch;
      for (int y = 0; y < vh / 2; y++, d += vw) memcpy(d, uv + (size_t)(vy / 2 + y) * st + vx, vw);
    }
    b->Unlock();
    return ok;
  }
  template <class F> void drenar(F&& novo) {
    for (int guarda = 0; guarda < 64; guarda++) {
      MFT_OUTPUT_STREAM_INFO si = {};
      if (FAILED(t->GetOutputStreamInfo(0, &si))) return;
      MFT_OUTPUT_DATA_BUFFER o = {}; IMFMediaBuffer* mb = nullptr;
      bool proprio = (si.dwFlags & (MFT_OUTPUT_STREAM_PROVIDES_SAMPLES | MFT_OUTPUT_STREAM_CAN_PROVIDE_SAMPLES)) != 0;
      if (!proprio) {
        DWORD cb = si.cbSize; DWORD min = (DWORD)((size_t)(stride > cw ? stride : cw) * ch * 3 / 2);
        if (cb < min) cb = min;
        if (cb < 4096) cb = 4096;
        if (FAILED(pSample(&o.pSample)) || FAILED(pBuf(cb, &mb))) { soltar(o.pSample); return; }
        o.pSample->AddBuffer(mb); soltar(mb);
      }
      DWORD st = 0; HRESULT hr = t->ProcessOutput(0, 1, &o, &st);
      if (o.pEvents) o.pEvents->Release();
      if (hr == MF_E_TRANSFORM_STREAM_CHANGE) { soltar(o.pSample); if (!escolherSaida()) return; continue; }
      if (FAILED(hr)) { soltar(o.pSample); return; }
      if (o.pSample && SUCCEEDED(o.pSample->ConvertToContiguousBuffer(&mb))) {
        Quadro q; if (copiar(mb, q)) novo(q);
        soltar(mb);
      }
      soltar(o.pSample);
    }
  }
 public:
  bool abrir() {
    if (t) return true;
    if (!dll) {
      dll = LoadLibraryExW(L"mfplat.dll", nullptr, 0x800 /* LOAD_LIBRARY_SEARCH_SYSTEM32 */);
      if (!dll) return false;
      pStart = (PStartup)(void*)GetProcAddress(dll, "MFStartup"); pStop = (PShutdown)(void*)GetProcAddress(dll, "MFShutdown");
      pMT = (PMediaType)(void*)GetProcAddress(dll, "MFCreateMediaType"); pSample = (PSample)(void*)GetProcAddress(dll, "MFCreateSample");
      pBuf = (PBuffer)(void*)GetProcAddress(dll, "MFCreateMemoryBuffer");
    }
    if (!pStart || !pStop || !pMT || !pSample || !pBuf) return false;
    if (!mf) { if (FAILED(pStart(MF_VERSION, MFSTARTUP_LITE))) return false; mf = true; }
    if (FAILED(CoCreateInstance(CLSID_DecH264, nullptr, CLSCTX_INPROC_SERVER, IID_IMFTransform, (void**)&t))) { t = nullptr; return false; }
    IMFAttributes* a = nullptr;
    if (SUCCEEDED(t->GetAttributes(&a)) && a) { a->SetUINT32(ATR_BAIXA_LAT, 1); a->Release(); }
    IMFMediaType* in = nullptr;
    if (FAILED(pMT(&in))) { soltar(t); return false; }
    in->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video); in->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_H264);
    in->SetUINT32(MF_MT_INTERLACE_MODE, MFVideoInterlace_MixedInterlaceOrProgressive);
    in->SetUINT64(MF_MT_FRAME_SIZE, ((UINT64)1920 << 32) | 1080);
    HRESULT hr = t->SetInputType(0, in, 0); in->Release();
    if (FAILED(hr) || !escolherSaida()) { soltar(t); return false; }
    t->ProcessMessage(MFT_MESSAGE_NOTIFY_BEGIN_STREAMING, 0);
    t->ProcessMessage(MFT_MESSAGE_NOTIFY_START_OF_STREAM, 0);
    return true;
  }
  template <class F> bool decodificar(const uint8_t* d, size_t n, LONGLONG pts, F&& novo) {
    IMFSample* s = nullptr; IMFMediaBuffer* b = nullptr; BYTE* p = nullptr;
    if (FAILED(pBuf((DWORD)n, &b))) return false;
    if (FAILED(b->Lock(&p, nullptr, nullptr))) { b->Release(); return false; }
    memcpy(p, d, n); b->Unlock(); b->SetCurrentLength((DWORD)n);
    if (FAILED(pSample(&s))) { b->Release(); return false; }
    s->AddBuffer(b); b->Release(); s->SetSampleTime(pts); s->SetSampleDuration(333333);
    HRESULT hr = t->ProcessInput(0, s, 0);
    if (hr == MF_E_NOTACCEPTING) { drenar(novo); hr = t->ProcessInput(0, s, 0); }
    s->Release();
    if (FAILED(hr)) return false;
    drenar(novo);
    return true;
  }
  void fechar() { soltar(t); }
  ~Decodificador() { fechar(); if (mf) pStop(); if (dll) FreeLibrary(dll); }
};

// ---------------------------------------------------------------- recepção do servidor
class Receptor {
  int cam; std::atomic<bool> parar{false}; std::thread th;
  std::mutex mx; Quadro atual, vazio; bool temSinal = false; ULONGLONG visto = 0;
  std::condition_variable cv; uint64_t serie = 0;
  std::mutex mxs; SOCKET sk = INVALID_SOCKET;

  bool ler(SOCKET s, uint8_t* p, size_t n) {
    while (n) { int r = recv(s, (char*)p, (int)(n > 1 << 20 ? 1 << 20 : n), 0); if (r <= 0) return false; p += r; n -= r; }
    return true;
  }
  void sessao(SOCKET s, Decodificador& dec) {
    char id = (char)cam; if (send(s, &id, 1, 0) != 1) return;
    std::vector<uint8_t> b; bool esperaChave = true;
    while (!parar) {
      uint8_t h[4]; if (!ler(s, h, 4)) return;
      uint32_t n = (uint32_t)h[0] << 24 | h[1] << 16 | h[2] << 8 | h[3];
      if (n < 1 || n > 8u << 20) return;
      b.resize(n); if (!ler(s, b.data(), n)) return;
      if (b[0] == 6) { std::lock_guard<std::mutex> g(mx); temSinal = false; esperaChave = true; continue; }
      if (b[0] != 3 || n < 11) continue;
      LONGLONG pts = 0; for (int i = 1; i <= 8; i++) pts = pts << 8 | b[i];
      if (esperaChave && !(b[9] & 1)) continue;
      if (!dec.abrir()) { esperaChave = true; Sleep(200); continue; }
      esperaChave = false;
      if (!dec.decodificar(b.data() + 10, n - 10, pts * 10, [&](Quadro& q) {
            std::lock_guard<std::mutex> g(mx); std::swap(atual, q); temSinal = true; visto = GetTickCount64(); serie++; cv.notify_all(); })) {
        dec.fechar(); esperaChave = true;
      }
    }
  }
  void rodar() {
    HRESULT co = CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    WSADATA w; bool ws = WSAStartup(MAKEWORD(2, 2), &w) == 0;
    { Decodificador dec;
      while (ws && !parar) {
        SOCKET s = socket(AF_INET, SOCK_STREAM, 0);
        if (s != INVALID_SOCKET) {
          sockaddr_in a = {}; a.sin_family = AF_INET; a.sin_port = htons(PORTA); a.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
          { std::lock_guard<std::mutex> g(mxs); sk = s; }
          if (!parar && connect(s, (sockaddr*)&a, sizeof a) == 0) {
            int fila = 256 << 10; setsockopt(s, SOL_SOCKET, SO_RCVBUF, (char*)&fila, sizeof fila);
            int um = 1; setsockopt(s, IPPROTO_TCP, TCP_NODELAY, (char*)&um, sizeof um);
            sessao(s, dec);
          }
          { std::lock_guard<std::mutex> g(mxs); sk = INVALID_SOCKET; closesocket(s); }
          { std::lock_guard<std::mutex> g(mx); temSinal = false; }
          dec.fechar();
        }
        for (int i = 0; i < 10 && !parar; i++) Sleep(100);
      }
    }
    if (ws) WSACleanup();
    if (SUCCEEDED(co)) CoUninitialize();
  }
 public:
  explicit Receptor(int c) : cam(c) { semSinal(vazio, c); th = std::thread([this] { rodar(); }); }
  ~Receptor() {
    parar = true;
    { std::lock_guard<std::mutex> g(mxs); if (sk != INVALID_SOCKET) shutdown(sk, SD_BOTH); }
    th.join();
  }
  // Espera a imagem nova chegar (ou o prazo vencer), para entregá-la na hora e não na próxima batida do relógio.
  void esperar(uint64_t& vista, int ms) {
    std::unique_lock<std::mutex> g(mx);
    cv.wait_for(g, std::chrono::milliseconds(ms), [&] { return serie != vista; });
    vista = serie;
  }
  void quadro(int w, int h, std::vector<uint8_t>& out) {
    std::lock_guard<std::mutex> g(mx);
    encaixar(temSinal && GetTickCount64() - visto < 3000 ? atual : vazio, w, h, out);
  }
};

// ---------------------------------------------------------------- filtro e pino
class Filtro;
class Pino : public IPin, public IAMStreamConfig, public IKsPropertySet {
 public:
  Filtro* f; IPin* par = nullptr; IMemInputPin* entrada = nullptr; IMemAllocator* aloc = nullptr;
  AM_MEDIA_TYPE mt = {}; AM_MEDIA_TYPE pref = {}; bool temPref = false;
  std::thread th; std::atomic<bool> parar{true};
  explicit Pino(Filtro* x) : f(x) {}
  ~Pino() { limparMT(mt); limparMT(pref); }

  STDMETHODIMP QueryInterface(REFIID r, void** p) override;
  STDMETHODIMP_(ULONG) AddRef() override;
  STDMETHODIMP_(ULONG) Release() override;

  // IPin
  STDMETHODIMP Connect(IPin* rx, const AM_MEDIA_TYPE* q) override;
  STDMETHODIMP ReceiveConnection(IPin*, const AM_MEDIA_TYPE*) override { return E_UNEXPECTED; }
  STDMETHODIMP Disconnect() override;
  STDMETHODIMP ConnectedTo(IPin** p) override { if (!p) return E_POINTER; *p = par; if (!par) return VFW_E_NOT_CONNECTED; par->AddRef(); return S_OK; }
  STDMETHODIMP ConnectionMediaType(AM_MEDIA_TYPE* p) override {
    if (!p) return E_POINTER;
    if (!par) { ZeroMemory(p, sizeof *p); return VFW_E_NOT_CONNECTED; }
    return copiarMT(*p, mt) ? S_OK : E_OUTOFMEMORY;
  }
  STDMETHODIMP QueryPinInfo(PIN_INFO* i) override;
  STDMETHODIMP QueryDirection(PIN_DIRECTION* d) override { if (!d) return E_POINTER; *d = PINDIR_OUTPUT; return S_OK; }
  STDMETHODIMP QueryId(LPWSTR* id) override {
    if (!id) return E_POINTER;
    *id = (LPWSTR)CoTaskMemAlloc(16); if (!*id) return E_OUTOFMEMORY;
    wcscpy(*id, L"Capture"); return S_OK;
  }
  STDMETHODIMP QueryAccept(const AM_MEDIA_TYPE* m) override { Saida s; return m && lerMT(*m, s) && modoConhecido(s) ? S_OK : S_FALSE; }
  STDMETHODIMP EnumMediaTypes(IEnumMediaTypes** e) override;
  STDMETHODIMP QueryInternalConnections(IPin**, ULONG*) override { return E_NOTIMPL; }
  STDMETHODIMP EndOfStream() override { return E_UNEXPECTED; }
  STDMETHODIMP BeginFlush() override { return E_UNEXPECTED; }
  STDMETHODIMP EndFlush() override { return E_UNEXPECTED; }
  STDMETHODIMP NewSegment(REFERENCE_TIME, REFERENCE_TIME, double) override { return S_OK; }

  // IAMStreamConfig
  STDMETHODIMP SetFormat(AM_MEDIA_TYPE* m) override;
  STDMETHODIMP GetFormat(AM_MEDIA_TYPE** p) override {
    if (!p) return E_POINTER;
    AM_MEDIA_TYPE t = {};
    if (par) *p = novoMT(mt); else if (temPref) *p = novoMT(pref); else { if (!criarMT(t, 0)) return E_OUTOFMEMORY; *p = novoMT(t); limparMT(t); }
    return *p ? S_OK : E_OUTOFMEMORY;
  }
  STDMETHODIMP GetNumberOfCapabilities(int* n, int* t) override { if (!n || !t) return E_POINTER; *n = N_TIPOS; *t = sizeof(VIDEO_STREAM_CONFIG_CAPS); return S_OK; }
  STDMETHODIMP GetStreamCaps(int i, AM_MEDIA_TYPE** p, BYTE* c) override {
    if (!p || !c) return E_POINTER;
    if (i < 0) return E_INVALIDARG;
    AM_MEDIA_TYPE t; if (i >= N_TIPOS) return S_FALSE;
    if (!criarMT(t, i)) return E_OUTOFMEMORY;
    *p = novoMT(t);
    auto v = (VIDEOINFOHEADER*)t.pbFormat; auto k = (VIDEO_STREAM_CONFIG_CAPS*)c; ZeroMemory(k, sizeof *k);
    SIZE z = {v->bmiHeader.biWidth, v->bmiHeader.biHeight};
    k->guid = FORMAT_VideoInfo; k->InputSize = k->MinCroppingSize = k->MaxCroppingSize = k->MinOutputSize = k->MaxOutputSize = z;
    k->CropGranularityX = k->CropGranularityY = k->CropAlignX = k->CropAlignY = 1;
    k->MinFrameInterval = k->MaxFrameInterval = v->AvgTimePerFrame;
    k->MinBitsPerSecond = k->MaxBitsPerSecond = (LONG)(v->dwBitRate & 0x7FFFFFFF);
    limparMT(t);
    return *p ? S_OK : E_OUTOFMEMORY;
  }

  // IKsPropertySet: identifica o pino como captura
  STDMETHODIMP Set(REFGUID, DWORD, LPVOID, DWORD, LPVOID, DWORD) override { return E_NOTIMPL; }
  STDMETHODIMP Get(REFGUID s, DWORD id, LPVOID, DWORD, LPVOID d, DWORD n, DWORD* r) override {
    if (s != PSET_PIN) return E_PROP_SET_UNSUPPORTED;
    if (id != 0) return E_PROP_ID_UNSUPPORTED;
    if (!d && !r) return E_POINTER;
    if (r) *r = sizeof(GUID);
    if (!d) return S_OK;
    if (n < sizeof(GUID)) return E_UNEXPECTED;
    *(GUID*)d = CAT_CAPTURE; return S_OK;
  }
  STDMETHODIMP QuerySupported(REFGUID s, DWORD id, DWORD* t) override {
    if (s != PSET_PIN) return E_PROP_SET_UNSUPPORTED;
    if (id != 0) return E_PROP_ID_UNSUPPORTED;
    if (t) *t = KSPROPERTY_SUPPORT_GET;
    return S_OK;
  }

  HRESULT ligar(IPin* rx, const AM_MEDIA_TYPE& m);
  void iniciar(); void terminar(); void transmitir();
};

class Filtro : public IBaseFilter, public IAMFilterMiscFlags {
 public:
  std::atomic<ULONG> refs{1}; int cam; Pino pino; std::recursive_mutex mx;
  std::atomic<int> estado{State_Stopped}; IFilterGraph* grafo = nullptr; IReferenceClock* relogio = nullptr;
  std::wstring nome; std::atomic<LONGLONG> inicio{0};
  explicit Filtro(int c) : cam(c), pino(this), nome(nomeCam(c)) { g_objetos++; }
  ~Filtro() { pino.terminar(); estado = State_Stopped; pino.Disconnect(); soltar(relogio); g_objetos--; }

  STDMETHODIMP QueryInterface(REFIID r, void** p) override {
    if (!p) return E_POINTER;
    if (r == IID_IUnknown || r == IID_IPersist || r == IID_IMediaFilter || r == IID_IBaseFilter) *p = (IBaseFilter*)this;
    else if (r == IID_IAMFilterMiscFlags) *p = (IAMFilterMiscFlags*)this;
    else { *p = nullptr; return E_NOINTERFACE; }
    AddRef(); return S_OK;
  }
  STDMETHODIMP_(ULONG) AddRef() override { return ++refs; }
  STDMETHODIMP_(ULONG) Release() override { ULONG n = --refs; if (!n) { refs = 1; delete this; } return n; }
  STDMETHODIMP GetClassID(CLSID* c) override { if (!c) return E_POINTER; *c = clsidCam(cam); return S_OK; }
  STDMETHODIMP Stop() override { std::lock_guard<std::recursive_mutex> g(mx); estado = State_Stopped; pino.terminar(); return S_OK; }
  STDMETHODIMP Pause() override { std::lock_guard<std::recursive_mutex> g(mx); if (estado == State_Stopped) pino.iniciar(); estado = State_Paused; return S_OK; }
  STDMETHODIMP Run(REFERENCE_TIME t) override {
    std::lock_guard<std::recursive_mutex> g(mx);
    if (estado == State_Stopped) pino.iniciar();
    inicio = t; estado = State_Running; return S_OK;
  }
  STDMETHODIMP GetState(DWORD, FILTER_STATE* s) override { if (!s) return E_POINTER; *s = (FILTER_STATE)estado.load(); return *s == State_Paused ? VFW_S_CANT_CUE : S_OK; }
  STDMETHODIMP SetSyncSource(IReferenceClock* c) override { std::lock_guard<std::recursive_mutex> g(mx); if (c) c->AddRef(); soltar(relogio); relogio = c; return S_OK; }
  STDMETHODIMP GetSyncSource(IReferenceClock** c) override { if (!c) return E_POINTER; std::lock_guard<std::recursive_mutex> g(mx); *c = relogio; if (relogio) relogio->AddRef(); return S_OK; }
  STDMETHODIMP EnumPins(IEnumPins** e) override;
  STDMETHODIMP FindPin(LPCWSTR id, IPin** p) override { if (!p || !id) return E_POINTER; if (wcscmp(id, L"Capture")) { *p = nullptr; return VFW_E_NOT_FOUND; } *p = &pino; AddRef(); return S_OK; }
  STDMETHODIMP QueryFilterInfo(FILTER_INFO* i) override { if (!i) return E_POINTER; lstrcpynW(i->achName, nome.c_str(), 128); i->pGraph = grafo; if (grafo) grafo->AddRef(); return S_OK; }
  STDMETHODIMP JoinFilterGraph(IFilterGraph* g, LPCWSTR n) override { std::lock_guard<std::recursive_mutex> l(mx); grafo = g; if (n) nome = n; return S_OK; }
  STDMETHODIMP QueryVendorInfo(LPWSTR* p) override { if (p) *p = nullptr; return E_NOTIMPL; }
  STDMETHODIMP_(ULONG) GetMiscFlags() override { return AM_FILTER_MISC_FLAGS_IS_SOURCE; }

  LONGLONG agora() {  // tempo de fluxo em unidades de 100 ns
    REFERENCE_TIME t = 0; IReferenceClock* c = nullptr; GetSyncSource(&c);
    if (c) { c->GetTime(&t); c->Release(); return t - inicio; }
    return -1;
  }
};

class EnumPinos : public IEnumPins {
  std::atomic<ULONG> refs{1}; Filtro* f; int i;
 public:
  EnumPinos(Filtro* x, int p) : f(x), i(p) { f->AddRef(); }
  virtual ~EnumPinos() { f->Release(); }
  STDMETHODIMP QueryInterface(REFIID r, void** p) override { if (!p) return E_POINTER; if (r == IID_IUnknown || r == IID_IEnumPins) { *p = this; AddRef(); return S_OK; } *p = nullptr; return E_NOINTERFACE; }
  STDMETHODIMP_(ULONG) AddRef() override { return ++refs; }
  STDMETHODIMP_(ULONG) Release() override { ULONG n = --refs; if (!n) delete this; return n; }
  STDMETHODIMP Next(ULONG n, IPin** p, ULONG* c) override {
    if (!p) return E_POINTER;
    ULONG k = 0; if (n && i == 0) { p[0] = &f->pino; f->AddRef(); i = 1; k = 1; }
    if (c) *c = k;
    return k == n ? S_OK : S_FALSE;
  }
  STDMETHODIMP Skip(ULONG n) override { if (!n) return S_OK; bool ok = n == 1 && i == 0; i = 1; return ok ? S_OK : S_FALSE; }
  STDMETHODIMP Reset() override { i = 0; return S_OK; }
  STDMETHODIMP Clone(IEnumPins** e) override { if (!e) return E_POINTER; *e = new EnumPinos(f, i); return S_OK; }
};

class EnumTipos : public IEnumMediaTypes {
  std::atomic<ULONG> refs{1}; Pino* p; int i;
 public:
  EnumTipos(Pino* x, int k) : p(x), i(k) { p->AddRef(); }
  virtual ~EnumTipos() { p->Release(); }
  STDMETHODIMP QueryInterface(REFIID r, void** o) override { if (!o) return E_POINTER; if (r == IID_IUnknown || r == IID_IEnumMediaTypes) { *o = this; AddRef(); return S_OK; } *o = nullptr; return E_NOINTERFACE; }
  STDMETHODIMP_(ULONG) AddRef() override { return ++refs; }
  STDMETHODIMP_(ULONG) Release() override { ULONG n = --refs; if (!n) delete this; return n; }
  STDMETHODIMP Next(ULONG n, AM_MEDIA_TYPE** o, ULONG* c) override {
    if (!o) return E_POINTER;
    ULONG k = 0;
    for (; k < n; k++) {
      if (p->temPref) { if (i > 0) break; o[k] = novoMT(p->pref); }
      else { AM_MEDIA_TYPE t; if (!criarMT(t, i)) break; o[k] = novoMT(t); limparMT(t); }
      i++;
    }
    if (c) *c = k;
    return k == n ? S_OK : S_FALSE;
  }
  STDMETHODIMP Skip(ULONG n) override { i += (int)n; return i <= (p->temPref ? 1 : N_TIPOS) ? S_OK : S_FALSE; }
  STDMETHODIMP Reset() override { i = 0; return S_OK; }
  STDMETHODIMP Clone(IEnumMediaTypes** e) override { if (!e) return E_POINTER; *e = new EnumTipos(p, i); return S_OK; }
};

HRESULT Filtro::EnumPins(IEnumPins** e) { if (!e) return E_POINTER; *e = new EnumPinos(this, 0); return S_OK; }
HRESULT Pino::EnumMediaTypes(IEnumMediaTypes** e) { if (!e) return E_POINTER; *e = new EnumTipos(this, 0); return S_OK; }
ULONG Pino::AddRef() { return f->AddRef(); }
ULONG Pino::Release() { return f->Release(); }
HRESULT Pino::QueryInterface(REFIID r, void** p) {
  if (!p) return E_POINTER;
  if (r == IID_IUnknown || r == IID_IPin) *p = (IPin*)this;
  else if (r == IID_IAMStreamConfig) *p = (IAMStreamConfig*)this;
  else if (r == IID_IKsPS) *p = (IKsPropertySet*)this;
  else { *p = nullptr; return E_NOINTERFACE; }
  AddRef(); return S_OK;
}
HRESULT Pino::QueryPinInfo(PIN_INFO* i) {
  if (!i) return E_POINTER;
  i->pFilter = f; f->AddRef(); i->dir = PINDIR_OUTPUT; wcscpy(i->achName, L"Capture"); return S_OK;
}
HRESULT Pino::SetFormat(AM_MEDIA_TYPE* m) {
  std::lock_guard<std::recursive_mutex> g(f->mx);
  if (f->estado != State_Stopped) return VFW_E_NOT_STOPPED;
  if (!m) { limparMT(pref); temPref = false; return S_OK; }
  Saida s; if (!lerMT(*m, s) || !modoConhecido(s)) return VFW_E_INVALIDMEDIATYPE;
  AM_MEDIA_TYPE novo; if (!copiarMT(novo, *m)) return E_OUTOFMEMORY;
  limparMT(pref); pref = novo; temPref = true;
  if (par && f->grafo) {  // já conectado: refaz a ligação com o novo formato
    IFilterGraph2* g2 = nullptr;
    if (SUCCEEDED(f->grafo->QueryInterface(IID_IFilterGraph2, (void**)&g2))) { HRESULT hr = g2->ReconnectEx(this, &pref); g2->Release(); return hr; }
  }
  return S_OK;
}
HRESULT Pino::ligar(IPin* rx, const AM_MEDIA_TYPE& m) {
  if (!copiarMT(mt, m)) return E_OUTOFMEMORY;
  par = rx; par->AddRef();
  HRESULT hr = rx->ReceiveConnection(this, &m);
  if (SUCCEEDED(hr)) {
    hr = rx->QueryInterface(IID_IMemInputPin, (void**)&entrada);
    if (SUCCEEDED(hr)) {
      Saida s; lerMT(mt, s);
      ALLOCATOR_PROPERTIES q = {}, r = {}; entrada->GetAllocatorRequirements(&q);
      if (q.cBuffers < 3) q.cBuffers = 3;
      if (q.cbAlign < 1) q.cbAlign = 1;
      long cb = (long)tamanhoFormato(s.fmt, s.w, s.h); if (q.cbBuffer < cb) q.cbBuffer = cb;
      hr = entrada->GetAllocator(&aloc);
      if (SUCCEEDED(hr)) hr = aloc->SetProperties(&q, &r);
      if (FAILED(hr) || r.cbBuffer < cb) {
        soltar(aloc);
        hr = CoCreateInstance(CLSID_MemoryAllocator, nullptr, CLSCTX_INPROC_SERVER, IID_IMemAllocator, (void**)&aloc);
        if (SUCCEEDED(hr)) hr = aloc->SetProperties(&q, &r);
      }
      if (SUCCEEDED(hr)) hr = entrada->NotifyAllocator(aloc, FALSE);
    }
    if (FAILED(hr)) rx->Disconnect();
  }
  if (FAILED(hr)) { soltar(aloc); soltar(entrada); soltar(par); limparMT(mt); }
  return hr;
}
HRESULT Pino::Connect(IPin* rx, const AM_MEDIA_TYPE* q) {
  if (!rx) return E_POINTER;
  std::lock_guard<std::recursive_mutex> g(f->mx);
  if (par) return VFW_E_ALREADY_CONNECTED;
  if (f->estado != State_Stopped) return VFW_E_NOT_STOPPED;
  if (q && q->formattype != GUID_NULL && q->pbFormat) {
    Saida s; if (!lerMT(*q, s) || !modoConhecido(s)) return VFW_E_TYPE_NOT_ACCEPTED;
    return ligar(rx, *q);
  }
  auto serve = [&](const AM_MEDIA_TYPE& m) {
    return !q || ((q->majortype == GUID_NULL || q->majortype == m.majortype) && (q->subtype == GUID_NULL || q->subtype == m.subtype));
  };
  if (temPref) return serve(pref) && SUCCEEDED(ligar(rx, pref)) ? S_OK : VFW_E_NO_ACCEPTABLE_TYPES;
  for (int i = 0; i < N_TIPOS; i++) {
    AM_MEDIA_TYPE m; if (!criarMT(m, i)) return E_OUTOFMEMORY;
    bool ok = serve(m) && SUCCEEDED(ligar(rx, m)); limparMT(m);
    if (ok) return S_OK;
  }
  return VFW_E_NO_ACCEPTABLE_TYPES;
}
HRESULT Pino::Disconnect() {
  std::lock_guard<std::recursive_mutex> g(f->mx);
  if (f->estado != State_Stopped) return VFW_E_NOT_STOPPED;
  if (!par) return S_FALSE;
  soltar(aloc); soltar(entrada); soltar(par); limparMT(mt);
  return S_OK;
}
void Pino::iniciar() {
  if (!par || !aloc || th.joinable()) return;
  aloc->Commit(); parar = false; th = std::thread([this] { transmitir(); });
}
void Pino::terminar() {
  parar = true; if (aloc) aloc->Decommit();
  if (th.joinable()) th.join();
}
void Pino::transmitir() {
  HRESULT co = CoInitializeEx(nullptr, COINIT_MULTITHREADED);
  timeBeginPeriod(1);
  { Receptor rx(f->cam); Saida s; lerMT(mt, s);
    std::vector<uint8_t> nv; LARGE_INTEGER fr, t0, t; QueryPerformanceFrequency(&fr);
    bool rodando = false, primeiro = true; LONGLONG base = 0, ultimo = -1, anterior = 0; uint64_t vista = 0;
    auto passado = [&] { QueryPerformanceCounter(&t); return (LONGLONG)((double)(t.QuadPart - t0.QuadPart) * 1e7 / fr.QuadPart); };
    while (!parar) {
      if (f->estado != State_Running) { rodando = false; Sleep(5); continue; }
      if (!rodando) { rodando = true; ultimo = -1; QueryPerformanceCounter(&t0); anterior = -s.dur; base = f->agora(); if (base < 0) base = 0; }
      // Nunca mais rápido que o combinado com o programa; sem imagem nova, repete a última.
      LONGLONG falta = s.dur * 6 / 10 - (passado() - anterior);
      if (falta > 0) { Sleep((DWORD)(falta / 10000 + 1)); continue; }
      LONGLONG prazo = s.dur * 3 / 2 - (passado() - anterior);
      if (prazo > 0) rx.esperar(vista, (int)(prazo / 10000 + 1));
      if (parar) break;
      LONGLONG passou = passado(); anterior = passou;
      IMediaSample* a = nullptr;
      if (FAILED(aloc->GetBuffer(&a, nullptr, nullptr, 0))) { Sleep(5); continue; }
      AM_MEDIA_TYPE* m = nullptr;
      if (a->GetMediaType(&m) == S_OK && m) { Saida z; if (lerMT(*m, z)) { z.dur = s.dur; s = z; } limparMT(*m); CoTaskMemFree(m); }
      BYTE* p = nullptr; long cb = (long)tamanhoFormato(s.fmt, s.w, s.h);
      if (SUCCEEDED(a->GetPointer(&p)) && a->GetSize() >= cb) {
        rx.quadro(s.w, s.h, nv); converter(nv, s.w, s.h, s.fmt, p);
        LONGLONG ini = f->agora(); if (ini < 0) ini = base + passou;
        if (ini <= ultimo) ini = ultimo + 1;
        ultimo = ini; LONGLONG fim = ini + s.dur;
        a->SetTime(&ini, &fim); a->SetActualDataLength(cb); a->SetSyncPoint(TRUE); a->SetPreroll(FALSE);
        a->SetDiscontinuity(primeiro); primeiro = false;
        if (FAILED(entrada->Receive(a))) Sleep(10);
      }
      a->Release();
    }
  }
  timeEndPeriod(1);
  if (SUCCEEDED(co)) CoUninitialize();
}

// ---------------------------------------------------------------- COM e registro
class Fabrica : public IClassFactory {
  std::atomic<ULONG> refs{1}; int cam;
 public:
  explicit Fabrica(int c) : cam(c) { g_objetos++; }
  virtual ~Fabrica() { g_objetos--; }
  STDMETHODIMP QueryInterface(REFIID r, void** p) override { if (!p) return E_POINTER; if (r == IID_IUnknown || r == IID_IClassFactory) { *p = this; AddRef(); return S_OK; } *p = nullptr; return E_NOINTERFACE; }
  STDMETHODIMP_(ULONG) AddRef() override { return ++refs; }
  STDMETHODIMP_(ULONG) Release() override { ULONG n = --refs; if (!n) delete this; return n; }
  STDMETHODIMP CreateInstance(IUnknown* o, REFIID r, void** p) override {
    if (!p) return E_POINTER;
    *p = nullptr; if (o) return CLASS_E_NOAGGREGATION;
    Filtro* x = new (std::nothrow) Filtro(cam); if (!x) return E_OUTOFMEMORY;
    HRESULT hr = x->QueryInterface(r, p); x->Release(); return hr;
  }
  STDMETHODIMP LockServer(BOOL b) override { if (b) g_objetos++; else g_objetos--; return S_OK; }
};

extern "C" STDAPI DllGetClassObject(REFCLSID c, REFIID r, void** p) {
  for (int i = 0; i < N_CAMS; i++) if (c == clsidCam(i)) { Fabrica* f = new Fabrica(i); HRESULT hr = f->QueryInterface(r, p); f->Release(); return hr; }
  return CLASS_E_CLASSNOTAVAILABLE;
}
extern "C" STDAPI DllCanUnloadNow() { return g_objetos == 0 ? S_OK : S_FALSE; }

static std::wstring chave(int i) { wchar_t s[64]; StringFromGUID2(clsidCam(i), s, 64); return std::wstring(L"CLSID\\") + s; }
static LONG gravar(HKEY k, const wchar_t* n, const std::wstring& v) { return RegSetValueExW(k, n, 0, REG_SZ, (const BYTE*)v.c_str(), (DWORD)((v.size() + 1) * 2)); }

extern "C" STDAPI DllUnregisterServer() {
  HRESULT co = CoInitialize(nullptr); IFilterMapper2* fm = nullptr;
  if (SUCCEEDED(CoCreateInstance(CLSID_FilterMapper2, nullptr, CLSCTX_INPROC_SERVER, IID_IFilterMapper2, (void**)&fm))) {
    for (int i = 0; i < N_CAMS; i++) fm->UnregisterFilter(&CLSID_VideoInputDeviceCategory, nomeCam(i).c_str(), clsidCam(i));
    fm->Release();
  }
  for (int i = 0; i < N_CAMS; i++) { RegDeleteKeyW(HKEY_CLASSES_ROOT, (chave(i) + L"\\InprocServer32").c_str()); RegDeleteKeyW(HKEY_CLASSES_ROOT, chave(i).c_str()); }
  if (SUCCEEDED(co)) CoUninitialize();
  return S_OK;
}
extern "C" STDAPI DllRegisterServer() {
  wchar_t arq[MAX_PATH]; if (!GetModuleFileNameW(g_inst, arq, MAX_PATH)) return E_FAIL;
  HRESULT co = CoInitialize(nullptr), hr = S_OK; IFilterMapper2* fm = nullptr;
  for (int i = 0; i < N_CAMS && SUCCEEDED(hr); i++) {
    HKEY k; LONG e = RegCreateKeyExW(HKEY_CLASSES_ROOT, chave(i).c_str(), 0, nullptr, 0, KEY_WRITE, nullptr, &k, nullptr);
    if (!e) { e = gravar(k, nullptr, nomeCam(i)); RegCloseKey(k); }
    if (!e) e = RegCreateKeyExW(HKEY_CLASSES_ROOT, (chave(i) + L"\\InprocServer32").c_str(), 0, nullptr, 0, KEY_WRITE, nullptr, &k, nullptr);
    if (!e) { e = gravar(k, nullptr, arq); if (!e) e = gravar(k, L"ThreadingModel", L"Both"); RegCloseKey(k); }
    if (e) hr = HRESULT_FROM_WIN32(e);
  }
  if (SUCCEEDED(hr)) hr = CoCreateInstance(CLSID_FilterMapper2, nullptr, CLSCTX_INPROC_SERVER, IID_IFilterMapper2, (void**)&fm);
  // Registra na ordem 1..6 e deixa o Programa por último.
  for (int j = 1; j <= N_CAMS && SUCCEEDED(hr); j++) {
    int i = j % N_CAMS;
    REGPINTYPES rt = {&MEDIATYPE_Video, &SUB_I420};
    REGFILTERPINS2 rp = {}; rp.dwFlags = REG_PINFLAG_B_OUTPUT; rp.cInstances = 1; rp.nMediaTypes = 1; rp.lpMediaType = &rt; rp.clsPinCategory = &CAT_CAPTURE;
    REGFILTER2 rf = {}; rf.dwVersion = 2; rf.dwMerit = MERIT_DO_NOT_USE; rf.cPins2 = 1; rf.rgPins2 = &rp;
    hr = fm->RegisterFilter(clsidCam(i), nomeCam(i).c_str(), nullptr, &CLSID_VideoInputDeviceCategory, nomeCam(i).c_str(), &rf);
  }
  soltar(fm);
  if (FAILED(hr)) DllUnregisterServer();
  if (SUCCEEDED(co)) CoUninitialize();
  return hr;
}
BOOL WINAPI DllMain(HINSTANCE h, DWORD r, LPVOID) { if (r == DLL_PROCESS_ATTACH) { g_inst = h; DisableThreadLibraryCalls(h); } return TRUE; }
