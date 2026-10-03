#!/usr/bin/env python3
"""Minimal Valve/Source RCON client used to smoke-test the better RCON implementation.

Usage:
    python3 tools/rcon_test.py [host] [port] [password] [command parts...]

Defaults: 127.0.0.1 25575 password "kill @e"

It authenticates, sends a single command and then keeps reading packets until the
connection stays quiet for IDLE seconds, printing every packet separately so the
per-message packetization (one sendSystemMessage -> one packet) is visible.
"""
import socket
import struct
import sys

HOST = sys.argv[1] if len(sys.argv) > 1 else "127.0.0.1"
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 25575
PASSWORD = sys.argv[3] if len(sys.argv) > 3 else "password"
COMMAND = " ".join(sys.argv[4:]) if len(sys.argv) > 4 else "kill @e"

IDLE = 0.5  # seconds to wait for late/async packets before giving up

SERVERDATA_RESPONSE_VALUE = 0
SERVERDATA_EXECCOMMAND = 2
SERVERDATA_AUTH_RESPONSE = 2
SERVERDATA_AUTH = 3


def encode(req_id, pkt_type, payload):
    body = payload.encode("utf-8")
    data = struct.pack("<ii", req_id, pkt_type) + body + b"\x00\x00"
    return struct.pack("<i", len(data)) + data


def read_exact(sock, n):
    buf = b""
    while len(buf) < n:
        chunk = sock.recv(n - len(buf))
        if not chunk:
            raise EOFError("connection closed")
        buf += chunk
    return buf


def read_packet(sock):
    (length,) = struct.unpack("<i", read_exact(sock, 4))
    data = read_exact(sock, length)
    req_id, pkt_type = struct.unpack("<ii", data[:8])
    payload = data[8:-2].decode("utf-8", "replace")
    return req_id, pkt_type, payload


def main():
    print(f"connecting to {HOST}:{PORT} ...")
    with socket.create_connection((HOST, PORT), timeout=5) as sock:
        sock.sendall(encode(1, SERVERDATA_AUTH, PASSWORD))
        req_id, pkt_type, _ = read_packet(sock)
        if req_id == -1:
            print("auth FAILED")
            return 1
        print("auth ok")

        print(f"sending command: {COMMAND!r}")
        sock.sendall(encode(2, SERVERDATA_EXECCOMMAND, COMMAND))

        sock.settimeout(IDLE)
        count = 0
        while True:
            try:
                req_id, pkt_type, payload = read_packet(sock)
            except socket.timeout:
                break
            count += 1
            print(f"[packet {count}] id={req_id} type={pkt_type} :: {payload!r}")

        if count == 0:
            print("(no response packet received)")
        else:
            print(f"total {count} packet(s)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
