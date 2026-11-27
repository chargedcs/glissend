"""Loopback-only MMSC fixture for synthetic emulator MMS traffic."""

import base64
import hashlib
import os
import re
import sys
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from time import monotonic, sleep, time


SENDER = "2025550193"
DIRECT_SENDER = "2025550178"
DOWNLOAD_ONLY_SENDER = "2025550179"
MANUAL_GROUP_SENDER = "2025550177"
CONFLICT_NOTICE_SENDER = "2025550176"
GROUP_MEMBERS = (b"+15551234567", b"2025550188", b"2025550187")
MIME = "application/vnd.wap.mms-message"
PIXEL = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGPw3rrsPwAFmwKmc2u4jQAAAABJRU5ErkJggg==")


def long_integer(value):
    data = value.to_bytes((value.bit_length() + 7) // 8, "big")
    return bytes([len(data)]) + data


def semi_octets(digits):
    return bytes.fromhex("".join(second + first for first, second in zip(digits[::2], digits[1::2])))


def originator(sender):
    phone = sender.encode("ascii") + b"/TYPE=PLMN\0"
    return b"\x89" + bytes([len(phone) + 1]) + b"\x80" + phone


def sender_for(mode):
    if mode == "--delete-download":
        return "2025550175"
    if mode == "--incoming-direct":
        return DIRECT_SENDER
    if mode == "--incoming-group-download-only":
        return DOWNLOAD_ONLY_SENDER
    if mode == "--incoming-group-manual":
        return MANUAL_GROUP_SENDER
    if mode == "--incoming-group-conflict":
        return CONFLICT_NOTICE_SENDER
    return SENDER


def notification(port, transaction, sender):
    location = f"http://10.0.2.2:{port}/retrieve/{transaction.decode('ascii')}".encode("ascii")
    mms = (
        b"\x8c\x82\x98" + transaction + b"\0\x8d\x92" + originator(sender)
        + b"\x8a\x80\x8e" + long_integer(1024)
        + b"\x88\x04\x81" + long_integer(3600)
        + b"\x83" + location + b"\0"
    )
    # A port-addressed WSP Push with MMS content type.
    wap = b"\x06\x05\x04\x0b\x84\x23\xf0\x01\x06\x01\xbe" + mms
    timestamp = semi_octets(datetime.now(timezone.utc).strftime("%y%m%d%H%M%S")) + b"\x00"
    assert len(wap) <= 140
    return (
        b"\x00\x40" + bytes([len(sender)]) + b"\x81" + semi_octets(sender)
        + b"\x00\x15" + timestamp + bytes([len(wap)]) + wap
    )


class Mmsc(BaseHTTPRequestHandler):
    timeout = 5
    sent_invalid_retrieve = False

    def reply(self, response):
        self.send_response(200)
        self.send_header("Content-Type", MIME)
        self.send_header("Content-Length", str(len(response)))
        self.end_headers()
        self.wfile.write(response)

    def do_GET(self):
        if self.path != f"/retrieve/{inbound_id.decode('ascii')}":
            self.send_error(404)
            return
        if reject_first_download and not Mmsc.sent_invalid_retrieve:
            Mmsc.sent_invalid_retrieve = True
            self.reply(b"invalid synthetic MMS")
            print("Served one invalid MMS response", flush=True)
            return
        if sys.argv[1] == "--role-loss":
            print("Waiting for synthetic SMS role change", flush=True)
            gate = Path(os.environ["GLISSEND_MMS_TEST_GATE"])
            deadline = monotonic() + 25
            while not gate.exists():
                if monotonic() >= deadline:
                    self.send_error(503)
                    return
                sleep(0.05)
        parts = b"\x01" + bytes([len(inbound_text)]) + b"\x83" + inbound_text
        if include_image:
            parts += b"\x01" + bytes([len(PIXEL)]) + b"\xa0" + PIXEL
        recipients = b""
        if sys.argv[1].startswith("--incoming-group"):
            for field, number in zip((b"\x97", b"\x97", b"\x82"), GROUP_MEMBERS):
                recipients += field + number + b"/TYPE=PLMN\0"
        if sys.argv[1] == "--incoming-direct":
            recipients = b"\x97" + GROUP_MEMBERS[0] + b"/TYPE=PLMN\0"
        retrieve = (
            b"\x8c\x84\x98" + inbound_id + b"-ack\0\x8d\x92\x85"
            + long_integer(int(time()))
            + originator(SENDER if sys.argv[1] == "--incoming-group-conflict" else sender_for(sys.argv[1]))
            + recipients
            + b"\x8b" + inbound_id + b"\0\x99\x80\x84\xa3"
            + bytes([2 if include_image else 1]) + parts
        )
        self.reply(retrieve)
        print("Served synthetic incoming MMS", flush=True)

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
            or not transaction
            or not terminated
            or not all(32 <= char <= 126 for char in transaction)
        ):
            self.send_error(400)
            return
        if payload.startswith(b"\x8c\x83\x98") and transaction == inbound_id:
            self.reply(b"")
            return
        if payload.startswith(b"\x8c\x85\x98") and transaction == inbound_id + b"-ack":
            self.reply(b"")
            print("Accepted MMS retrieval acknowledgement", flush=True)
            return
        direct_reply = sys.argv[1] == "--incoming-direct" and b"Reply" + expected[0] in payload
        if not payload.startswith(b"\x8c\x80\x98") or (not direct_reply and any(marker not in payload for marker in expected)):
            self.send_error(400)
            return

        if sys.argv[1] in ("--send-photo", "--send-photo-only"):
            start = payload.find(b"\xff\xd8\xff")
            end = payload.find(b"\xff\xd9", start)
            if b"photo.jpg\0" not in payload or start < 0 or end < start:
                self.send_error(400)
                return
            print("Photo checksum", hashlib.sha256(payload[start:end + 2]).hexdigest(), flush=True)

        if sys.argv[1] == "--send-reject":
            self.reply(b"\x8c\x81\x98" + transaction + b"\x00\x8d\x92\x92\xe0")
            print("Rejected synthetic group MMS", flush=True)
            return

        message_id = outbound_id
        if sys.argv[1] in ("--reply", "--incoming-group", "--incoming-group-manual", "--incoming-direct") and b"Reply" + expected[0] in payload:
            recipients = re.findall(rb"([+0-9]+)/TYPE=PLMN\0", payload)
            reply_recipients = expected[1:]
            if sys.argv[1].startswith("--incoming-group"):
                reply_recipients = [*reply_recipients, sender_for(sys.argv[1]).encode("ascii")]
            elif direct_reply:
                reply_recipients = [DIRECT_SENDER.encode("ascii")]
            if sorted(recipients) != sorted(reply_recipients):
                self.send_error(400)
                return
            message_id += b"-reply"
        response = b"\x8c\x81\x98" + transaction + b"\x00\x8d\x92\x92\x80\x8b" + message_id + b"\x00"
        self.reply(response)
        print("Accepted synthetic group MMS", flush=True)


if __name__ == "__main__":
    if sys.argv[1] == "--notification":
        print(notification(int(sys.argv[2]), sys.argv[3].encode("ascii"), sender_for(next(iter(sys.argv[4:]), ""))).hex())
    elif sys.argv[1] == "--fixture-image":
        sys.stdout.buffer.write(PIXEL)
    else:
        reject_first_download = sys.argv[1] == "--download"
        include_image = sys.argv[1] in ("--download", "--role-loss", "--incoming-direct", "--delete-download") or sys.argv[1].startswith("--incoming-group")
        outbound_id, inbound_id, inbound_text, *expected = [item.encode("ascii") for item in sys.argv[2:]]
        with HTTPServer(("127.0.0.1", 0), Mmsc) as server:
            print(server.server_port, flush=True)
            server.serve_forever()
