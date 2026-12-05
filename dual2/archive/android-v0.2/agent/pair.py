"""Pair a local AI client using the JSON copied from Dual² on Android."""
from credentials import validate, save
from getpass import getpass
from pathlib import Path
from urllib.parse import urlsplit
import argparse
import json
import os
import subprocess

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", help="ADB executable to create a USB port forward")
    parser.add_argument("--serial", help="ADB serial if several devices are connected")
    args = parser.parse_args()
    conf = validate(json.loads(getpass("Paste Copy connection JSON (hidden), then press Enter: ")))
    url = urlsplit(conf["endpoint"])
    if url.scheme != "http" or url.hostname != "127.0.0.1" or not url.port or url.path != "/v1" or not conf.get("token"):
        raise SystemExit("Expected a Dual² loopback connection.")
    if args.adb:
        adb = [args.adb] + (["-s",args.serial] if args.serial else [])
        subprocess.run([*adb,"forward","--no-rebind",f"tcp:{url.port}",f"tcp:{url.port}"],check=True)
    folder = Path.home()/".dual2"
    folder.mkdir(mode=0o700,exist_ok=True)
    path = folder/"android-connection.json"
    save(path, conf)
    print("Set DUAL2_CONNECTION in the AI client's environment to:")
    print(path)

if __name__ == "__main__":
    main()

