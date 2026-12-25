#!/bin/sh
[ -f ~/.Xresources ] && xrdb -nocpp -merge ~/.Xresources
layout $(cat /run/teclado 2>/dev/null || echo br -variant abnt2)
xset s off -dpms
(xdotool search --sync --onlyvisible --class xterm >/dev/null; sleep 1; echo pronto > /run/canal) &

(sleep 0.3; exec xterm -geometry 78x22+40+40 -e bemvindo) &
while :; do TZ="$(cat /run/fuso)" jwm; sleep 0.2; done
