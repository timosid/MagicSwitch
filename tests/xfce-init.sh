#!/bin/sh
set -eu
export PATH=/bin:/usr/bin:/usr/sbin
mkdir /guest
tar -xzf /deb.tgz -C /guest
tar -xf /weston.tar -C /guest
mknod /guest/dev/null c 1 3
mknod /guest/dev/urandom c 1 9
chmod 666 /guest/dev/null
cp /run-demo /guest/tmp/demo
chroot /guest /bin/sh -e -c '
mount -t proc proc /proc
mkdir -p /var/lib/dbus /var/lib/xkb /tmp/.X11-unix
chmod 1777 /tmp/.X11-unix /var/lib/xkb
echo guest:x:10148:10148::/tmp:/bin/sh >> /etc/passwd
echo guest:x:10148: >> /etc/group
dbus-uuidgen --ensure
/usr/lib/aarch64-linux-gnu/gdk-pixbuf-2.0/gdk-pixbuf-query-loaders --update-cache || true
update-mime-database /usr/share/mime || true
glib-compile-schemas /usr/share/glib-2.0/schemas'
chroot --userspec=10148:10148 /guest /bin/sh /tmp/demo >/guest/tmp/session.log 2>&1 || { cat /guest/tmp/session.log; exit 1; }
cat /guest/tmp/session.log
echo MS_FRAME_BEGIN
gzip -c /guest/tmp/screen.xwd | base64
echo MS_FRAME_END
echo XFCE_PASS
exec sleep infinity
