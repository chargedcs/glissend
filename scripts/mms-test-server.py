"""Loopback-only MMSC fixture for synthetic emulator MMS submissions."""

import sys
from http.server import BaseHTTPRequestHandler, HTTPServer


class Mmsc(BaseHTTPRequestHandler):
    timeout = 5

    def do_POST(self):
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            self.send_error(400)
            return
        if self.path != "/mmsc" or not 1 <= length <= 1_048_576:
            self.send_error(400)
            return

        payload = self.rfile.read(length)
        transaction, terminated, _ = payload[3:104].partition(b"\x00")
        if (
            len(payload) != length
            or not payload.startswith(b"\x8c\x80\x98")
            or not transaction
            or not terminated
            or not all(32 <= char <= 126 for char in transaction)
            or any(marker not in payload for marker in expected)
        ):
            self.send_error(400)
            return

        response = b"\x8c\x81\x98" + transaction + b"\x00\x8d\x92\x92\x80\x8b" + message_id + b"\x00"
        self.send_response(200)
        self.send_header("Content-Type", "application/vnd.wap.mms-message")
        self.send_header("Content-Length", str(len(response)))
        self.end_headers()
        self.wfile.write(response)
        print("Accepted synthetic group MMS", flush=True)


if __name__ == "__main__":
    message_id = sys.argv[1].encode("ascii")
    expected = [marker.encode("ascii") for marker in sys.argv[2:]]
    with HTTPServer(("127.0.0.1", 0), Mmsc) as server:
        print(server.server_port, flush=True)
        server.serve_forever()
