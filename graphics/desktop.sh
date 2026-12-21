set -eu
export XDG_RUNTIME_DIR=/run/session WAYLAND_DISPLAY=wayland-ms
export XDG_CURRENT_DESKTOP=XFCE XDG_SESSION_TYPE=x11
export LIBGL_ALWAYS_SOFTWARE=1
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
