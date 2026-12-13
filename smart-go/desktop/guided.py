"""Player-facing setup. Use only the standard library until install finishes."""
import ipaddress
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import webbrowser

import board
import manage

MENU = """
IZIS Open
1. Complete installation (recommended) / 完整安装（推荐）
2. Desktop companion only / 只安装电脑端
3. IZIS board application only / 只安装棋盘端
4. Update existing installation / 更新已有安装
5. Exit / 退出"""
TOOLS_URL = "https://developer.android.com/tools/releases/platform-tools"
ERRORS = (OSError, ValueError, subprocess.SubprocessError, SystemExit)


def yes(question):
    return input(question + " [y/N] ").strip().lower() in ("y", "yes", "是")


def script(name):
    command = ["cmd.exe", "/d", "/c", name + ".bat"] if manage.WIN else ["bash", name + ".sh"]
    if subprocess.run(command).returncode:
        raise SystemExit("Check the message above and QUICKSTART.md. / 请查看上方提示和安装指南。")


def desktop():
    if sys.maxsize <= 2**32 or platform.machine().lower() not in ("amd64", "x86_64") or sys.platform not in ("win32", "linux"):
        raise SystemExit("Use Windows or Linux x64. / 请使用 64 位 Windows 或 Linux。")
    if not os.access(".", os.W_OK):
        raise SystemExit("Extract the ZIP to a writable private folder. / 请解压到自己的可写目录。")
    try:
        manage.tools()
    except SystemExit as error:
        print(error)
        if manage.WIN:
            print("Install Git for Windows with OpenSSL and check curl. / 请安装带 OpenSSL 的 Git 并检查 curl。")
            if yes("Open https://gitforwindows.org/ ? / 打开下载页？"):
                webbrowser.open("https://gitforwindows.org/")
            raise SystemExit("Reopen this installer after setup. / 安装后重新打开本程序。")
        raise SystemExit("In Software, install Git, OpenSSL and curl. / 请用软件管理器安装 Git、OpenSSL 和 curl。")
    if not manage.WIN:
        if not shutil.which("flock"):
            raise SystemExit("Install util-linux (flock) from your software manager.")
        if not (Path(".venv/bin/python").exists() or shutil.which("python3.13") or shutil.which("uv")):
            raise SystemExit("Install Python 3.13 with venv or uv from your software manager.")
        if not (os.getenv("DISPLAY") or os.getenv("WAYLAND_DISPLAY")):
            print("Use a graphical desktop to start Companion. / 启动电脑端需要图形桌面。")
        for path in (Path("run.sh"), Path("uninstall.sh")):
            if not os.access(path, os.X_OK):
                path.chmod(path.stat().st_mode | 0o100)
    print("Installing KaTrain and testing KataGo. Stay online. / 正在安装 KaTrain 并试运行 KataGo，请保持联网。", flush=True)
    script("install")
    print("Computer ready. KataGo played a move. / 电脑端安装成功，KataGo 已通过试下测试。")
    if yes("Start Companion at login? / 登录电脑时自动启动？"):
        try:
            manage.startup()
        except ERRORS as error:
            print("Login startup unchanged / 登录启动设置未更改:", error)


def find_adb():
    if shutil.which("adb"):
        return
    folders = [Path("platform-tools")]
    for name in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.getenv(name):
            folders.append(Path(os.environ[name]) / "platform-tools")
    if not any(shutil.which("adb", path=str(folder.resolve())) for folder in folders):
        print("Google Platform-Tools: " + TOOLS_URL)
        print("Download for your system and extract platform-tools beside this installer.")
        print("下载对应系统的压缩包，把解压出的 platform-tools 文件夹放在安装程序旁。")
        if yes("Open Google's download page? / 打开谷歌官方下载页？"):
            webbrowser.open(TOOLS_URL)
            input("Press Enter after extracting / 解压后按回车 ")
    for folder in folders:
        if shutil.which("adb", path=str(folder.resolve())):
            os.environ["PATH"] += os.pathsep + str(folder.resolve())
            return
    raise SystemExit("Platform-Tools missing / 未找到 platform-tools。")


def network_target(value):
    host, _, port = value.partition(":")
    try:
        address = ipaddress.IPv4Address(host)
    except ipaddress.AddressValueError:
        raise ValueError("Check the board address, e.g. 192.168.1.20:5555 / 请检查棋盘地址和端口。") from None
    if not any(address in ipaddress.ip_network(block) for block in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")):
        raise ValueError("Use the board's private IPv4 address on your trusted LAN.")
    if not port.isdecimal() or not 1 <= int(port) <= 65535:
        raise ValueError("Enter the board address and port, e.g. 192.168.1.20:5555")
    return f"{address}:{int(port)}"


def board_step():
    apk = Path(board.APK)
    board.verify(apk)
    print("Signed APK verified / 已核对签名安装包:", apk)
    print("Connect by USB if supported. Unlock IZIS and approve only your computer on the board.")
    print("若棋盘支持 USB 调试，请连接数据线并解锁棋盘，只授权自己的电脑。")
    print("For an already authorized LAN connection, enter the board's IP:port. / 已授权的局域网连接可输入棋盘 IP:端口。")
    value = input("Enter = detect / 回车检测, S = later / 稍后安装: ").strip()
    if value.lower() == "s":
        raise SystemExit("Skipped / 已跳过")
    find_adb()
    selected = network_target(value) if value else None
    if selected:
        print(board.adb("connect", selected, timeout=20))
    serial = board.select_device(board.adb("devices", "-l"), selected, guided=True)
    board.install(apk, serial, guided=True)
    print("Board installation verified / 棋盘端安装并校验成功。")


def main():
    os.chdir(manage.ROOT)
    print(MENU)
    choice = input("> ").strip()
    while choice not in ("1", "2", "3", "4", "5"):
        choice = input("1–5 > ").strip()
    if choice == "5":
        return 0
    if choice == "4":
        print("Use the new ZIP in your existing folder. Close both apps and back up runtime and external profiles.")
        print("请将新版解压到原目录，退出两端应用，备份 runtime 和自定义配置目录。")
        if not yes("Ready to update? / 开始更新？"):
            return 0
    if choice != "3":
        try:
            desktop()
        except ERRORS as error:
            print("Computer setup stopped / 电脑端安装中止:", error)
            print("Keep your files. Fix the issue and rerun setup. / 请保留文件，排除问题后重新运行。")
            return 1
    if choice != "2":
        try:
            board_step()
        except ERRORS as error:
            print("Board installation incomplete / 棋盘端安装未确认:", error)
            print("Keep the app and data. Rerun option 3 later. / 不要卸载或清除数据，稍后可选 3 重试。")
            if choice == "3":
                return 1
    if choice != "3":
        start = "run.bat" if manage.WIN else "./run.sh"
        print("To start later / 下次启动:", start)
        if yes("Start Companion now? / 现在启动电脑端？"):
            print("Keep this window private. On the board choose New Game → Set up Local Computer → Find local computer.")
            print("Check the fingerprint here before entering the pairing key. Save and test the connection.")
            print("请勿分享此窗口。棋盘上按上述路径查找电脑，核对指纹后再输入配对密钥，保存并测试连接。", flush=True)
            try:
                script("run")
            except ERRORS as error:
                print("Companion stopped / 电脑端已停止:", error)
                return 1
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (KeyboardInterrupt, EOFError):
        sys.exit("Setup interrupted. Let Android finish before retrying. / 安装中断，请等棋盘处理完毕再重试。")
