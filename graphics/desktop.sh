set -eu
export XDG_RUNTIME_DIR=/run/session WAYLAND_DISPLAY=wayland-ms
export XDG_CURRENT_DESKTOP=XFCE XDG_SESSION_TYPE=x11
export LIBGL_ALWAYS_SOFTWARE=1
if [ "${MS_NET:-0}" = 1 ]; then
    export ALL_PROXY=socks5h://127.0.0.1:8181 all_proxy=socks5h://127.0.0.1:8181
    export https_proxy=http://127.0.0.1:8181 HTTPS_PROXY=http://127.0.0.1:8181
    python3 -I /run/bridge.py 3>&2 2>/tmp/bridge.log </dev/null >/dev/null &
    exec 2>/tmp/session.log
    export SSL_CERT_FILE=/run/roots.pem
    i=0
    until [ -e /run/proxy-ready ]; do i=$((i+1)); [ "$i" -lt 100 ] || exit 1; sleep .1; done
    python3 -c 'import socket
s=socket.create_connection(("127.0.0.1",8181),10)
f=s.makefile("rb")
s.sendall(b"\x05\x01\x00")
assert f.read(2)==b"\x05\x00"
s.sendall(b"\x05\x01\x00\x03\x0edeb.debian.org\x00\x50")
assert f.read(10)[:2]==b"\x05\x00"
s.sendall(b"HEAD / HTTP/1.1\r\nHost: deb.debian.org\r\nConnection: close\r\n\r\n")
print(f.readline(120))' >/tmp/socks-test 2>&1 &
    python3 -c 'import urllib.request; print(urllib.request.urlopen("https://deb.debian.org/",timeout=10).status)' >/tmp/https-test 2>&1 &
fi
mkdir -m 700 /run/session
for program in weston Xwayland xfwm4 xfce4-panel xfdesktop dbus-run-session; do
    command -v "$program" >/dev/null || { echo "Missing $program"; exit 1; }
done
mkdir -p /var/lib/dbus
dbus-uuidgen --ensure
printf '[input-method]\npath=\n[shell]\nlocking=false\npanel-position=none\n' >/run/weston.ini
(
    i=0
    until [ -S /run/session/wayland-ms ]; do i=$((i+1)); [ "$i" -lt 100 ] || exit 1; sleep .1; done
    Xwayland :1 -nolisten tcp -noreset -shm -fullscreen -geometry "$MS_WIDTH"x480 -extension MIT-SHM &
    export DISPLAY=:1 GDK_BACKEND=x11
    i=0
    until [ -S /tmp/.X11-unix/X1 ]; do i=$((i+1)); [ "$i" -lt 150 ] || exit 1; sleep .1; done
    sleep 1
    exec dbus-run-session -- /bin/sh -c '
        xfwm4 --compositor=off &
        xfsettingsd --no-daemon &
        xfdesktop &
        xfce4-panel --disable-wm-check &
        wait'
) </dev/null >/tmp/desktop.log 2>&1 &
exec weston --backend=headless --renderer=pixman --shell=desktop-shell.so --width="$MS_WIDTH" --height=480 --socket=wayland-ms --config=/run/weston.ini --idle-time=0 --modules=/run/surface.so 2>/tmp/weston.log
