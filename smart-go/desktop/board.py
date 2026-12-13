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


def select_device(output, selected, *, guided=False):
    devices = [line.split() for line in output.splitlines()[1:] if line.strip()]
    if not devices:
        raise SystemExit("No board detected. Check the USB data cable or authorized LAN connection. / 未发现棋盘，请检查数据线或已授权的局域网连接。")
    for index, row in enumerate(devices, 1):
        print(index, " ".join(row))
    if guided and len(devices) > 1 and not selected:
        choice = input("IZIS board number / 选择棋盘编号 (Enter = cancel): ").strip()
        if choice not in {str(n) for n in range(1, len(devices) + 1)}:
            raise SystemExit("Cancelled.")
        selected = devices[int(choice) - 1][0]
    if len(devices) > 1 and not selected:
        raise SystemExit("Several devices. Repeat with --serial SERIAL for your IZIS.")
    row = next((r for r in devices if not selected or r[0] == selected), None)
    if not row or len(row) < 2 or row[1] != "device":
        raise SystemExit("Device missing, unauthorized or offline. Unlock IZIS and check authorization. / 请解锁棋盘并检查授权。")
    return row[0]


def verify(path, *, existing=False):
    digest = hashlib.sha256(path.read_bytes()).hexdigest() if path.is_file() else None
    if not existing and digest != DIGEST:
        raise SystemExit(f"Select the original signed {APK} from this release. File missing or SHA-256 mismatch.")
    # Exact file pin includes the signing block. Check Android's signature scheme too when SDK tools exist.
    signer = shutil.which("apksigner")
    if signer:
        result = subprocess.check_output([signer, "verify", "--print-certs", str(path.resolve())], stdin=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
        if f"signer #1 certificate sha-256 digest: {SIGNER}" not in result.lower().splitlines():
            raise SystemExit("Different signing certificate. Installation cancelled.")
    # Earlier updater pins for 0.9.2 with this certificate.
    elif existing and digest not in {
        DIGEST,
        "533e47cd4302b664be9e7d073acd341683c829a986e0faf0af15602f961c5ed8",
        "6e87150e30211ef6d15b9320891790677fd13354d0c57a4dc1ed46191b8a9365",
    }:
        raise SystemExit("Unknown installed build. Keep the existing app. Check its certificate with Android SDK apksigner.")


def check_installed(target, *, existing=False):
    paths = adb(*target, "shell", "pm", "path", PACKAGE).splitlines()
    if not paths or not paths[0].startswith("package:/"):
        raise SystemExit("Cannot read the installed APK. Keep the existing app and check the connection.")
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "installed.apk"
        adb(*target, "pull", paths[0].removeprefix("package:"), str(path))
        verify(path, existing=existing)


def install(apk, serial, *, guided=False):
    target = ("-s", serial)
    model = adb(*target, "shell", "getprop", "ro.product.model")
    print("Target / 目标设备:", model, serial, "→ IZIS Open Go", VERSION)
    if guided and (model.lower() != "uniwin m339" or not adb(
        *target, "shell", "pm", "path", "com.example.lxf.laucher2"
    ).startswith("package:/")):
        raise SystemExit("Expected an IZIS UniWin M339 with the original launcher. No changes made.")
    if int(adb(*target, "shell", "getprop", "ro.build.version.sdk")) < 25:
        raise SystemExit("Requires Android API 25 or later.")
    if guided and f"package:{PACKAGE}" in adb(*target, "shell", "pm", "list", "packages", PACKAGE).splitlines():
        print("Checking the existing app signature / 正在核对已安装版本的签名")
        check_installed(target, existing=True)
    print("Save and exit all board games. Keep the original launcher. / 请先保存并退出棋局，保留原厂启动器。")
    if input("Type INSTALL to install or update / 输入 INSTALL 确认安装或更新: ") != "INSTALL":
        raise SystemExit("Cancelled.")
    if guided:
        verify(apk)
    print("Installing IZIS Open Go. Keep the device connected while Android prepares the app.", flush=True)
    try:
        result = adb(*target, "install", "--no-streaming", "-r", str(apk.resolve()), timeout=900)
    except subprocess.TimeoutExpired:
        raise SystemExit("Android may still be installing IZIS Open Go. Wait until the device responds, then rerun this updater. Keep the existing app and data.")
    if "Success" not in result.splitlines():
        raise SystemExit(result)
    package = adb(*target, "shell", "dumpsys", "package", PACKAGE)
    if f"versionName={VERSION}" not in package.split():
        raise SystemExit("Could not verify the installed version.")
    check_installed(target)
    print("Verified IZIS Open Go", VERSION, "on", serial)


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
    install(args.apk, serial)


if __name__ == "__main__":
    try:
        main()
    except (EOFError, OSError, ValueError, subprocess.SubprocessError) as error:
        raise SystemExit(f"ADB check failed: {error}. Keep existing data. Check authorization and the signing identity.")
