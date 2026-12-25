#!/bin/bash
# Monta tudo do zero num Ubuntu 24.04, como root. uso: montar.sh <trabalho> <saida>
# Precisa de: debootstrap rsync zstd flex bison bc libelf-dev libssl-dev gcc make cpio nodejs + playwright com Chromium
set -e
AQUI=$(cd "$(dirname "$0")" && pwd); mkdir -p "$1" "$2"; W=$(cd "$1" && pwd); SAIDA=$(cd "$2" && pwd); R=$W/rootfs
mkdir -p "$W/src" "$SAIDA"

# 1. kernel e BIOS (pacotes do Ubuntu) e emulador (npm)
cd "$W/src"
apt-get download linux-source-6.8.0 seabios
dpkg-deb -x linux-source-6.8.0_*.deb kdeb; dpkg-deb -x seabios_*.deb bios
tar xjf "$(find kdeb -name '*.tar.bz2' -type f | head -1)"
cp "$AQUI/kernel.config" linux-source-6.8.0/.config
make -C linux-source-6.8.0 ARCH=i386 olddefconfig
make -C linux-source-6.8.0 ARCH=i386 -j"$(nproc)" bzImage
cp linux-source-6.8.0/arch/x86/boot/bzImage "$SAIDA/kernel.bin"
cp bios/usr/share/seabios/bios.bin "$SAIDA/bios.bin"; cp bios/usr/share/seabios/vgabios-stdvga.bin "$SAIDA/vgabios.bin"
npm pack v86@0.5.504 && tar xzf v86-0.5.504.tgz && cp package/build/{libv86.js,v86.wasm} "$SAIDA/"

# 2. sistema base i386 e programas
debootstrap --arch=i386 --variant=minbase --components=main,universe bionic "$R" http://archive.ubuntu.com/ubuntu
printf '#!/bin/sh\nexit 101\n' > "$R/usr/sbin/policy-rc.d"; chmod +x "$R/usr/sbin/policy-rc.d"
printf 'APT::Install-Recommends "0";\nAPT::Sandbox::User "root";\n' > "$R/etc/apt/apt.conf.d/99min"
printf 'path-exclude=/usr/share/%s/*\n' doc man info locale > "$R/etc/dpkg/dpkg.cfg.d/01min"
printf 'path-include=/usr/share/locale/%s\n' 'pt_BR/*' 'pt/*' locale.alias >> "$R/etc/dpkg/dpkg.cfg.d/01min"
export DEBIAN_FRONTEND=noninteractive LC_ALL=C
mount -t proc proc "$R/proc"; trap 'umount "$R/proc"' EXIT
chroot "$R" apt-get install -y $(grep -v '^#' "$AQUI/pacotes.txt")
chroot "$R" localedef -i pt_BR -f UTF-8 pt_BR.UTF-8
umount "$R/proc"; trap - EXIT

# 3. disco em pedaços e estado já ligado
bash "$AQUI/disco.sh" "$R" "$W" "$SAIDA"
bash "$AQUI/estado.sh" "$W" "$SAIDA"
