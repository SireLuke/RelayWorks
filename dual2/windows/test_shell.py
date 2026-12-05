"""Run the merged deck's actual toolbar, rails and palette on local WebView2 pages."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile
import threading
from contextlib import ExitStack
from http.server import ThreadingHTTPServer
from test_bridge import Page, until, window, user


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("exe", type=Path)
    parser.add_argument("--receipt", type=Path)
    args = parser.parse_args()
    root = Path(tempfile.mkdtemp(prefix="dual2-shell-"))
    with ThreadingHTTPServer(("127.0.0.1",0), Page) as fixture, ExitStack() as cleanup:
        worker = threading.Thread(target=fixture.serve_forever)
        worker.start()
        cleanup.callback(worker.join)
        cleanup.callback(fixture.shutdown)
        proc = subprocess.Popen([str(args.exe.resolve()),"--ui-test",str(root),str(fixture.server_port)])
        hwnd = None
        try:
            def ready():
                if proc.poll() is not None:
                    failure = root / "startup-error.txt"
                    raise RuntimeError(failure.read_text() if failure.exists() else f"startup exit {proc.returncode}")
                return window(proc.pid)
            hwnd = until(ready,"native deck")
            path = root / "ui-result.json"
            until(lambda: path.exists(), "shell controls")
            result = json.loads(path.read_text())
            if result["result"] != "PASS":
                raise RuntimeError(result)
        finally:
            if hwnd:
                user.PostMessageW(hwnd,0x10,0,0)
            try:
                proc.wait(8)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
        assert proc.returncode == 0
        ws = json.loads((root/"workspace.json").read_text())
        assert ws["Mode"]=="Council" and ws["Palettes"]["Fixture"][0]=="#87ab12"
        print(json.dumps(result,indent=2))
        if args.receipt:
            args.receipt.write_text(json.dumps(result,indent=2))


if __name__ == "__main__":
    main()
