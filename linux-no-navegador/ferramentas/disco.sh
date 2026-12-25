#!/bin/bash
# Monta a imagem do disco. uso: disco.sh <raiz-i386> <trabalho> <saida>
set -e
AQUI=$(cd "$(dirname "$0")/.." && pwd); RAIZ=$1; T=$2/arvore; SAIDA=$3; IMG=$2/disco.img
mkdir -p "$SAIDA"
rsync -a --delete --delete-excluded \
  --exclude='/var/cache/apt/*' --exclude='/var/lib/apt/lists/*' --exclude='/var/lib/dpkg/info/*' --exclude='/var/log/*' \
  --exclude='/usr/share/icons/Humanity-Dark' --exclude='/usr/share/icons/Humanity/apps' --exclude='/usr/share/icons/Humanity/status' --exclude='/usr/share/icons/Humanity/*/64' --exclude='/usr/share/icons/Humanity/*/128' --exclude='/usr/share/icons/Humanity/*/192' --exclude='/usr/share/icons/Adwaita/*/*/*-symbolic*' --exclude='/usr/share/icons/Humanity/icon-theme.cache' --exclude='/usr/share/icons/ubuntu-mono*' --exclude='/usr/share/icons/LoginIcons' \
  --exclude='/usr/share/doc/*' --exclude='/usr/share/man/*' --exclude='/usr/share/i18n' --exclude='/usr/lib/gcc' \
  --exclude='/usr/lib/i386-linux-gnu/dri' --exclude='libLLVM*' --exclude='/lib/udev/hwdb*' --exclude='/usr/share/mime/packages' \
  --exclude='/usr/share/perl*' --exclude='/usr/lib/i386-linux-gnu/perl*' --exclude='/usr/lib/i386-linux-gnu/gconv/[E-HJ-T]*' \
  --exclude='/lib/systemd' --exclude='/usr/lib/i386-linux-gnu/lib[altu]*san.*' \
  --exclude='/usr/lib/xorg/modules/extensions/libglx.so' --exclude='/usr/lib/xorg/modules/libglamoregl.so' --exclude='__pycache__' \
  --exclude='/usr/share/fonts/X11/100dpi' --exclude='/usr/share/fonts/X11/75dpi' --exclude='/usr/share/libthai' --exclude='/usr/share/yudit' \
  --exclude='/proc/*' --exclude='/sys/*' --exclude='/dev/*' --exclude='/run/*' --exclude='/tmp/*' --exclude='/usr/sbin/policy-rc.d' \
  "$RAIZ/" "$T/"
rsync -a --chown=0:0 "$AQUI/sistema/" "$T/"
chroot "$T" sh -c 'grep -q ^usuario: /etc/passwd || useradd -m -s /bin/bash usuario; passwd -d root; passwd -d usuario; echo "usuario ALL=(ALL) NOPASSWD: ALL" > /etc/sudoers.d/usuario; chmod 440 /etc/sudoers.d/usuario' >/dev/null
chroot "$T" chown root:root /etc/sudoers /etc/sudoers.d /usr/bin/sudo; chmod 4755 "$T/usr/bin/sudo"
for f in .bashrc .profile; do cp "$T/etc/skel/$f" "$T/home/usuario/"; done
echo 'export PATH=$PATH:/usr/games:/usr/sbin:/sbin LANG=pt_BR.UTF-8 DISPLAY=:0' | tee -a "$T/home/usuario/.bashrc" >> "$T/root/.bashrc"
ln -sfn /bin/busybox "$T/sbin/init"; echo navegador > "$T/etc/hostname"
printf '127.0.0.1 localhost navegador\n' > "$T/etc/hosts"
printf '/dev/sda / ext4 rw 0 0\n' > "$T/etc/fstab"
sed -i 's/^PRETTY_NAME=.*/PRETTY_NAME="Linux no navegador (base Ubuntu 18.04)"/' "$T/etc/os-release"
mkdir -p "$T/home/usuario/Compartilhada" "$T"/{proc,sys,dev,run,tmp}; chmod 1777 "$T/tmp"
chmod +x "$T/etc/rc" "$T"/usr/local/bin/* "$T/home/usuario/.xinitrc"
chown -R 1000:1000 "$T/home/usuario"
(cd "$AQUI/ferramentas" && node fundo.js "$T/usr/share/fundo.png")
# caches com as datas do disco final; sem eles todo programa gráfico relê fontes e ícones ao abrir
find "$T/usr/share/fonts" "$T/usr/share/icons" -type d -exec touch -h -d @1600000000 {} +
rm -rf "$T"/var/cache/fontconfig/*; chroot "$T" fc-cache -s >/dev/null
for i in Humanity Adwaita hicolor; do chroot "$T" gtk-update-icon-cache -q -f /usr/share/icons/$i || true; touch -d @1600000000 "$T/usr/share/icons/$i"; done
rm -f "$IMG"; mke2fs -q -t ext4 -O ^has_journal,^metadata_csum,^64bit,^resize_inode,uninit_bg -E lazy_itable_init=0,hash_seed=11111111-1111-1111-1111-111111111111 -b 4096 -m 0 -i 12000 -d "$T" "$IMG" "${TAM:-384}M"
rm -rf "$SAIDA/disco"; mkdir -p "$SAIDA/disco"
python3 - "$IMG" "$SAIDA/disco" <<'P'
import sys,subprocess,concurrent.futures as f
img,out=sys.argv[1:]; n=8<<20; d=open(img,'rb').read()
def g(o): subprocess.run(['zstd','-q','-19','-o',f'{out}/hd-{o}-{o+n}.img.zst'],input=d[o:o+n],check=True)
with f.ThreadPoolExecutor(4) as e: list(e.map(g,range(0,len(d),n)))
print(len(d))
P
cp "$AQUI"/pagina/* "$SAIDA/"
ini=$(cat "$SAIDA"/{v86.wasm,kernel.bin,bios.bin,vgabios.bin} | wc -c)
id=$(cat "$IMG" "$SAIDA"/{v86.wasm,kernel.bin,bios.bin} | sha256sum | cut -c1-16)
printf '{"id":"%s","tamanho":%s,"pedaco":8388608,"inicio":%s,"estado":0}\n' "$id" "$(stat -c %s "$IMG")" "$ini" > "$SAIDA/maquina.json"
