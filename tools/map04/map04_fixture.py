#!/usr/bin/env python3
"""Loopback-only MAP-04 host fixture. No external data or Android device required for --self-test."""
import argparse
from collections import Counter
import http.client
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import re
import struct
from threading import Event, Lock, Thread
import zlib


HOST = "127.0.0.1"
A = (4, 4, 6)
B = (4, 11, 6)
TILE_SIZE = 512  # With a 256px source, MapLibre maps camera z4 to canonical z5.
HALF = TILE_SIZE // 2
RGB_A = ((210, 40, 35), (70, 170, 45), (42, 75, 186), (235, 181, 35))
TILE_URL = re.compile(r"/tiles/(\d{1,2})/(\d{1,6})/(\d{1,6})\.png\Z")


def png(signals):
    def chunk(key, data):
        return struct.pack(">I", len(data)) + key + data + struct.pack(">I", zlib.crc32(key + data))
    rows = bytearray()
    for y in range(TILE_SIZE):
        rows.append(0)
        rows.extend(bytes(signals[0 if y < HALF else 2]) * HALF)
        rows.extend(bytes(signals[1 if y < HALF else 3]) * HALF)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", TILE_SIZE, TILE_SIZE, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(bytes(rows))) + chunk(b"IEND", b""))


class Fixture:
    def __init__(self, timeout):
        self.lock = Lock()
        self.tile_hits = Counter()
        self.b_released = Event()
        self.b_waiting = Event()
        self.b_served = 0
        self.b_timed_out = 0
        self.timeout = timeout
        self.rendered_a = png(RGB_A)
        self.rendered_b = png(((140, 50, 180),) * 4)
        self.unmarked = png(((78, 78, 78),) * 4)

    def style(self, port):
        return {
            "version": 8, "name": "MAP-04 synthetic raster",
            "sources": {"fixture": {
                "type": "raster", "tiles": [f"http://{HOST}:{port}/tiles/{{z}}/{{x}}/{{y}}.png"],
                "minzoom": 4, "maxzoom": 4, "tileSize": TILE_SIZE
            }},
            "layers": [
                {"id": "fixture-background", "type": "background",
                 "paint": {"background-color": "#26313D"}},
                {"id": "fixture", "type": "raster", "source": "fixture",
                 "paint": {"raster-fade-duration": 0}},
            ],
        }

    def snapshot(self):
        with self.lock:
            return dict(a_requested=self.tile_hits[A], b_requested=self.tile_hits[B],
                        b_released=self.b_released.is_set(), b_served=self.b_served,
                        b_timed_out=self.b_timed_out,
                        tiles={"/".join(map(str, k)): v for k, v in self.tile_hits.items()})


def new_server(port, fixture):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, _format, *_args):
            pass

        def send_data(self, code, payload, media):
            try:
                self.send_response(code)
                self.send_header("Content-Type", media)
                self.send_header("Content-Length", str(len(payload)))
                self.send_header("Cache-Control", "public, max-age=86400" if media == "image/png" or self.path == "/style.json" else "no-store")
                self.end_headers()
                self.wfile.write(payload)
                return True
            except (BrokenPipeError, ConnectionResetError):
                return False

        def send_json(self, code, body):
            return self.send_data(code, json.dumps(body).encode(), "application/json")

        def do_GET(self):
            if self.path == "/style.json":
                return self.send_json(200, fixture.style(self.server.server_address[1]))
            if self.path == "/fixture/status":
                return self.send_json(200, fixture.snapshot())
            match = TILE_URL.fullmatch(self.path)
            if not match:
                return self.send_json(404, {"error": "unknown fixture path"})
            key = tuple(map(int, match.groups()))
            with fixture.lock:
                fixture.tile_hits[key] += 1
                if key == B:
                    fixture.b_waiting.set()
            if key[0] != 4 or any(n >= 16 for n in key[1:]):
                return self.send_json(404, {"error": "only z4 XYZ tiles are configured"})
            if key == B:
                if not fixture.b_released.wait(fixture.timeout):
                    with fixture.lock:
                        fixture.b_timed_out += 1
                    return self.send_json(504, {"error": "fixture release deadline"})
            image = fixture.rendered_a if key == A else fixture.rendered_b if key == B else fixture.unmarked
            written = self.send_data(200, image, "image/png")
            if key == B and written:
                with fixture.lock:
                    fixture.b_served += 1

        def do_POST(self):
            if self.path != "/fixture/release-b":
                return self.send_json(404, {"error": "unknown fixture path"})
            if not fixture.b_waiting.is_set():
                return self.send_json(409, {"error": "B has not been requested"})
            fixture.b_released.set()
            return self.send_json(200, fixture.snapshot())

    return ThreadingHTTPServer((HOST, port), Handler)


def check():
    fixture = Fixture(6)
    with new_server(0, fixture) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        def request(path, method="GET"):
            conn = http.client.HTTPConnection(HOST, server.server_port, timeout=7)
            try:
                conn.request(method, path)
                result = conn.getresponse()
                return result.status, result.read()
            finally:
                conn.close()

        received = []
        try:
            assert request("/fixture/release-b", "POST")[0] == 409
            version, style = request("/style.json")
            assert version == 200 and str(server.server_port).encode() in style
            parsed = json.loads(style)
            assert parsed["sources"]["fixture"]["tileSize"] == TILE_SIZE
            layers = parsed["layers"]
            assert layers[0]["id"] == "fixture-background" and layers[0]["paint"]["background-color"] == "#26313D"
            assert layers[1]["id"] == "fixture"
            assert fixture.snapshot()["tiles"].get("4/1/12", 0) == 0
            code, a = request("/tiles/4/4/6.png")
            assert code == 200 and a == fixture.rendered_a
            flat = zlib.decompress(a[41:-16])
            assert struct.unpack_from(">II", a, 16) == (TILE_SIZE, TILE_SIZE)
            q1, q3 = TILE_SIZE // 4, TILE_SIZE * 3 // 4
            for i, (x, y) in enumerate(((q1, q1), (q3, q1), (q1, q3), (q3, q3))):
                offset = y * (TILE_SIZE * 3 + 1) + 1 + x * 3
                assert tuple(flat[offset:offset + 3]) == RGB_A[i]
            pending = Thread(target=lambda: received.append(request("/tiles/4/11/6.png")), daemon=True)
            pending.start()
            assert fixture.b_waiting.wait(4)
            assert not received and fixture.snapshot()["b_served"] == 0
            assert request("/fixture/release-b", "POST")[0] == 200
            pending.join(5)
            assert received == [(200, fixture.rendered_b)]
            # Verify that a real wrong-z tile cannot masquerade as fixture coverage.
            assert request("/tiles/5/8/12.png")[0] == 404
            assert fixture.snapshot()["a_requested"] == 1
            assert fixture.snapshot()["b_requested"] == 1
            print("MAP-04 loopback fixture OK: four colour samples and observed B request/release barrier")
        finally:
            fixture.b_released.set()
            server.shutdown()
            thread.join(3)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--port", type=int, default=18404)
    args = parser.parse_args()
    if args.self_test:
        return check()
    with new_server(args.port, Fixture(45)) as server:
        print(f"MAP-04 fixture listening on {HOST}:{server.server_port}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
