#!/usr/bin/env python3
"""Tiny cape server. Only stdlib. Run: python3 server.py  (port 8787)
Uploads are verified through Mojang's session server, so nobody can set another player's cape."""
import json, os, secrets, struct, time, urllib.parse, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DATA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "capes")
os.makedirs(DATA, exist_ok=True)
MAX = 4 * 1024 * 1024
challenges = {}  # serverId -> expiry

def png_ok(b):
    if len(b) > MAX or b[:8] != b"\x89PNG\r\n\x1a\n": return False
    w, h = struct.unpack(">II", b[16:24])
    return w % 64 == 0 and w <= 1024 and h % (w // 2) == 0 and h // (w // 2) <= 120

def verify(username, server_id):
    exp = challenges.pop(server_id, 0)
    if exp < time.time(): return None
    url = "https://sessionserver.mojang.com/session/minecraft/hasJoined?" + urllib.parse.urlencode(
        {"username": username, "serverId": server_id})
    try:
        with urllib.request.urlopen(url, timeout=8) as r:
            if r.status != 200: return None
            return json.load(r)["id"]  # uuid without dashes
    except Exception:
        return None

class H(BaseHTTPRequestHandler):
    def _send(self, code, body=b"", ctype="application/json"):
        self.send_response(code); self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)

    def do_POST(self):
        if self.path == "/challenge":
            sid = secrets.token_hex(20); challenges[sid] = time.time() + 60
            for k in [k for k, v in challenges.items() if v < time.time()]: challenges.pop(k, None)
            return self._send(200, json.dumps({"serverId": sid}).encode())
        self._send(404)

    def do_GET(self):
        if self.path.startswith("/cape/"):
            u = self.path[6:].replace("-", "").lower()
            if len(u) == 32 and u.isalnum():
                p = os.path.join(DATA, u + ".png")
                if os.path.isfile(p):
                    ms = "0"
                    try: ms = open(p + ".ms").read().strip()
                    except OSError: pass
                    self.send_response(200); body = open(p, "rb").read()
                    self.send_header("Content-Type", "image/png"); self.send_header("X-Frame-Ms", ms)
                    self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body); return
        self._send(404)

    def _auth(self):
        return verify(self.headers.get("X-Username", ""), self.headers.get("X-Server-Id", ""))

    def do_PUT(self):
        if self.path != "/cape": return self._send(404)
        n = int(self.headers.get("Content-Length", 0))
        if n <= 0 or n > MAX: return self._send(413)
        body = self.rfile.read(n)
        uuid = self._auth()
        if not uuid: return self._send(401)
        if not png_ok(body): return self._send(400)
        with open(os.path.join(DATA, uuid + ".png"), "wb") as f: f.write(body)
        try: ms = max(0, min(2000, int(self.headers.get("X-Frame-Ms", "0"))))
        except ValueError: ms = 0
        with open(os.path.join(DATA, uuid + ".png.ms"), "w") as f: f.write(str(ms))
        self._send(204)

    def do_DELETE(self):
        if self.path != "/cape": return self._send(404)
        uuid = self._auth()
        if not uuid: return self._send(401)
        for ext in (".png", ".png.ms"):
            try: os.remove(os.path.join(DATA, uuid + ext))
            except FileNotFoundError: pass
        self._send(204)

if __name__ == "__main__":
    print("Cape server on :8787")
    ThreadingHTTPServer(("0.0.0.0", 8787), H).serve_forever()
