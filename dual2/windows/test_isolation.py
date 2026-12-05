"""Run the Windows Tauri profile gate. Standard-library Python 3.9+."""
import argparse
from datetime import datetime, timezone
from http.cookies import SimpleCookie
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import secrets
import subprocess
import tempfile
import threading
import time


class Fixture(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, body, mime="text/plain", cookie=None):
        self.send_response(200)
        self.send_header("Content-Type", mime)
        self.send_header("Cache-Control", "no-store")
        if cookie:
            self.send_header("Set-Cookie", cookie)
        self.end_headers()
        self.wfile.write(body.encode())

    def do_GET(self):
        route = self.path.split("/")
        if len(route) != 3 or route[2] not in ("1", "2", "3", "4"):
            self.send_error(404)
            return
        blade = int(route[2])
        phase = self.server.phase
        if route[1] == "blade":
            # Only blade 1 may seed, and only during the first launch.
            setup = "await fetch('/seed/1');" if phase == "write" and blade == 1 else ""
            self.reply(f"""<!doctype html><title>Blade {blade}</title>
<h1>Blade {blade}</h1><script>(async () => {{
  {setup}
  await fetch('/observe/{blade}');
}})()</script>""", "text/html; charset=utf-8")
        elif route[1] == "seed" and blade == 1 and phase == "write":
            self.reply("seeded", cookie=f"dual2_probe={self.server.marker}; Path=/; Max-Age=86400; SameSite=Strict")
        elif route[1] == "observe":
            # The writer's second request must carry the cookie before any
            # sibling observation counts. Reissue early sibling requests.
            if phase == "write" and blade != 1 and not self.server.ready.is_set():
                if not self.server.ready.wait(45):
                    self.send_error(408)
                    return
                self.send_response(307)
                self.send_header("Location", self.path)
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                return
            jar = SimpleCookie()
            jar.load(self.headers.get("Cookie", ""))
            cookie = jar.get("dual2_probe")
            value = "absent" if cookie is None else ("match" if cookie.value == self.server.marker else "unexpected")
            with self.server.lock:
                self.server.observed[blade] = value
                if blade == 1:
                    self.server.ready.set()
                if len(self.server.observed) == 4:
                    self.server.done.set()
            self.reply("observed")
        else:
            self.send_error(404)


def launch(server, exe, root, mode, phase):
    server.phase = phase
    server.observed = {}
    server.ready = threading.Event()
    server.done = threading.Event()
    stop = root / (phase + ".stop")
    proc = subprocess.Popen([str(exe), "--isolation", str(root), str(server.server_port), str(stop), mode])
    try:
        deadline = time.monotonic() + 90
        while not server.done.wait(0.1):
            if proc.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError(f"{mode}/{phase} failed to report all blades: {server.observed}; exit={proc.poll()}")
    finally:
        stop.touch()
        try:
            proc.wait(timeout=15)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait()
            raise RuntimeError("App failed to shut down cleanly")
    if proc.returncode:
        raise RuntimeError(f"Probe exited with code {proc.returncode}")
    return {"phase": phase, "pid": proc.pid, "cookies": [server.observed[i] for i in range(1, 5)]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("exe", type=Path)
    parser.add_argument("--receipt", type=Path)
    args = parser.parse_args()
    root = Path(tempfile.mkdtemp(prefix="dual2-isolation-"))
    with ThreadingHTTPServer(("127.0.0.1", 0), Fixture) as server:
        server.lock = threading.Lock()
        threading.Thread(target=server.serve_forever, daemon=True).start()
        report = {"utc": datetime.now(timezone.utc).isoformat(), "origin": f"http://127.0.0.1:{server.server_port}", "runs": []}
        for mode in ("shared", "isolated"):
            directory = root / mode
            directory.mkdir()
            server.marker = secrets.token_hex(16)
            expected = ["match"] * 4 if mode == "shared" else ["match"] + ["absent"] * 3
            for phase in ("write", "restart"):
                row = launch(server, args.exe.resolve(), directory, mode, phase)
                row["profiles"] = mode
                report["runs"].append(row)
                print(row, flush=True)
                if row["cookies"] != expected:
                    raise RuntimeError(f"Expected {expected}")
        server.shutdown()
    report["result"] = "PASS"
    if args.receipt:
        args.receipt.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print("PASS. Test profiles:", root)


if __name__ == "__main__":
    main()
