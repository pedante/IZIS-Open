"""Run from an extracted Setup directory with the matching instrumentation APK on a clean emulator."""
from contextlib import redirect_stdout
import hashlib
import io
import os
from pathlib import Path
import secrets
import ssl
import subprocess
import sys
import time
from unittest.mock import patch
from urllib.parse import urlsplit

sys.path.insert(0, str(Path.cwd()))
import manage
import providers

adb = [os.environ.get("IZIS_TEST_ADB", "adb"), "-s", os.environ["IZIS_TEST_ADB_SERIAL"]]
package = "cn.izis.local.smartgo.dev"


def transfer(provider, prefix):
    cert = (manage.profile() / "pairing/cert.pem").read_text()
    pin = hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert)).hexdigest()
    value = prefix + secrets.token_urlsafe(27)
    expected = hashlib.sha256(value.encode()).hexdigest()
    test = subprocess.Popen(adb + [
        "shell", "am", "instrument", "-w", "-e", "testComputer", pin, "-e", "testProvider", provider,
        "-e", "expectedHash", expected, "-e", "class", "cn.izis.izisbridge.InstallerTransferTest",
        package + ".test/androidx.test.runner.AndroidJUnitRunner",
    ], stdout=subprocess.PIPE, text=True)
    for _ in range(100):
        result = subprocess.run(adb + ["exec-out", "run-as", package, "cat", "cache/installer-test-session"],
                                text=True, capture_output=True)
        if result.stdout.startswith("https://127.0.0.1:") and len(result.stdout.splitlines()) == 2:
            break
        if test.poll() is not None:
            raise RuntimeError("The Android fixture did not start. Use a clean emulator without account data.")
        time.sleep(0.1)
    else:
        raise TimeoutError("No Android setup session")
    link, fingerprint = result.stdout.splitlines()
    port = urlsplit(link).port
    endpoint = f"tcp:{port}"
    subprocess.run(adb + ["forward", "--no-rebind", endpoint, endpoint], check=True)
    output = io.StringIO()

    def loopback(address):
        if address != f"127.0.0.1:{port}":
            raise ValueError("Unexpected emulator address")

    try:
        # Simulate paste and the operator comparing the board's displayed fingerprint.
        with patch.object(providers, "hidden", side_effect=[link, value]), redirect_stdout(output):
            saved = providers.configure(provider, lambda _: fingerprint in output.getvalue(), loopback)
        assert saved and value not in output.getvalue() and link not in output.getvalue()
        report, _ = test.communicate(timeout=10)
        assert test.returncode == 0 and "OK (1 test)" in report
    finally:
        subprocess.run(adb + ["forward", "--remove", endpoint], check=True)
    print("Verified", "Read19 key" if prefix == "kg_live_" else provider + " WSS", "using synthetic input, a pinned Android certificate and Keystore read-back")


if __name__ == "__main__":
    if subprocess.check_output(adb + ["shell", "getprop", "ro.kernel.qemu"], text=True).strip() != "1":
        raise RuntimeError("Use a disposable emulator")
    transfer("cloud", "kg_live_")
    transfer("cloud", "wss://read19.com/v1/katago/")
    transfer("kifubara", "wss://kifubara.app/ws/katago/")
