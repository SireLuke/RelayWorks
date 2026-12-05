"""Exercise the native Windows menu and a single HTTP/1.1 agent connection."""
import argparse
import ctypes
from ctypes import wintypes as wt
from contextlib import ExitStack
from http.client import HTTPConnection
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import subprocess
import tempfile
import threading
import time
from urllib.parse import urlsplit

user = ctypes.WinDLL("user32", use_last_error=True)
callback_type = ctypes.WINFUNCTYPE(wt.BOOL, wt.HWND, wt.LPARAM)
for name, restype, args in [
    ("EnumWindows", wt.BOOL, [callback_type, wt.LPARAM]),
    ("GetWindowThreadProcessId", wt.DWORD, [wt.HWND, ctypes.POINTER(wt.DWORD)]),
    ("GetWindowTextW", ctypes.c_int, [wt.HWND, wt.LPWSTR, ctypes.c_int]),
    ("GetMenu", wt.HMENU, [wt.HWND]),
    ("GetMenuItemCount", ctypes.c_int, [wt.HMENU]),
    ("GetMenuItemID", wt.UINT, [wt.HMENU, ctypes.c_int]),
    ("GetMenuStringW", ctypes.c_int, [wt.HMENU, wt.UINT, wt.LPWSTR, ctypes.c_int, wt.UINT]),
    ("PostMessageW", wt.BOOL, [wt.HWND, wt.UINT, wt.WPARAM, wt.LPARAM])
]:
    fn = getattr(user, name)
    fn.restype, fn.argtypes = restype, args


def until(fn, description):
    end = time.monotonic() + 30
    while time.monotonic() < end:
        result = fn()
        if result:
            return result
        time.sleep(.06)
    raise RuntimeError("Timed out: " + description)


def title(hwnd):
    buf = ctypes.create_unicode_buffer(512)
    user.GetWindowTextW(hwnd, buf, len(buf))
    return buf.value


def window(pid):
    found = []
    @callback_type
    def visit(hwnd, unused):
        owner = wt.DWORD()
        user.GetWindowThreadProcessId(hwnd, ctypes.byref(owner))
        if owner.value == pid and "Bridge off" in title(hwnd):
            found.append(hwnd)
        return True
    user.EnumWindows(visit, 0)
    return next(iter(found), None)


def menu(hwnd, label):
    handle = user.GetMenu(hwnd)
    buf = ctypes.create_unicode_buffer(256)
    for i in range(user.GetMenuItemCount(handle)):
        user.GetMenuStringW(handle, i, buf, len(buf), 0x400)
        if buf.value.replace("&", "") == label:
            command = user.GetMenuItemID(handle, i)
            if not user.PostMessageW(hwnd, 0x111, command, 0):
                raise ctypes.WinError(ctypes.get_last_error())
            return
    raise RuntimeError("Missing menu: " + label)


class Page(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        self.send_response(200)
        self.send_header("Content-Type", "text/html")
        self.end_headers()
        self.wfile.write(b"<title>Dual2 local fixture</title><h1>Bridge test</h1>")


def exercise(hwnd, root, origin):
    credentials = root / "connection.json"
    assert not credentials.exists()
    menu(hwnd, "Enable bridge")
    until(lambda: "Bridge ready" in title(hwnd), "enable")
    info = json.loads(credentials.read_text())
    endpoint = urlsplit(info["endpoint"])
    assert endpoint.hostname == "127.0.0.1"
    conn = HTTPConnection(endpoint.hostname, endpoint.port, timeout=8)
    conn.connect()
    socket = conn.sock
    token = info["token"]

    def call(action, expected=200, credential=None, **params):
        headers = {"Content-Type": "application/json"}
        if credential is not None:
            headers["Authorization"] = "Bearer " + credential
        conn.request("POST", "/v1", json.dumps(dict(action=action, **params)), headers)
        response = conn.getresponse()
        result = json.loads(response.read())
        assert response.status == expected, (action, response.status, result)
        assert conn.sock is socket, "HTTP connection was replaced or closed"
        return result

    try:
        call("get_state", 401)
        call("activate_blade", 401, blade=4)
        call("get_state", 401, "incorrect")
        state = lambda: call("get_state", credential=token)
        initial = state()
        assert len(initial["blades"]) == 4 and initial["active_blade"] == 1
        until(lambda: "Agent connected" in title(hwnd), "connected indicator")
        call("activate_blade", credential=token, blade=2)
        assert state()["active_blade"] == 2 and "Claude" in title(hwnd)
        call("set_layout", credential=token, layout="Council")
        assert state()["layout"] == "Council"
        for action, blade in [("navigate", 1), ("open_in_blade", 3)]:
            dest = f"{origin}/{action}"
            call(action, credential=token, blade=blade, url=dest)
            until(lambda: state()["blades"][blade-1]["url"] == dest, action)
            assert state()["active_blade"] == (2 if action == "navigate" else 3)
        call("navigate", 400, token, blade=1, url="file:///C:/")
        call("unknown", 400, token)
        menu(hwnd, "Disconnect")
        until(lambda: "Bridge off" in title(hwnd) and not credentials.exists(), "disconnect")
        call("activate_blade", 403, token, blade=4)
        call("get_state", 403, token)
        assert "Meta AI" in title(hwnd)
        menu(hwnd, "Enable bridge")
        until(lambda: "Bridge ready" in title(hwnd), "re-enable")
        new_token = json.loads(credentials.read_text())["token"]
        assert new_token != token
        call("get_state", 401, token)
        assert call("get_state", credential=new_token)["active_blade"] == 3
        audit = (root / "actions.jsonl").read_text()
        assert token not in audit and new_token not in audit and origin not in audit
        rows = [json.loads(line) for line in audit.splitlines()]
        assert any(r["event"] == "activate_blade" and r["blade"] == 2 and r["status"] == 200 for r in rows)
        assert any(r["event"] == "rejected" and r["status"] == 403 for r in rows)
        return {"result":"PASS", "transport":"one TCP connection across disconnect and re-enable",
                "verified":["token required for reads and actions","all five API calls","native connected indicator",
                            "next action rejected after Disconnect","same blade after rejected action",
                            "old token rejected after re-enable","append-only action records omit tokens and URLs"]}
    finally:
        conn.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("exe", type=Path)
    parser.add_argument("--receipt", type=Path)
    args = parser.parse_args()
    root = Path(tempfile.mkdtemp(prefix="dual2-bridge-test-"))
    with ThreadingHTTPServer(("127.0.0.1", 0), Page) as fixture, ExitStack() as cleanup:
        worker = threading.Thread(target=fixture.serve_forever)
        worker.start()
        cleanup.callback(worker.join)
        cleanup.callback(fixture.shutdown)
        proc = subprocess.Popen([str(args.exe.resolve()), "--fixture", str(root), str(fixture.server_port)])
        hwnd = None
        try:
            hwnd = until(lambda: window(proc.pid), "deck startup")
            result = exercise(hwnd, root, f"http://127.0.0.1:{fixture.server_port}")
        finally:
            if hwnd:
                user.PostMessageW(hwnd, 0x10, 0, 0)
            try:
                proc.wait(timeout=8)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
        assert proc.returncode == 0 and not (root / "connection.json").exists()
        result["pid"] = proc.pid
        if args.receipt:
            args.receipt.write_text(json.dumps(result, indent=2), encoding="utf-8")
        print(json.dumps(result, indent=2))
    print("Temporary profiles and audit:", root)


if __name__ == "__main__":
    main()

