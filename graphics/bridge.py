"""Private loopback to bounded, multiplexed CONNECT streams. No host paths."""
import time
import socket
import select
import struct

wire = socket.socket(fileno=3)
wire.settimeout(15)

def read_exact(n):
    buf = bytearray()
    while len(buf) < n:
        part = wire.recv(n - len(buf))
        if not part:
            raise EOFError
        buf.extend(part)
    return bytes(buf)

size, = struct.unpack("!I", read_exact(4))
if not 0 < size < 1048576:
    raise ValueError("CA bundle")
with open("/run/roots.pem", "xb") as roots:
    roots.write(read_exact(size))

listener = socket.socket()
listener.bind(("127.0.0.1", 8181))
listener.listen(6)
open("/run/proxy-ready", "xb").close()
clients = {}
activity = {}
number = 0

def close(number):
    activity.pop(number, None)
    client = clients.pop(number, None)
    if client:
        client.close()
        wire.sendall(struct.pack("!IH", number, 0))

while True:
    inputs = [wire, *clients.values()]
    if len(clients) < 6:
        inputs.append(listener)
    ready = select.select(inputs, [], [], 5)[0]
    for key, last in list(activity.items()):
        if time.monotonic() - last > 45:
            close(key)
    if listener in ready:
        client, _ = listener.accept()
        client.settimeout(10)
        number += 1
        clients[number] = client
        activity[number] = time.monotonic()
        wire.sendall(struct.pack('!IH', number, 1) + b'C')
    if wire in ready:
        key, length = struct.unpack("!IH", read_exact(6))
        data = read_exact(length)
        if key in clients:
            activity[key] = time.monotonic()
            try:
                if data:
                    clients[key].sendall(data)
                else:
                    close(key)
            except OSError:
                close(key)
    for key, client in list(clients.items()):
        if client in ready:
            activity[key] = time.monotonic()
            try:
                data = client.recv(16384)
            except OSError:
                data = b""
            if data:
                wire.sendall(struct.pack("!IH", key, len(data)) + data)
            else:
                close(key)
