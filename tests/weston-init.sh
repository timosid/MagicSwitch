#!/bin/sh
set -eu
export PATH=/bin:/usr/bin:/usr/sbin
mkdir /guest
tar -xzf /deb.tgz -C /guest
tar -xf /weston.tar -C /guest
# Only a null sink in the disposable RAM guest. No devices from Android.
mknod /guest/dev/null c 1 3
chmod 666 /guest/dev/null
cp /run-demo /guest/tmp/demo
chroot --userspec=10148:10148 /guest /bin/sh /tmp/demo
for f in /guest/tmp/wayland-screenshot-*.png; do
  echo MS_FRAME_BEGIN
  base64 "$f"
  echo MS_FRAME_END
done
echo WESTON_PASS
exec sleep infinity
