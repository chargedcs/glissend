"""Send a synthetic SMS each way between two disposable Cuttlefish guests."""

import re
import secrets
import shlex
import socket
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from contextlib import ExitStack
from pathlib import Path
from threading import Thread

ADB = "/usr/lib/cuttlefish-common/bin/adb"
APP = "dev.glissend"
DUMP = "/data/local/tmp/glissend-peer.xml"


def adb(serial, *args, timeout=30):
    return subprocess.check_output([ADB, "-s", serial, *args], text=True, timeout=timeout).strip()


def shell(serial, *args, timeout=12):
    return adb(serial, "shell", shlex.join(args), timeout=timeout)


def window(serial):
    for _ in range(3):
        try:
            result = shell(serial, "uiautomator", "dump", DUMP)
            if "dumped to" in result:
                return shell(serial, "cat", DUMP)
        except subprocess.TimeoutExpired:
            pass
    raise RuntimeError(f"{serial}: could not read the Android view")


def send_button(serial):
    for _ in range(5):
        for node in ET.fromstring(window(serial)).iter("node"):
            if node.get("content-desc") == "Send text message":
                left, top, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
                return (left + right) // 2, (top + bottom) // 2
        time.sleep(1)
    raise RuntimeError(f"{serial}: the SMS composer did not offer Send")


def modem_address(identifier):
    return f"\0modem_simulator{identifier}".encode()


def relay(listener, target):
    while True:
        source, _ = listener.accept()
        with source:
            try:
                source.settimeout(5)
                frame = b""
                while b"\r" not in frame and len(frame) < 4096:
                    chunk = source.recv(4096 - len(frame))
                    if not chunk:
                        break
                    frame += chunk
                if re.fullmatch(rb"REM0AT\+REMOTESMS=(?:[a-fA-F0-9]{2})+\r", frame):
                    with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as peer:
                        peer.settimeout(5)
                        # This host build binds the destination with full sockaddr_un padding.
                        peer.connect(modem_address(target).ljust(108, b"\0"))
                        peer.sendall(frame)
            except OSError as error:
                print(f"SMS relay error for modem {target}: {error}", file=sys.stderr)


def verify_row(serial, folder, body, address):
    for _ in range(15):
        result = shell(serial, "content", "query", "--uri", f"content://sms/{folder}",
                       "--projection", "address:sub_id", "--where", f"body='{body}'")
        rows = [line for line in result.splitlines() if line.startswith("Row: ")]
        if rows:
            if len(rows) != 1 or f"address={address}," not in rows[0]:
                raise RuntimeError(f"{serial}: unexpected synthetic {folder} row count or address")
            return
        time.sleep(1)
    raise RuntimeError(f"{serial}: no synthetic message in {folder}")


def main(apk):
    if not Path("/.dockerenv").is_file():
        raise SystemExit("Run this inside the disposable Cuttlefish test container")

    guests = {6520: 1001, 6521: 1002}
    serials = {port: f"127.0.0.1:{port}" for port in guests}
    for serial in serials.values():
        subprocess.run([ADB, "connect", serial], check=True, timeout=12)
        if (shell(serial, "getprop", "ro.product.device") != "vsoc_x86_64_only"
                or shell(serial, "getprop", "gsm.sim.state") != "LOADED"):
            raise SystemExit("Expected an x86_64 Cuttlefish phone with one loaded SIM")
        adb(serial, "install", "-r", apk)
        shell(serial, "cmd", "role", "add-role-holder", "android.app.role.SMS", APP)
        shell(serial, "pm", "grant", APP, "android.permission.POST_NOTIFICATIONS")
        shell(serial, "input", "keyevent", "KEYCODE_WAKEUP")
        shell(serial, "wm", "dismiss-keyguard")

    with ExitStack() as stack:
        for port, target in guests.items():
            listener = stack.enter_context(socket.socket(socket.AF_UNIX, socket.SOCK_STREAM))
            listener.bind(modem_address(port))
            listener.listen()
            Thread(target=relay, args=(listener, target), daemon=True).start()

        for origin, destination in [(6520, 6521), (6521, 6520)]:
            sender, receiver = serials[origin], serials[destination]
            body = f"GlissendPeer{secrets.token_hex(6)}"
            shell(sender, "am", "force-stop", APP)
            shell(sender, "am", "start", "-W", "-a", "android.intent.action.SENDTO",
                  "-d", f"sms:{destination}", "-p", APP, "--es", "sms_body", body)
            x, y = send_button(sender)
            shell(sender, "input", "tap", str(x), str(y))
            verify_row(sender, "sent", body, destination)
            verify_row(receiver, "inbox", body, guests[origin])
            shell(receiver, "am", "force-stop", APP)
            shell(receiver, "am", "start", "-W", "-n", f"{APP}/.MainActivity")
            if body not in window(receiver):
                raise RuntimeError(f"{receiver}: synthetic message missing after relaunch")
            print(f"{origin} -> {destination}: one Sent row, one Inbox row, visible after relaunch")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Pass the path to the signed Glissend APK inside the test container")
    main(sys.argv[1])
