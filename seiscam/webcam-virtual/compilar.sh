#!/bin/sh
# Compila a webcam virtual para programas de 64 e 32 bits (precisa do mingw-w64, variante posix).
set -e
cd "$(dirname "$0")"
mkdir -p ../servidor/dll
for a in x86_64:64 i686:32; do
  cxx=${a%%:*}-w64-mingw32-g++-posix; b=${a##*:}; [ "$b" = 32 ] && k="-Wl,--kill-at,--enable-stdcall-fixup" || k=
  h=; [ "$b" = 64 ] && h="-Wl,--high-entropy-va"
  $cxx -std=c++17 -O2 -Wall -Wno-non-virtual-dtor -Wno-overloaded-virtual -Wno-delete-non-virtual-dtor -DUNICODE -D_WIN32_WINNT=0x0601 \
    -fstack-protector-strong -D_FORTIFY_SOURCE=2 -Wl,--dynamicbase,--nxcompat $h \
    -shared -static -s $k -o ../servidor/dll/seiscam$b.dll seiscam.cpp seiscam.def \
    -lstrmiids -lole32 -loleaut32 -luuid -ladvapi32 -lws2_32 -lwinmm -lmfuuid -lmfplat &
done
wait
ls -la ../servidor/dll
