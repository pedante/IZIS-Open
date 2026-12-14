"""Player-facing setup, shared by both launchers. Standard library only."""
import hashlib
import http.client
import ipaddress
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

import board
from board import tr
import manage
import providers
from progress import activity, download

ERRORS = (OSError, ValueError, subprocess.SubprocessError, SystemExit, zipfile.BadZipFile, http.client.HTTPException)
LANGUAGE = Path(".izis-language")
ADDRESS = Path(".izis-board")
LOG = Path(".izis-setup.log")
# Stable archives checked against Google's repository2-3.xml, channel 0.
TOOLS = {
    "win": "89d108360a3bf2924d3bea837239edaccc22fd6ff5befd3787c4348a9fe4f09d",
    "linux": "214548146cadb2ca3508143d8a1d4be4c59de5bb837253e3ede89ed74cf450d1",
}


def yes(question):
    return input(question + tr(" [y/N] ", " [是/否] ")).strip().lower() in ("y", "yes", "是", "1")


def language():
    old = LANGUAGE.read_text().strip() if LANGUAGE.exists() else ""
    if old not in ("1", "2"):
        old = ""
    choice = ""
    while choice not in ("1", "2"):
        choice = input("1. English    2. 简体中文 " + (f"[{old}] " if old else "") + "> ").strip() or old
    LANGUAGE.write_text(choice)
    os.environ["IZIS_LANGUAGE"] = choice


def script(name, *args):
    sys.stdout.flush()
    command = ["cmd.exe", "/d", "/c", name + ".bat"] if manage.WIN else ["bash", name + ".sh"]
    with LOG.open("a", encoding="utf-8") as log:
        output = {} if name == "run" else dict(stderr=log, env=dict(os.environ, PYTHONUTF8="1"))
        if subprocess.run([*command, *args], **output).returncode:
            raise SystemExit(tr("Close Companion, check your internet connection and retry. Details in .izis-setup.log.",
                                "请关闭电脑端，检查网络后重试。详情见 .izis-setup.log。"))


def desktop(repair):
    print(tr("Checking computer requirements…", "正在检查电脑配置…"))
    if sys.maxsize <= 2**32 or platform.machine().lower() not in ("amd64", "x86_64") or sys.platform not in ("win32", "linux"):
        raise SystemExit(tr("Use Windows or Linux x64.", "请使用 64 位 Windows 或 Linux。"))
    if manage.WIN:
        git = Path(os.environ["LOCALAPPDATA"]) / "Programs/Git/cmd"
        if not shutil.which("git") and not (git / "git.exe").exists() and shutil.which("winget") and yes(tr(
                "Install Git for your account using Windows Package Manager?", "通过 Windows 程序包管理器为当前用户安装 Git？")):
            subprocess.run(["winget", "install", "--id", "Git.Git", "-e", "--source", "winget", "--scope", "user"])
        if (git / "git.exe").exists():
            os.environ["PATH"] += os.pathsep + str(git)
    else:
        for path in (Path("run.sh"), Path("uninstall.sh")):
            path.chmod(path.stat().st_mode | 0o100)
        if not (shutil.which("flock") and (shutil.which("python3.13") or shutil.which("uv") or Path(".venv/bin/python").exists())):
            raise SystemExit(tr("Install util-linux and Python 3.13 with venv and Tk, or uv, through your software manager.",
                                "请用软件管理器安装 util-linux 和带 venv、Tk 的 Python 3.13，或安装 uv。"))
    try:
        manage.tools()
    except SystemExit as error:
        print(tr("Missing", "缺少组件"), str(error).split()[1].rstrip("."))
        raise SystemExit(tr("Install Git with OpenSSL and curl from gitforwindows.org or your software manager.",
                            "请从 gitforwindows.org 或系统软件管理器安装 Git、OpenSSL 和 curl。"))
    print(tr("Requirements met. Preparing Python tools…", "电脑配置符合要求，正在准备 Python 工具…"))
    python = Path(".venv/Scripts/python.exe" if manage.WIN else ".venv/bin/python")
    if not repair and python.exists() and manage.ENGINE.exists() and manage.MODEL.exists() and (manage.profile() / "config.json").exists():
        print(tr("Reusing Companion. Checking existing installation…", "沿用电脑端，正在检查已有安装…"))
        try:
            script("install", "--check")
            return
        except SystemExit:
            print(tr("The check failed. Trying repair…", "检查未通过，正在尝试修复…"))
    print(tr("Installing Companion and testing KataGo. Stay online. This may take a few minutes.",
             "正在安装电脑端并试运行 KataGo，可能需要几分钟，请保持联网。"), flush=True)
    script("install")
    if subprocess.run([str(python), "-c", "import tkinter"], stderr=subprocess.DEVNULL).returncode:
        raise SystemExit(tr("Install Tk for Python 3.13 to show connection requests.", "请安装 Python 3.13 的 Tk 组件以显示连接请求。"))


def download_tools(folder):
    system = "win" if manage.WIN else "linux"
    url = f"https://dl.google.com/android/repository/platform-tools_r37.0.3-{system}.zip"
    folder.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    with tempfile.TemporaryDirectory(dir=folder.parent) as tmp:
        archive = Path(tmp) / "tools.zip"
        print(tr("Downloading Android tools…", "正在下载安卓工具…"))
        download(url, archive, 12_000_000)
        if hashlib.sha256(archive.read_bytes()).hexdigest() != TOOLS[system]:
            raise SystemExit(tr("Incomplete or changed download. Nothing installed. Retry.", "下载不完整或校验失败，未安装。请重试。"))
        with zipfile.ZipFile(archive) as package:
            package.extractall(tmp)
        source = Path(tmp) / "platform-tools"
        if not manage.WIN:
            (source / "adb").chmod(0o700)
        source.rename(folder)


def find_adb():
    folder = Path(".izis-tools/37.0.3")
    paths = [folder, Path("platform-tools")]
    paths += [Path(os.environ[key]) / "platform-tools" for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT") if os.getenv(key)]
    if manage.WIN:
        paths.append(Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk/platform-tools")
    else:
        paths.append(Path.home() / "Android/Sdk/platform-tools")

    def works(path):
        if path:
            try:
                if "Android Debug Bridge" in subprocess.check_output([path, "version"], timeout=10, stderr=subprocess.PIPE, text=True):
                    os.environ["IZIS_ADB"] = path
                    return True
            except ERRORS:
                pass
        return False

    if works(shutil.which("adb")) or any(works(shutil.which("adb", path=str(p.resolve()))) for p in paths):
        return True
    print(tr("We need a small Android tool to install the app on your board.",
             "在棋盘上安装应用需要一个安卓小工具。"))
    print(tr("Google SDK terms", "Google SDK 使用条款"), "https://developer.android.com/studio/terms")
    if not yes(tr("Accept the terms and download from Google into this folder?", "同意条款并从 Google 下载到本目录？")):
        return False
    if not folder.exists():
        try:
            download_tools(folder)
        except (OSError, http.client.HTTPException, zipfile.BadZipFile) as exc:
            raise SystemExit(tr("Android download interrupted. Check internet access and disk space, then retry.",
                                "安卓工具下载中断。请检查网络和磁盘空间后重试。")) from exc
    if not works(shutil.which("adb", path=str(folder.resolve()))):
        raise SystemExit(tr("The Android tool won’t run. Check .izis-tools and your system permissions.",
                            "安卓工具无法运行。请检查 .izis-tools 目录及权限。"))
    return True


def network_target(value):
    host, sep, port = value.strip().replace("：", ":").partition(":")
    host, port = host.strip(), port.strip()
    if not sep:
        port = "5555"
    address = ipaddress.IPv4Address(host)
    if not any(address in ipaddress.ip_network(block) for block in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")):
        raise ValueError()
    if not port.isascii() or not port.isdecimal() or not 1 <= int(port) <= 65535:
        raise ValueError()
    return f"{address}:{int(port)}"


def prompt_address():
    while True:
        value = input(tr("Board IP (e.g. 192.168.0.37:5555, Enter to detect) ",
                         "棋盘 IP（如 192.168.0.37:5555，回车自动检测）")).strip()
        try:
            return network_target(value) if value else ""
        except ValueError:
            print(tr("Use a private IPv4 address (10.x, 172.16–31.x or 192.168.x) and optional port 1–65535. Default 5555.",
                     "请输入内网 IPv4 地址（10.x、172.16–31.x 或 192.168.x）。端口范围 1–65535，默认 5555。"))


def board_step():
    print(tr("Install the board app once. After that, connect to the computer inside the app to play.",
             "先在棋盘上安装应用。以后下棋时直接在应用里连接电脑。"))
    apk = Path(board.APK)
    selected = ADDRESS.read_text().strip() if ADDRESS.exists() else ""
    while True:
        try:
            board.verify(apk)
            if not find_adb():
                return
            devices = board.adb("devices", "-l")
            if selected:
                try:
                    selected = network_target(selected)
                except ValueError:
                    selected = prompt_address()
            if selected and not any(line.split()[:2] == [selected, "device"] for line in devices.splitlines()):
                with activity(tr("Connecting to board", "连接棋盘")):
                    board.adb("connect", selected, timeout=20)
                devices = board.adb("devices", "-l")
            serial = board.select_device(devices, selected or None, guided=True)
            board.install(apk, serial, guided=True)
            if ":" in serial:
                ADDRESS.write_text(network_target(serial))
            print(tr("Board ready. Open IZIS Open Go.", "棋盘已就绪。请打开 IZIS Open Go。"))
            return
        except ERRORS as error:
            report(error, tr("Check your connection and keep the existing board app.", "请检查连接，保留棋盘上的原应用。"))
        print(tr("1. Retry    2. Help or change board address    3. Finish later",
                 "1. 重试    2. 连接帮助或更改棋盘地址    3. 稍后安装"))
        choice = input("> ").strip()
        if choice == "2":
            print(tr("On your board, open Android Settings → Wi-Fi and tap the connected network. Look for IP address.\n"
                     "Use only your own trusted Wi-Fi. Network installation must already be available on the board.\n"
                     "If asked, unlock the board and approve only this computer.",
                     "在棋盘的安卓设置中打开 WLAN，点已连接的网络，查看 IP 地址。\n"
                     "请只使用可信的家庭网络。棋盘需已支持网络安装。若弹出提示，请解锁棋盘，只允许本机。"))
            selected = prompt_address()
        elif choice != "1":
            return


def report(error, hint):
    with LOG.open("a", encoding="utf-8") as log:
        print(repr(error), repr(error.__cause__), getattr(error, "stderr", ""), file=log)
    print(error if isinstance(error, SystemExit) else hint)


def startup():
    print(tr("Companion waits for your board and starts KataGo when needed.", "电脑端会等待棋盘连接，需要时自动启动 KataGo。"))
    enable = yes(tr("Automatically start IZIS Open Companion when you sign in to your computer?", "登录电脑时自动启动 IZIS Open 电脑端吗？"))
    try:
        manage.startup(remove=not enable)
        print(tr("Automatic startup enabled.", "已开启自动启动。") if enable else tr("Automatic startup off.", "已关闭自动启动。"))
    except SystemExit as error:
        raise SystemExit(tr("A different startup entry already exists. Check your computer’s startup settings.",
                            "已有其他自动启动项，请检查电脑的启动设置。")) from error


def main():
    os.chdir(manage.ROOT)
    os.umask(0o077)
    language()
    print(tr("\nIZIS Open\n1. Install IZIS Open\n2. Update IZIS Open\n3. Repair or change settings\n4. Uninstall\n5. Exit",
             "\nIZIS Open\n1. 安装 IZIS Open\n2. 更新 IZIS Open\n3. 修复或更改设置\n4. 卸载\n5. 退出"))
    choice = input("> ").strip()
    if choice == "4":
        if yes(tr("Close Companion. Remove its private environment and automatic startup? Keep games, settings and the board app.",
                  "请关闭电脑端。移除电脑端运行环境和自动启动项？保留棋谱、设置和棋盘应用。")):
            script("uninstall")
            print(tr("Uninstall finished. Games and settings kept.", "卸载完成，已保留棋谱和设置。"))
        return 0
    if choice == "3":
        repair = input(tr("1. Repair Companion    2. Install or update board app    3. Automatic startup    4. Online AI    Enter to exit\n> ",
                          "1. 修复电脑端    2. 安装或更新棋盘应用    3. 自动启动    4. 在线 AI    回车退出\n> ")).strip()
        if repair == "4":
            providers.offer(yes, network_target)
            return 0
        if repair == "3":
            startup()
            return 0
        if repair == "2":
            board_step()
            return 0
        if repair != "1":
            return 0
    elif choice not in ("1", "2"):
        return 0
    if choice == "2":
        print(tr("Extract the new Setup ZIP over your original folder first. Back up runtime and custom profiles.",
                 "请先备份 runtime 和自定义配置，再把新版完整安装包解压到原目录。"))
    if not yes(tr("Close Companion. Check this computer, install missing parts and test KataGo? You can skip the board later.",
                  "请关闭电脑端。检查本机、安装所需组件并测试 KataGo？之后可以跳过棋盘安装。")):
        return 0
    while True:
        try:
            desktop(choice == "3")
            break
        except ERRORS as error:
            report(error, tr("Check the installation folder and internet connection.", "请检查安装目录和网络连接。"))
            if not yes(tr("Retry?", "重试？")):
                return 1
    print(tr("Computer ready. KataGo played a move.", "电脑端已就绪，KataGo 已通过试下测试。"))
    try:
        startup()
    except ERRORS as error:
        report(error, tr("Check startup settings.", "请检查自动启动设置。"))
    if choice != "3" and Path(board.APK).exists() and yes(tr("Check or install the board app now?", "现在检查或安装棋盘应用？")):
        board_step()
    elif choice != "3" and not Path(board.APK).exists():
        print(tr("For the board app, use the complete Setup ZIP.", "安装棋盘应用请使用完整安装包。"))
    print(tr("Computer setup complete. For board setup later choose 3 → 2.", "电脑安装完成。稍后安装棋盘应用请选择 3 → 2。"))
    if choice == "1":
        providers.offer(yes, network_target)
    print(tr("To start later, open", "以后启动请打开"), "run.bat" if manage.WIN else "./run.sh")
    if yes(tr("Start Companion now?", "现在启动电脑端？")):
        print(tr("On the board open Connections → Find my computer. Compare both numbers before approving.",
                 "在棋盘上打开 Connections，选择 Find my computer。请确认两边数字一致后再同意。"), flush=True)
        script("run")
    return 0


if __name__ == "__main__":
    try:
        result = main()
    except (KeyboardInterrupt, EOFError):
        sys.exit(tr("Interrupted. Let the board finish before retrying.", "操作中断，请等棋盘处理完毕后再重试。"))
    except ERRORS as error:
        report(error, tr("Extract the Setup ZIP into a private writable folder.", "请解压到自己的可写目录。"))
        sys.exit(1)
    sys.exit(result)
