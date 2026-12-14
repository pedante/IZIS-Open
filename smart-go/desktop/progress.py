"""Console progress shared by setup and the private Python environment."""
from contextlib import contextmanager
import itertools
import sys
import threading
import time
import urllib.request

from board import tr


def status(message):
    print(message, flush=True)


@contextmanager
def activity(task):
    stop = threading.Event()

    def animate():
        for symbol in itertools.cycle("|/-\\"):
            if stop.wait(.2):
                break
            print(f"\r{symbol} {task}", end="", flush=True)

    status(task)
    thread = None
    if sys.stdout.isatty():
        thread = threading.Thread(target=animate)
        thread.start()
    try:
        yield
    finally:
        if thread:
            stop.set()
            thread.join()
            print("\r" + " " * (2 * len(task) + 2) + "\r", end="", flush=True)
    status(tr("Done · ", "完成 · ") + task)


class HttpsOnly(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not newurl.lower().startswith("https://"):
            raise ValueError("HTTPS required")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def download(url, target, limit):
    with urllib.request.build_opener(HttpsOnly).open(url, timeout=60) as response, target.open("wb") as out:
        total = int(response.headers.get("Content-Length", 0))
        last = 0
        while chunk := response.read(128 * 1024):
            if out.tell() + len(chunk) > limit:
                raise ValueError("Download exceeds size limit")
            out.write(chunk)
            size = out.tell()
            if time.monotonic() - last >= 1 or size == total:
                detail = f"{size / 1048576:.1f} MiB"
                if total:
                    detail += f" / {total / 1048576:.1f} MiB ({size * 100 // total}%)"
                status(detail)
                last = time.monotonic()
        if total and out.tell() != total:
            raise OSError("Incomplete download")
        if not total:
            status(f"{out.tell():,} B")
