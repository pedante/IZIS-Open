"""Build local review archives from the pinned APK and companion files only."""
import hashlib
from pathlib import Path
import shutil
import zipfile

from desktop import board

ROOT = Path(__file__).resolve().parent
DESKTOP = ROOT / "desktop"
FILES = """START.txt HUMAN-SL-LICENSE.txt INSTALL-WINDOWS.bat install-linux.sh
install.sh run.sh uninstall.sh install.bat run.bat uninstall.bat
guided.py providers.py progress.py manage.py board.py requirements.txt izis_katrain/izis-open.png""".split()


def add_guides(archive):
    for name in "installer connections computers code approval status".split():
        archive.write(DESKTOP / "screens" / (name + ".png"), f"screens/{name}.png")
    for language in ("en", "zh-Hans"):
        for screen in ("dark-home", "light-settings", "light-connections", "dark-setup", "light-options"):
            name = f"screens/{language}-{screen}.png"
            archive.write(DESKTOP / name, name)
    base = f"https://github.com/pedante/IZIS-Open/blob/v{board.VERSION}/"
    english = (DESKTOP / "QUICKSTART.md").read_text(encoding="utf-8")
    chinese = (ROOT.parent / "docs/zh-CN/INSTALL.md").read_text(encoding="utf-8")
    archive.writestr("QUICKSTART.md", english.replace("../../docs/zh-CN/INSTALL.md", "INSTALL.zh-CN.md")
                     .replace("../../docs/README.md", base + "docs/README.md").replace("](../", "](" + base + "smart-go/"))
    archive.writestr("INSTALL.zh-CN.md", chinese.replace("../../smart-go/desktop/", "")
                     .replace("](PLAYER.md", "](" + base + "docs/zh-CN/PLAYER.md"))


def checksums(files):
    return "".join(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}\n" for path in files)


def build():
    source = ROOT / "artifacts" / f"v{board.VERSION}" / board.APK
    board.verify(source)
    folder = source.parent / "review"
    folder.mkdir(exist_ok=True)
    apk = folder / board.APK
    shutil.copyfile(source, apk)
    companion = folder / f"IZIS-Open-Companion-{board.VERSION}.zip"
    complete = folder / f"IZIS-Open-Setup-{board.VERSION}.zip"
    for path in (companion, complete):
        with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
            for name in FILES:
                path_in = DESKTOP / name
                if path_in.suffix in (".bat", ".sh"):
                    info = zipfile.ZipInfo.from_file(path_in, name)
                    lines = path_in.read_text(encoding="ascii" if name.endswith(".bat") else "utf-8")
                    archive.writestr(info, lines.replace("\n", "\r\n") if name.endswith(".bat") else lines)
                else:
                    archive.write(path_in, name)
            for module in "__init__ control human_model launch pair physical play protocol remote rules sync transport".split():
                name = f"izis_katrain/{module}.py"
                archive.write(DESKTOP / name, name)
            archive.write(ROOT.parent / "LICENSE", "LICENSE")
            add_guides(archive)
            if path == complete:
                archive.write(apk, apk.name)
                archive.writestr("SHA256SUMS", checksums([apk]))
    manifest = checksums([complete, companion, apk])
    (folder / "SHA256SUMS").write_text(manifest, encoding="ascii")
    print(folder, manifest, sep="\n")


if __name__ == "__main__":
    build()
