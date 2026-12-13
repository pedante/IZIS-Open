"""Install only the verified IZIS Open Go release. Never remove another application."""
import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import tempfile

PACKAGE = "cn.izis.local.smartgo.dev"
VERSION = "1.0.0-rc.1"
APK = f"IZIS-Open-Go-{VERSION}.apk"
DIGEST = "90090ed9f56b38a51213cc6d98a4039b8f9bf1cbf8123849d348105bdca564e0"
SIGNER = "c204fc4827a15145ec1434901b163c35949c57e6982055e776691946cccb61bc"


def adb(*args, timeout=240):
    return subprocess.check_output(["adb", *args], stdin=subprocess.DEVNULL, text=True, errors="replace", timeout=timeout).strip()


def select_device(output, selected):
    devices = [line.split() for line in output.splitlines()[1:] if line.strip()]
    if not devices:
        raise SystemExit("No device. Connect IZIS, enable ADB and accept the authorization prompt.")
    for row in devices:
        print(" ".join(row))
    if len(devices) > 1 and not selected:
        raise SystemExit("Several devices. Repeat with --serial SERIAL for your IZIS.")
    row = next((r for r in devices if not selected or r[0] == selected), None)
    if not row or row[1] != "device":
        raise SystemExit("Device missing, unauthorized or offline. Unlock IZIS, authorize this computer and reconnect.")
    return row[0]


def verify(path):
    if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != DIGEST:
        raise SystemExit(f"Select the original signed {APK} from this release. File missing or SHA-256 mismatch.")
    # Exact file pin includes the signing block. Check Android's signature scheme too when SDK tools exist.
    signer = shutil.which("apksigner")
    if signer:
        result = subprocess.check_output([signer, "verify", "--print-certs", str(path.resolve())], stdin=subprocess.DEVNULL, text=True)
        if SIGNER not in result.lower():
            raise SystemExit("Different signing certificate. Installation cancelled.")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--serial")
    parser.add_argument("--apk", type=Path, default=Path(__file__).with_name(APK))
    parser.add_argument("--check", action="store_true", help="Verify APK only")
    args = parser.parse_args()
    verify(args.apk)
    print("Verified exact signed build", VERSION, "certificate SHA-256", SIGNER)
    if args.check:
        return
    if not shutil.which("adb"):
        raise SystemExit("Install Android Platform Tools and add adb to PATH. See QUICKSTART.md.")
    serial = select_device(adb("devices", "-l"), args.serial)
    target = ("-s", serial)
    print("Device", adb(*target, "shell", "getprop", "ro.product.model"))
    if int(adb(*target, "shell", "getprop", "ro.build.version.sdk")) < 25:
        raise SystemExit("Requires Android API 25 or later.")
    if input("Exit IZIS Open Go and stock board games first. Type INSTALL to install or update IZIS Open Go: ") != "INSTALL":
        raise SystemExit("Cancelled.")
    print("Installing IZIS Open Go. Keep the device connected while Android prepares the app.", flush=True)
    try:
        result = adb(*target, "install", "--no-streaming", "-r", str(args.apk.resolve()), timeout=900)
    except subprocess.TimeoutExpired:
        raise SystemExit("Android may still be installing IZIS Open Go. Wait until the device responds, then rerun this updater. Keep the existing app and data.")
    if "Success" not in result:
        raise SystemExit(result)
    package = adb(*target, "shell", "dumpsys", "package", PACKAGE)
    if f"versionName={VERSION}" not in package:
        raise SystemExit("Could not verify the installed version.")
    remote = adb(*target, "shell", "pm", "path", PACKAGE).splitlines()[0].removeprefix("package:")
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "installed.apk"
        adb(*target, "pull", remote, str(path))
        verify(path)
    print("Verified IZIS Open Go", VERSION, "on", serial, "Open IZIS Open Go and select New Game.")


if __name__ == "__main__":
    try:
        main()
    except (EOFError, OSError, ValueError, subprocess.SubprocessError) as error:
        raise SystemExit(f"ADB check failed: {error}. Keep existing data. Check authorization and the signing identity.")
