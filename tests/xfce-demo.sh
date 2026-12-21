#!/bin/sh
set -eu
export HOME=/tmp/user USER=guest DISPLAY=:1 XDG_RUNTIME_DIR=/tmp/run NO_AT_BRIDGE=1 XDG_CURRENT_DESKTOP=XFCE
cd /tmp
mkdir -m 700 /tmp/run "$HOME" "$HOME/Desktop"
id
Xvfb :1 -fbdir /tmp -nolisten tcp -screen 0 640x480x24 -extension GLX &
x=$!
sleep 4
kill -0 "$x"
dbus-run-session -- /bin/sh -e -c '
xfwm4 --compositor=off &
wm=$!
sleep 4
xfdesktop &
desk=$!
xfce4-panel --disable-wm-check &
panel=$!
sleep 38
thunar /usr &
sleep 32
kill -0 "$wm"
kill -0 "$desk"
kill -0 "$panel"
xwininfo -root -tree | head -75
cp /tmp/Xvfb_screen0 /tmp/screen.xwd
kill $wm $desk $panel || true
sleep 2
'
