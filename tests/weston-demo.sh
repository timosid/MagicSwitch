#!/bin/sh
set -eu
export HOME=/tmp XDG_RUNTIME_DIR=/tmp/wayland XDG_PICTURES_DIR=/tmp WAYLAND_DISPLAY=wayland-ms
mkdir -m 700 "$XDG_RUNTIME_DIR"
cd /tmp
id
uname -m
weston --backend=headless --renderer=pixman --shell=kiosk-shell.so --width=480 --height=320 --socket=wayland-ms --no-config --idle-time=0 --debug &
compositor=$!
for i in 1 2 3 4 5 6 7 8 9 10; do
  test -S "$XDG_RUNTIME_DIR/$WAYLAND_DISPLAY" && break
  kill -0 "$compositor"
  sleep 1
done
weston-simple-shm &
client=$!
sleep 2
kill -0 "$client"
weston-screenshooter
sleep 2
kill -0 "$client"
weston-screenshooter
kill "$client" "$compositor"
wait || true
