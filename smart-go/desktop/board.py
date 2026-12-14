"""Install only the verified IZIS Open Go release. Never remove another application."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

PACKAGE = "cn.izis.local.smartgo.dev"
VERSION = "1.0.0-rc.4"
APK = f"IZIS-Open-Go-{VERSION}.apk"
DIGEST = "f0184bd2df34f482a44ac2b4fa671ce7cc87f918c200d9c765d37e3a0c86493f"
SIGNER = "1a2c5f823824910281ad060af8e16fb8fe07104b229e28d8416529d01eb3f7ca"


def load_language():
    path = Path(".izis-language")
    if path.is_file():
        os.environ.setdefault("IZIS_LANGUAGE", path.read_text(encoding="utf-8").strip())


def tr(en, zh):
    return zh if os.getenv("IZIS_LANGUAGE") == "2" else en


def adb(*args, timeout=240):
    return subprocess.check_output([os.environ.get("IZIS_ADB", "adb"), *args], stdin=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True, errors="replace", timeout=timeout).strip()


def select_device(output, selected, *, guided=False):
    devices = [line.split() for line in output.splitlines()[1:] if line.strip()]
    if not devices:
        raise SystemExit(tr("We couldn’t find your IZIS board. Switch it on and connect it to the same Wi-Fi.", "没有找到棋盘。请开机，让棋盘和电脑连上同一个无线网络。"))
    for index, row in enumerate(devices, 1):
        if len(devices) > 1:
            print(index, row[0], next((x[6:] for x in row if x.startswith("model:")), ""))
    if guided and len(devices) > 1 and not selected:
        choice = input(tr("Which number is your board? ", "请选择棋盘编号：")).strip()
        if choice not in {str(n) for n in range(1, len(devices) + 1)}:
            raise SystemExit(tr("Cancelled.", "已取消。"))
        selected = devices[int(choice) - 1][0]
    if len(devices) > 1 and not selected:
        raise SystemExit("Several devices. Repeat with --serial SERIAL for your IZIS.")
    row = next((r for r in devices if not selected or r[0] == selected), None)
    if not row or len(row) < 2 or row[1] != "device":
        if row and "unauthorized" in row:
            raise SystemExit(tr("Unlock your board. Approve only this computer if Android asks, then retry.", "请解锁棋盘。如果弹出授权提示，请只允许自己的电脑，然后重试。"))
        raise SystemExit(tr("Board offline or unreachable. Check Wi-Fi and the board address.", "棋盘离线或无法连接。请检查无线网络和棋盘地址。"))
    return row[0]


def verify(path, *, existing=False):
    digest = hashlib.sha256(path.read_bytes()).hexdigest() if path.is_file() else None
    if not existing and digest != DIGEST:
        raise SystemExit(tr(f"Missing or changed {APK} (SHA-256). Extract the complete Setup ZIP again.", "安装包缺失或已被修改，请重新解压完整安装包。"))
    if existing and digest in {
        "259f90df63ee67b9ba8e1b9ef2398377ac07e6d618cfd3a8d6bbae00072bdb13",
        "3254e28f625484937737fd99221c6730b9ea2cd5565f34311225bc758da95b75",
        "90090ed9f56b38a51213cc6d98a4039b8f9bf1cbf8123849d348105bdca564e0",
        "533e47cd4302b664be9e7d073acd341683c829a986e0faf0af15602f961c5ed8",
        "6e87150e30211ef6d15b9320891790677fd13354d0c57a4dc1ed46191b8a9365",
    }:
        raise SystemExit(tr(
            "Earlier test build detected. RC4 starts a new signing identity. Android cannot update this copy in place. "
            "Nothing was removed. Before any manual uninstall, export and verify your SGFs, back up Companion runtime "
            "and read the one-time migration steps in QUICKSTART.md. Uninstalling erases board data. Pair again and re-enter provider credentials.",
            "检测到旧测试版。RC4 启用新签名，安卓无法覆盖安装。未移除原应用。手动卸载前请导出并核对 SGF，备份电脑端 runtime，"
            "并阅读 INSTALL.zh-CN.md 的一次性迁移说明。卸载会清除棋盘应用数据，之后需重新配对并填写在线服务凭据。"))
    # Exact file pin includes the signing block. Check Android's signature scheme too when SDK tools exist.
    signer = shutil.which("apksigner")
    if signer:
        try:
            result = subprocess.check_output([signer, "verify", "--print-certs", str(path.resolve())], stdin=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
        except subprocess.CalledProcessError as error:
            raise SystemExit(tr("Could not verify the app signature. Keep the existing app and check the download.",
                                "无法核实应用签名。请保留原应用，检查下载文件。")) from error
        if f"signer #1 certificate sha-256 digest: {SIGNER}" not in result.lower().splitlines():
            raise SystemExit(tr("Different signing certificate. Installation cancelled.", "签名不符。安装已取消，请保留原应用。"))
    elif existing and digest != DIGEST:
        raise SystemExit(tr("Unknown installed build. Keep the existing app. Check its certificate with Android SDK apksigner.", "无法验证原应用的签名。请保留原应用，使用 Android SDK 的 apksigner 核对签名。"))


def check_installed(target, *, existing=False):
    paths = adb(*target, "shell", "pm", "path", PACKAGE).splitlines()
    if not paths or not paths[0].startswith("package:/"):
        raise SystemExit(tr("Cannot read the installed APK. Keep the existing app and check the connection.", "无法读取已安装的应用。请保留原应用并检查连接。"))
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "installed.apk"
        adb(*target, "pull", paths[0].removeprefix("package:"), str(path))
        verify(path, existing=existing)
        return hashlib.sha256(path.read_bytes()).hexdigest() == DIGEST


def install(apk, serial, *, guided=False):
    from progress import activity
    target = ("-s", serial)
    model = adb(*target, "shell", "getprop", "ro.product.model")
    print(tr("Your board", "目标棋盘"), model, serial.removesuffix(":5555"), "→ IZIS Open Go", VERSION)
    if guided and (model.lower() != "uniwin m339" or not adb(
        *target, "shell", "pm", "path", "com.example.lxf.laucher2"
    ).startswith("package:/")):
        raise SystemExit(tr("Expected an IZIS UniWin M339 with the original launcher. No changes made.", "未找到带原厂启动器的 UniWin M339。没有进行更改。"))
    if int(adb(*target, "shell", "getprop", "ro.build.version.sdk")) < 25:
        raise SystemExit(tr("Requires Android API 25 or later.", "需要安卓 7.1 或更新版本。"))
    if f"package:{PACKAGE}" in adb(*target, "shell", "pm", "list", "packages", PACKAGE).splitlines():
        print(tr("Checking the installed app…", "正在检查棋盘上的应用…"))
        if check_installed(target, existing=True):
            if f"versionName={VERSION}" not in adb(*target, "shell", "dumpsys", "package", PACKAGE).split():
                raise SystemExit(tr("Unexpected board version. Keep the existing app.", "棋盘版本异常。请保留原应用。"))
            print(tr("The board app is already up to date.", "棋盘应用已是本版本。"))
            return
    print(tr("Save and close any games first. Your games and settings will be kept.",
             "请先保存并退出棋局。已有棋谱和设置会保留。"))
    if input(tr("Install on this board? [y/N] ", "在这台棋盘上安装？[是/否] ")).strip().lower() not in ("install", "yes", "y", "是"):
        raise SystemExit(tr("Cancelled.", "已取消。"))
    verify(apk)
    print(tr("Installing IZIS Open Go. Keep your board connected.", "正在安装 IZIS Open Go，请保持连接。"), flush=True)
    try:
        with activity(tr("Android installation", "安装安卓应用")):
            result = adb(*target, "install", "--no-streaming", "-r", str(apk.resolve()), timeout=900)
    except subprocess.TimeoutExpired:
        raise SystemExit(tr("Android may still be installing IZIS Open Go. Wait until the device responds, then rerun this updater. Keep the existing app and data.", "棋盘可能仍在安装应用，请等棋盘恢复响应后重试，保留原应用和数据。"))
    except subprocess.CalledProcessError as error:
        raise SystemExit(tr("Android refused installation. Keep your app and data. Check free space and the signing identity.",
                            "安卓拒绝安装。请保留应用和数据，检查剩余空间和签名。")) from error
    if "Success" not in result.splitlines():
        raise SystemExit(tr("Installation not confirmed. Keep the existing app and check the board.",
                            "无法确认安装成功，请保留原应用并查看棋盘提示。")) from ValueError(result)
    package = adb(*target, "shell", "dumpsys", "package", PACKAGE)
    if f"versionName={VERSION}" not in package.split():
        raise SystemExit(tr("Could not verify the installed version.", "无法核实已安装的版本。"))
    with activity(tr("Verifying installed APK", "核对已安装的 APK")):
        check_installed(target)
    print(tr("Verified IZIS Open Go", "已验证 IZIS Open Go"), VERSION)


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
