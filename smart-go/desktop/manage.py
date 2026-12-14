"""Install and check the private IZIS Open Companion environment."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile
import time
import zipfile

from board import load_language, tr
from progress import activity, download, status

ROOT = Path(__file__).resolve().parent
WIN = os.name == "nt"
REV = "f4981cf905cece90085ce4e3967415d0c16d525f"
VENDOR = Path("vendor/katrain")
MODEL = VENDOR / "katrain/models/b10c384h6nbttflrs.bin.gz"
ENGINE = Path("runtime/katago") / ("windows/katago.exe" if WIN else "squashfs-root/AppRun")
PROFILE = Path(os.environ.get("IZIS_RUNTIME") or "runtime/local-9")
MARK = ".smart-go-managed"


def run(*args, **kwargs):
    if not kwargs.get("capture_output"):
        kwargs.setdefault("stdout", sys.stderr)
    return subprocess.run(args, check=True, **kwargs)


def mark(path):
    (path / MARK).write_text(str(ROOT), encoding="utf-8")


def profile():
    if "IZIS_RUNTIME" not in os.environ and not PROFILE.exists() and Path("runtime/session/config.json").exists():
        return Path("runtime/session")
    return PROFILE


def tools():
    if WIN and not shutil.which("openssl") and shutil.which("git"):
        openssl = Path(shutil.which("git")).resolve().parents[1] / "usr/bin"
        os.environ["PATH"] += os.pathsep + str(openssl)
    for name in ("git", "openssl", "curl"):
        if not shutil.which(name):
            raise SystemExit(f"Missing {name}. See QUICKSTART.md for installation.")


def download_engine():
    if ENGINE.is_file():
        status(tr("Reusing KataGo", "沿用已有的 KataGo"))
        return
    if ENGINE.parent.exists():
        raise SystemExit("Incomplete engine directory. Check runtime/katago before retrying.")
    system, digest = (
        ("windows", "074485cf150c38aa3bb14ac9f54f2952ffefbceb44673709bbb8a83650bf95d6") if WIN else
        ("linux", "993b642601e806037003d11e43775e7b4fc65281aed9b9469b7122f18fc16811"))
    url = f"https://github.com/lightvector/KataGo/releases/download/v1.18.1/katago-v1.18.1-eigen-{system}-x64.zip"
    status(tr("Downloading KataGo 1.18.1 CPU", "正在下载 KataGo 1.18.1 CPU"))
    ENGINE.parent.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=ENGINE.parent.parent) as tmp:
        folder = Path(tmp).resolve()
        archive = folder / "engine.zip"
        download(url, archive, 512 * 1024 * 1024)
        if hashlib.sha256(archive.read_bytes()).hexdigest() != digest:
            raise SystemExit("KataGo download failed checksum verification.")
        with zipfile.ZipFile(archive) as z:
            z.extractall(folder / "package")
        if WIN:
            source = next((folder / "package").rglob("katago.exe")).parent
        else:
            binary = folder / "package/katago"
            binary.chmod(0o700)
            run(binary, "--appimage-extract", cwd=folder, stdout=subprocess.DEVNULL)
            source = folder / "squashfs-root"
        mark(source)
        source.rename(ENGINE.parent)


def verify():
    os.environ.setdefault("KIVY_NO_CONSOLELOG", "1")
    from izis_katrain.launch import configure
    folder = profile()
    new = not folder.exists()
    config = folder / "config.json"
    size = json.loads(config.read_text())["game"]["size"] if config.exists() else 9
    configure(folder, ENGINE, size, 40)
    if new:
        mark(folder)
    from izis_katrain.control import prepare_pairing
    prepare_pairing(folder / "pairing")
    engine = json.loads(config.read_text())["engine"]
    from katrain.core.utils import find_package_resource
    command = [engine["katago"], "analysis", "-config", engine["config"], "-model", find_package_resource(engine["model"])]
    query = dict(id="setup", boardXSize=9, boardYSize=9, moves=[], rules="japanese", komi=6.5, maxVisits=2)
    try:
        result = run(*command, input=json.dumps(query)+"\n", text=True, capture_output=True, errors="replace", timeout=120)
    except (OSError, subprocess.SubprocessError) as error:
        raise SystemExit("KataGo could not finish its test move. Check the CPU engine and model. / KataGo 试下失败，请检查引擎和模型。") from error
    if not any(json.loads(line).get("moveInfos") for line in result.stdout.splitlines()):
        raise SystemExit("KataGo returned no moves. Check model and engine configuration.")



def install():
    if platform.machine().lower() not in ("amd64", "x86_64") or not (WIN or sys.platform == "linux"):
        raise SystemExit("Use Linux or Windows x64.")
    if sys.prefix == sys.base_prefix or sys.version_info[:2] != (3, 13):
        raise SystemExit("Run the installer with a private Python 3.13 environment.")
    tools()
    if VENDOR.exists():
        status(tr("Checking existing KaTrain and B10 model", "正在检查已有的 KaTrain 和 B10 模型"))
    else:
        VENDOR.parent.mkdir(exist_ok=True)
        status(tr("Downloading KaTrain and its B10 model", "正在下载 KaTrain 和 B10 模型"))
        with tempfile.TemporaryDirectory(dir=VENDOR.parent) as tmp:
            repo = Path(tmp) / "katrain"
            run("git", "init", "-q", repo)
            with subprocess.Popen(["git", "-C", repo, "fetch", "--progress", "--depth=1",
                                   "https://github.com/sanderland/katrain.git", REV],
                                  stderr=subprocess.PIPE, text=True, errors="replace",
                                  env=dict(os.environ, LC_ALL="C", GIT_TERMINAL_PROMPT="0")) as process:
                last = 0
                for line in process.stderr:
                    print(line, file=sys.stderr, end="")
                    if line.startswith("Receiving objects:") and "|" in line and (time.monotonic() - last >= 1 or "done." in line):
                        last = time.monotonic()
                        status(tr("Objects received", "已接收对象") + " " + line.split(":")[1].split("|")[0].strip())
                if process.wait():
                    raise SystemExit("KaTrain download failed")
            run("git", "-C", repo, "checkout", "-q", "--detach", REV)
            repo.rename(VENDOR)
    if run("git", "-C", VENDOR, "rev-parse", "HEAD", capture_output=True, text=True).stdout.strip() != REV:
        raise SystemExit("Different KaTrain revision. Use a separate IZIS Open Companion folder.")
    if subprocess.run(["git", "-C", VENDOR, "diff", "--quiet", REV, "--"]).returncode:
        raise SystemExit("KaTrain files differ from the verified revision. Keep your files and check QUICKSTART.md.")
    if hashlib.sha256(MODEL.read_bytes()).hexdigest() != "0ba27eced5180b3e3d0b898b280c541112989765e789d1eb6cd0d31b2b2c1229":
        raise SystemExit("Unexpected standard model checksum.")
    status(tr("Verified KaTrain and model", "KaTrain 和模型校验通过"))
    with activity(tr("Installing required packages", "安装所需组件")):
        run(sys.executable, "-m", "pip", "install", "--disable-pip-version-check", "-q", "-r", "requirements.txt")
    runtime = Path("runtime")
    if WIN and not runtime.exists():
        runtime.mkdir()
        sid = subprocess.check_output(["whoami", "/user", "/fo", "csv", "/nh"], text=True).strip().split(",")[-1].strip('"')
        run("icacls", runtime, "/inheritance:r", "/grant:r", f"*{sid}:(OI)(CI)F", "*S-1-5-18:(OI)(CI)F")
    download_engine()
    with activity(tr("Testing KataGo on 9×9", "在九路棋盘测试 KataGo")):
        if subprocess.run([sys.executable, "-X", "utf8", "-c", "from manage import verify; verify()"]).returncode:
            raise SystemExit("Companion verification failed. Keep your files and check QUICKSTART.md.")


def startup(remove=False):
    if WIN:
        import winreg
        with winreg.CreateKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Run") as key:
            command = f'cmd.exe /d /c ""{ROOT / "run.bat"}""'
            entries = []
            for name in ("IZIS Open Companion", "Smart Go"):
                try:
                    old = winreg.QueryValueEx(key, name)[0]
                except FileNotFoundError:
                    continue
                if old != command:
                    raise SystemExit("Different startup entry exists. Check Windows Startup Apps.")
                entries.append(name)
            if not remove:
                winreg.SetValueEx(key, "IZIS Open Companion", 0, winreg.REG_SZ, command)
            for name in entries:
                if remove or name == "Smart Go":
                    winreg.DeleteValue(key, name)
    else:
        path = Path(os.environ.get("XDG_CONFIG_HOME") or Path.home()/".config") / "autostart/smart-go.desktop"
        command = f'[Desktop Entry]\nType=Application\nName=IZIS Open Companion\nExec="{ROOT}/run.sh"\n'
        legacy = command.replace("Name=IZIS Open Companion", "Name=Smart Go")
        if path.exists() and path.read_text() not in (command, legacy):
            raise SystemExit("Different startup entry exists. Check your login settings.")
        if remove:
            path.unlink(missing_ok=True)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(command)


def uninstall(clean):
    paths = [Path(".venv")]
    if clean:
        paths += [ENGINE.parent, Path("runtime/local-9")]
    owned = [p for p in paths if p.resolve() == ROOT/p and (p/MARK).is_file()
             and (p/MARK).read_text(encoding="utf-8") == str(ROOT)]
    print("Removing this login entry and installer-owned folders only:", *owned, file=sys.stderr)
    if clean and input("Back up games and pairing first. Type DELETE IZIS OPEN COMPANION to confirm: ") != "DELETE IZIS OPEN COMPANION":
        raise SystemExit("Cancelled.")
    startup(remove=True)
    for path in owned:
        shutil.rmtree(path)
    print("Source, shared folders, external profiles and unmarked files retained.", file=sys.stderr)


def main():
    os.chdir(ROOT)
    load_language()
    os.umask(0o077)
    if sys.argv[1:2] == ["bootstrap"]:
        python = Path(".venv/Scripts/python.exe")
        new = not Path(".venv").exists() or Path(".venv/.izis-creating").exists()
        if new:
            Path(".venv").mkdir(exist_ok=True)
            Path(".venv/.izis-creating").touch()
            with activity(tr("Preparing Python tools", "准备 Python 工具")):
                run(sys.executable, "-m", "venv", ".venv")
        if not python.is_file():
            raise SystemExit("Incomplete .venv - check your folder first.")
        args = ["--new-env"] if new else []
        sys.exit(subprocess.call([str(python), "-X", "utf8", "manage.py", "install", *args, *sys.argv[2:]]))
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["install", "uninstall", "run"])
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--autostart", action="store_true")
    parser.add_argument("--clean", action="store_true")
    parser.add_argument("--new-env", action="store_true")
    args, extra = parser.parse_known_args()
    if WIN and "--pair" not in extra and Path("runtime").exists():
        import msvcrt
        lock = open("runtime/smart-go.lock", "a+b")
        try:
            msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError:
            raise SystemExit("Close the running IZIS Open Companion first.")
    if args.action == "run":
        tools()
        from izis_katrain.launch import main as launch
        folder = profile()
        size = json.loads((folder/"config.json").read_text())["game"]["size"]
        sys.argv = ["IZIS Open Companion", "--runtime", str(folder), "--size", str(size), "--katago", str(ENGINE.resolve()),
                    "--control-port", "8767", "--on-demand", *extra]
        launch()
        return
    if extra:
        parser.error("Unexpected arguments")
    if args.action == "uninstall":
        with activity(tr("Removing Companion and startup entry", "移除电脑端及自动启动项")):
            uninstall(args.clean)
        return
    if args.new_env:
        mark(Path(".venv"))
        Path(".venv/.izis-creating").unlink(missing_ok=True)
    if args.check:
        import tkinter
        import websockets
        with activity(tr("Testing existing KataGo and model", "测试已有的 KataGo 和模型")):
            verify()
        return
    install()
    if args.autostart:
        startup()
    print(tr("Ready. Start with", "已就绪，启动请用"), "run.bat" if WIN else "./run.sh")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        raise SystemExit(f"IZIS Open Companion setup failed: {error}. Check QUICKSTART.md and retry.")
