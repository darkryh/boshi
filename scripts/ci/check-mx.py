"""Resolve a synthetic MX with the actual demo executable, without external mail or DNS."""
import os
import socketserver
import struct
import subprocess
import sys
import threading


class MailZone(socketserver.BaseRequestHandler):
    def handle(self):
        packet, sock = self.request
        question = b"\x05boshi\x04test\0" + struct.pack("!HH", 15, 1)
        if not packet[12:].startswith(question):
            return
        header = packet[:2] + struct.pack("!HHHHH", 0x8180, 1, 1, 0, 0)
        data = b"\0\x0a\x02mx\xc0\x0c"
        answer = struct.pack("!HHHIH", 0xc00c, 15, 1, 60, len(data)) + data
        sock.sendto(header + question + answer, self.client_address)


with socketserver.UDPServer(("127.0.0.1", 0), MailZone) as zone:
    threading.Thread(target=zone.serve_forever, daemon=True).start()
    env = dict(os.environ, DNS_SERVERS=f"127.0.0.1#{zone.server_address[1]}", BOSHI_MX_DOMAIN="boshi.test")
    output = subprocess.check_output([sys.argv[1], "--check-mx"], env=env, text=True, timeout=20)
    assert "10 mx.boshi.test" in output.splitlines(), output
    zone.shutdown()
    print("MX lookup passed")
