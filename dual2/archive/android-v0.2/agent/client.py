"""Local Android council client. Accepts one JSON command on stdin."""
from credentials import load
import http.client
import json
import os
from pathlib import Path
import sys
from urllib.parse import urlsplit


def call(action, **parameters):
    config = load(Path(os.environ["DUAL2_CONNECTION"]))
    endpoint = urlsplit(config["endpoint"])
    if (endpoint.scheme, endpoint.hostname, endpoint.path) != ("http", "127.0.0.1", "/v1") or not endpoint.port or endpoint.username or endpoint.password:
        raise ValueError("Expected a loopback Dual² connection")
    conn = http.client.HTTPConnection("127.0.0.1", endpoint.port, timeout=10)
    try:
        conn.request("POST", "/v1", json.dumps({"action": action, **parameters}), {
            "Authorization": "Bearer " + config["token"], "Content-Type": "application/json"
        })
        response = conn.getresponse()
        result = json.loads(response.read())
        if response.status != 200:
            raise RuntimeError(result.get("error", "Council request failed"))
        return result
    finally:
        conn.close()


if __name__ == "__main__":
    try:
        print(json.dumps(call(**json.load(sys.stdin)), ensure_ascii=False))
    except (KeyError, OSError, ValueError, RuntimeError) as exc:
        sys.exit(f"Dual²: {exc}")

