"""Keep the Android pairing secret in current-user OS protection."""
import base64
import ctypes
from ctypes import wintypes
import json
import os
from pathlib import Path
import tempfile
from urllib.parse import urlsplit
import uuid


def validate(info):
    endpoint = urlsplit(info["endpoint"])
    if (endpoint.scheme, endpoint.hostname, endpoint.path) != ("http", "127.0.0.1", "/v1") or not endpoint.port or endpoint.username or endpoint.password or endpoint.query or endpoint.fragment:
        raise ValueError("Expected the phone's exact loopback endpoint")
    token = info["token"]
    if not isinstance(token, str) or not token.isascii() or len(token) != 43 or not all(c.isalnum() or c in "-_" for c in token):
        raise ValueError("Invalid Dual² pairing secret")
    return {"endpoint": endpoint.geturl(), "token": token}


def dpapi(payload, encrypt):
    class Blob(ctypes.Structure):
        _fields_ = [("size", wintypes.DWORD), ("data", ctypes.c_void_p)]
    api = ctypes.WinDLL("crypt32", use_last_error=True)
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    fn = api.CryptProtectData if encrypt else api.CryptUnprotectData
    fn.argtypes = [ctypes.POINTER(Blob), ctypes.c_void_p, ctypes.c_void_p,
                   ctypes.c_void_p, ctypes.c_void_p, wintypes.DWORD, ctypes.POINTER(Blob)]
    fn.restype = wintypes.BOOL
    kernel.LocalFree.argtypes = [ctypes.c_void_p]
    kernel.LocalFree.restype = ctypes.c_void_p
    buf = ctypes.create_string_buffer(payload)
    source = Blob(len(payload), ctypes.cast(buf, ctypes.c_void_p))
    output = Blob()
    if not fn(ctypes.byref(source), None, None, None, None, 1, ctypes.byref(output)):
        raise OSError("Windows credential protection failed for this user")
    try:
        return ctypes.string_at(output.data, output.size)
    finally:
        kernel.LocalFree(output.data)


def vault():
    import sys
    if sys.platform == "darwin":
        from keyring.backends.macOS import Keyring
    elif sys.platform.startswith("linux"):
        from keyring.backends.SecretService import Keyring
    else:
        raise RuntimeError("Use a Windows, macOS or Linux agent host with a supported OS vault")
    return Keyring()


def save(path, info):
    info = validate(info)
    payload = json.dumps(info)
    if os.name == "nt":
        record = {"dpapi": base64.b64encode(dpapi(payload.encode(), True)).decode()}
    else:
        # A stable per-path key replaces the former session in the vault on re-pair.
        ref = str(uuid.uuid5(uuid.NAMESPACE_URL, str(path.resolve())))
        vault().set_password("Dual2 Android Council", ref, payload)
        record = {"vault": ref}
    path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    with tempfile.NamedTemporaryFile("w", encoding="utf-8", dir=path.parent, delete=False) as f:
        json.dump(record, f)
    try:
        os.replace(f.name, path)
    finally:
        Path(f.name).unlink(missing_ok=True)


def load(path):
    record = json.loads(path.read_text(encoding="utf-8-sig"))
    if "dpapi" in record and os.name == "nt":
        return validate(json.loads(dpapi(base64.b64decode(record["dpapi"], validate=True), False)))
    if "vault" in record and os.name != "nt":
        value = vault().get_password("Dual2 Android Council", record["vault"])
        if value:
            return validate(json.loads(value))
    raise ValueError("Pair again with v0.2 pair.py to protect this session in your OS credential store")
