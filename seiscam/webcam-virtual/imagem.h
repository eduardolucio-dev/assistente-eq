// Redimensionamento e conversão de cor (NV12 -> NV12/I420/YUY2). Sem dependências do Windows.
#pragma once
#include <cstdint>
#include <cstring>
#include <vector>

struct Quadro {
  int w = 0, h = 0;                // área visível
  std::vector<uint8_t> nv12;       // Y (w*h) + UV (w*h/2), sem padding
};

enum Formato { FMT_I420 = 0, FMT_YUY2 = 1, FMT_NV12 = 2 };

inline size_t tamanhoFormato(int f, int w, int h) {
  return f == FMT_YUY2 ? (size_t)w * h * 2 : (size_t)w * h * 3 / 2;
}

// Bilinear em ponto fixo. ch = bytes por pixel (1 para Y, 2 para UV intercalado).
inline void escalar(const uint8_t* s, int sw, int sh, int sst, uint8_t* d, int dw, int dh, int dst, int ch) {
  std::vector<int> x0(dw), fx(dw);
  for (int x = 0; x < dw; x++) {
    int64_t p = dw > 1 ? ((int64_t)(2 * x + 1) * sw * 128 / dw) - 128 : 0;
    if (p < 0) p = 0;
    int64_t max = (int64_t)(sw - 1) * 256;
    if (p > max) p = max;
    x0[x] = (int)(p >> 8); fx[x] = (int)(p & 255);
  }
  for (int y = 0; y < dh; y++) {
    int64_t p = ((int64_t)(2 * y + 1) * sh * 128 / dh) - 128;
    if (p < 0) p = 0;
    int64_t max = (int64_t)(sh - 1) * 256;
    if (p > max) p = max;
    int yy = (int)(p >> 8), fy = (int)(p & 255);
    const uint8_t* a = s + (size_t)yy * sst;
    const uint8_t* b = s + (size_t)(yy + 1 < sh ? yy + 1 : yy) * sst;
    uint8_t* o = d + (size_t)y * dst;
    for (int x = 0; x < dw; x++) {
      int i = x0[x], j = i + 1 < sw ? i + 1 : i, f = fx[x];
      for (int c = 0; c < ch; c++) {
        int t = a[i * ch + c] * (256 - f) + a[j * ch + c] * f;
        int u = b[i * ch + c] * (256 - f) + b[j * ch + c] * f;
        *o++ = (uint8_t)((t * (256 - fy) + u * fy + 32768) >> 16);
      }
    }
  }
}

// Encaixa o quadro em dw x dh mantendo a proporção (com faixas pretas).
inline void encaixar(const Quadro& q, int dw, int dh, std::vector<uint8_t>& out) {
  out.resize((size_t)dw * dh * 3 / 2);
  if (q.w == dw && q.h == dh) { memcpy(out.data(), q.nv12.data(), out.size()); return; }
  memset(out.data(), 16, (size_t)dw * dh);
  memset(out.data() + (size_t)dw * dh, 128, (size_t)dw * dh / 2);
  if (q.w < 2 || q.h < 2) return;
  int w = dw, h = (int)((int64_t)dw * q.h / q.w);
  if (h > dh) { h = dh; w = (int)((int64_t)dh * q.w / q.h); }
  w &= ~1; h &= ~1;
  if (w < 2 || h < 2) return;
  int x = ((dw - w) / 2) & ~1, y = ((dh - h) / 2) & ~1;
  escalar(q.nv12.data(), q.w, q.h, q.w, out.data() + (size_t)y * dw + x, w, h, dw, 1);
  escalar(q.nv12.data() + (size_t)q.w * q.h, q.w / 2, q.h / 2, q.w,
          out.data() + (size_t)dw * dh + (size_t)(y / 2) * dw + x, w / 2, h / 2, dw, 2);
}

inline void converter(const std::vector<uint8_t>& nv, int w, int h, int fmt, uint8_t* d) {
  const uint8_t* Y = nv.data(); const uint8_t* UV = Y + (size_t)w * h;
  if (fmt == FMT_NV12) { memcpy(d, Y, (size_t)w * h * 3 / 2); return; }
  if (fmt == FMT_I420) {
    memcpy(d, Y, (size_t)w * h);
    uint8_t* u = d + (size_t)w * h; uint8_t* v = u + (size_t)w * h / 4;
    for (size_t i = 0, n = (size_t)w * h / 4; i < n; i++) { u[i] = UV[2 * i]; v[i] = UV[2 * i + 1]; }
    return;
  }
  for (int y = 0; y < h; y++) {
    const uint8_t* a = Y + (size_t)y * w; const uint8_t* c = UV + (size_t)(y / 2) * w;
    for (int x = 0; x < w; x += 2) { *d++ = a[x]; *d++ = c[x]; *d++ = a[x + 1]; *d++ = c[x + 1]; }
  }
}

// Tela "sem sinal": fundo azul-marinho com o número da câmera (0 = P, de Programa).
inline void semSinal(Quadro& q, int cam) {
  q.w = 640; q.h = 360; q.nv12.assign(640 * 360 * 3 / 2, 0);
  memset(q.nv12.data(), 26, 640 * 360);
  for (size_t i = 640 * 360; i < q.nv12.size(); i += 2) { q.nv12[i] = 138; q.nv12[i + 1] = 126; }
  static const uint8_t G[7][7] = {
    {30,17,17,30,16,16,16}, {4,12,4,4,4,4,14}, {14,17,1,2,4,8,31}, {30,1,1,14,1,1,30},
    {2,6,10,18,31,2,2}, {31,16,30,1,1,17,14}, {6,8,16,30,17,17,14}};
  if (cam < 0 || cam > 6) return;
  const int e = 22, x0 = 320 - 5 * e / 2, y0 = 180 - 7 * e / 2;
  for (int r = 0; r < 7; r++) for (int c = 0; c < 5; c++) if (G[cam][r] >> (4 - c) & 1)
    for (int y = 0; y < e; y++) memset(q.nv12.data() + (size_t)(y0 + r * e + y) * 640 + x0 + c * e, 92, e);
}
