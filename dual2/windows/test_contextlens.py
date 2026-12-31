"""Serve owned selection fixtures and verify the Windows WebView2 pilot."""

import argparse
from contextlib import ExitStack
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import shutil
import subprocess
import tempfile
import threading

from test_bridge import until, user, window


class SelectionPages(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_GET(self):
        marker = '<meta name="contextlens-fixture" content="dual2-owned-v1">'
        content = ""
        setup = ""
        if self.path in ("/blade/1", "/blade/2"):
            text = "Leech lattice" if self.path == "/blade/1" else "Nat.add_comm"
            content = f'<p data-contextlens-context><span id="pick">{text}</span></p>'
            setup = """
const range = document.createRange();
range.selectNodeContents(document.getElementById('pick'));
window.getSelection().addRange(range);
"""
            if self.path == "/blade/1":
                # Keep the actual script callback pending long enough to switch blades.
                setup += """
const nativeSelection = window.getSelection.bind(window);
window.getSelection = () => {
  const until = performance.now() + 450;
  while (performance.now() < until) {}
  return nativeSelection();
};
"""
        elif self.path == "/blade/3":
            content = '<div contenteditable="true" id="pick">Editable fixture text</div>'
            if not self.server.editable_served:
                self.server.editable_served = True
                setup = """
const editor = document.getElementById('pick');
editor.focus();
const range = document.createRange();
range.selectNodeContents(editor);
window.getSelection().addRange(range);
"""
            else:
                content = "<p>Empty selection fixture</p>"
        elif self.path == "/blade/4":
            content = '<input id="pick" aria-label="Password fixture" type="password" value="TEST-PASSWORD">'
            setup = "const field = document.getElementById('pick'); field.focus(); field.select();"
        elif self.path == "/outside":
            marker = ""
            content = "<p>Outside the allowed blade route</p>"
        else:
            self.send_error(404)
            return

        body = ("<!doctype html><meta charset=utf-8><title>Owned Dual2 fixture</title>"
                + marker + content + "<script>" + setup + "</script>").encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def run(exe, kiwix, lean):
    root = Path(tempfile.mkdtemp(prefix="dual2-contextlens-"))
    for source, name in [(kiwix, "contextlens-kiwix.json"), (lean, "contextlens-lean.json")]:
        if source:
            shutil.copyfile(source, root / name)
    with ThreadingHTTPServer(("127.0.0.1", 0), SelectionPages) as fixture, ExitStack() as cleanup:
        fixture.editable_served = False
        worker = threading.Thread(target=fixture.serve_forever)
        worker.start()
        cleanup.callback(worker.join)
        cleanup.callback(fixture.shutdown)
        proc = subprocess.Popen([str(exe.resolve()), "--contextlens-test", str(root), str(fixture.server_port)])
        handle = None
        try:
            def ready():
                if proc.poll() is not None:
                    error = root / "startup-error.txt"
                    raise RuntimeError(error.read_text() if error.exists() else f"startup exit {proc.returncode}")
                return window(proc.pid)

            handle = until(ready, "native ContextLens pilot")
            receipt = root / "ui-result.json"
            # The shell writes one small JSON result. Wait for it to finish writing.
            def result():
                try:
                    return json.loads(receipt.read_text(encoding="utf-8"))
                except (FileNotFoundError, json.JSONDecodeError):
                    return None

            data = until(result, "WebView2 ContextLens checks")
        finally:
            if handle:
                user.PostMessageW(handle, 0x10, 0, 0)
            try:
                proc.wait(8)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
        data["browserProcessExit"] = proc.returncode
        data["providerIndexesSupplied"] = {"kiwix": bool(kiwix), "lean": bool(lean)}
        return data


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("exe", type=Path)
    parser.add_argument("--kiwix", type=Path)
    parser.add_argument("--lean", type=Path)
    parser.add_argument("--receipt", type=Path)
    args = parser.parse_args()
    result = run(args.exe, args.kiwix, args.lean)
    rendered = json.dumps(result, indent=2)
    print(rendered)
    if args.receipt:
        args.receipt.write_text(rendered + "\n", encoding="utf-8")
    assert result["result"] == "PASS", result
    assert result["browserProcessExit"] == 0, result
    assert result["archiveAvailable"] == bool(args.kiwix), result
    assert result["leanAvailable"] == bool(args.lean), result


if __name__ == "__main__":
    main()
