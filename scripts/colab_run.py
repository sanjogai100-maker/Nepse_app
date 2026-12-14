#!/usr/bin/env python3
"""
Google Colab / Linux runner for Anepse Web PWA + Go/SQLite Backend + Cloudflare Tunnel.
Usage inside Colab:
    !python3 scripts/colab_run.py
"""
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BACKEND_DIR = ROOT / "backend"
PORT = os.environ.get("PORT", "8787")


def run(cmd, **kw):
    return subprocess.run(cmd, check=True, **kw)


def ensure_go():
    if shutil.which("go"):
        return
    print("[Anepse] Installing Go 1.23.4...")
    url = "https://go.dev/dl/go1.23.4.linux-amd64.tar.gz"
    tgz = "/tmp/go.tar.gz"
    urllib.request.urlretrieve(url, tgz)
    run(["rm", "-rf", "/usr/local/go"])
    run(["tar", "-C", "/usr/local", "-xzf", tgz])
    os.environ["PATH"] = f"/usr/local/go/bin:{os.environ.get('PATH', '')}"


def ensure_cloudflared():
    if shutil.which("cloudflared"):
        return "cloudflared"
    dst = Path("/tmp/cloudflared")
    if not dst.exists():
        print("[Anepse] Downloading cloudflared...")
        url = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64"
        urllib.request.urlretrieve(url, str(dst))
        dst.chmod(0o755)
    return str(dst)


def wait_health():
    for _ in range(45):
        try:
            with urllib.request.urlopen(f"http://127.0.0.1:{PORT}/api/v1/health", timeout=2) as r:
                if r.status == 200:
                    return True
        except Exception:
            time.sleep(1)
    return False


def main():
    ensure_go()
    cf = ensure_cloudflared()

    env = os.environ.copy()
    env["PORT"] = PORT
    env["WEB_DIR"] = str(ROOT / "web")
    env["SEED_DIR"] = str(BACKEND_DIR / "seed")

    print(f"[Anepse] Starting Go backend on :{PORT}...")
    srv = subprocess.Popen(
        ["go", "run", "."],
        cwd=str(BACKEND_DIR),
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    if not wait_health():
        print("[Anepse] Backend failed to start. Output:")
        if srv.stdout:
            print(srv.stdout.read()[:2000])
        sys.exit(1)

    print(f"[Anepse] Backend healthy! Opening Cloudflare Tunnel to http://127.0.0.1:{PORT}...")
    tun = subprocess.Popen(
        [cf, "tunnel", "--no-autoupdate", "--url", f"http://127.0.0.1:{PORT}"],
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    try:
        for line in tun.stdout:
            m = re.search(r"https://[a-zA-Z0-9-]+\.trycloudflare\.com", line)
            if m:
                print(f"\n=== ANEPSE WEB LIVE AT: {m.group(0)} ===\n", flush=True)
            if "ERR" in line or "trycloudflare.com" in line:
                print(line.strip(), flush=True)
    except KeyboardInterrupt:
        print("\n[Anepse] Shutting down...")
    finally:
        tun.terminate()
        srv.terminate()


if __name__ == "__main__":
    main()
