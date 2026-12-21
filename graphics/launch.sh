set -eu
export HOME=/tmp XDG_RUNTIME_DIR=/tmp/run WAYLAND_DISPLAY=wayland-ms FONTCONFIG_FILE=/fonts.conf
mkdir -m 700 /tmp/run
(sleep 1; exec weston-editor) >/tmp/client 2>&1 &
weston --backend=headless --renderer=pixman --shell=desktop-shell.so --width=480 --height=320 --socket=wayland-ms --config=/weston.ini --idle-time=0 --modules=/surface.so 2>/tmp/errors || { while read -r line; do echo "$line"; done < /tmp/errors; exit 1; }
