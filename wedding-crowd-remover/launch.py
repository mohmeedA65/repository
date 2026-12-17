"""Smart desktop launcher for Wedding Crowd Remover AI Studio."""

from __future__ import annotations

import os
import shutil
import socket
import subprocess
import sys
import threading
import time
import urllib.request
import webbrowser
from pathlib import Path

HOST = "127.0.0.1"
DEFAULT_PORT = 7865


def find_free_port(start_port: int = DEFAULT_PORT) -> int:
    for port in range(start_port, start_port + 20):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            if s.connect_ex((HOST, port)) != 0:
                return port
    return start_port


def _find_browser_app_exe() -> str | None:
    """Locate Chrome or Edge on Windows to open the UI as a clean standalone desktop app window."""
    candidates = [
        os.path.expandvars(r"%ProgramFiles(x86)%\Microsoft\Edge\Application\msedge.exe"),
        os.path.expandvars(r"%ProgramFiles%\Microsoft\Edge\Application\msedge.exe"),
        os.path.expandvars(r"%ProgramFiles%\Google\Chrome\Application\chrome.exe"),
        os.path.expandvars(r"%ProgramFiles(x86)%\Google\Chrome\Application\chrome.exe"),
        os.path.expandvars(r"%LocalAppData%\Google\Chrome\Application\chrome.exe"),
    ]
    for path in candidates:
        if path and os.path.exists(path):
            return path
    return shutil.which("msedge") or shutil.which("chrome")


def open_studio_window(url: str) -> None:
    """Wait until local FastAPI server responds, then launch standalone desktop window."""
    for _ in range(60):
        try:
            with urllib.request.urlopen(f"{url}/api/system", timeout=1.0):
                break
        except Exception:
            time.sleep(0.25)

    exe = _find_browser_app_exe()
    if exe:
        try:
            subprocess.Popen(
                [exe, f"--app={url}", "--window-size=1440,900"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
            return
        except Exception:
            pass
    webbrowser.open(url)


def main() -> None:
    os.chdir(Path(__file__).resolve().parent)
    port = find_free_port()
    url = f"http://{HOST}:{port}"

    print("=" * 64)
    print("  Wedding Crowd Remover AI Studio")
    print(f"  Studio URL: {url}")
    print("  Keep this window open while using the program.")
    print("=" * 64)

    threading.Thread(target=open_studio_window, args=(url,), daemon=True).start()

    import uvicorn
    from app.server import app

    uvicorn.run(app, host=HOST, port=port, log_level="info")


if __name__ == "__main__":
    main()
