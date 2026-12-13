from pathlib import Path
import subprocess

import pytest

import board
import guided
import manage


def answers(monkeypatch, *values):
    replies = iter(values)
    monkeypatch.setattr("builtins.input", lambda question: next(replies))


@pytest.fixture
def folder(tmp_path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    monkeypatch.setattr(manage, "ROOT", tmp_path)
    return tmp_path


def test_desktop_only_and_update(folder, monkeypatch):
    calls = []
    monkeypatch.setattr(guided, "desktop", lambda: calls.append("computer"))
    monkeypatch.setattr(guided, "board_step", lambda: calls.append("board"))
    monkeypatch.setattr(guided, "script", calls.append)
    answers(monkeypatch, "5", "2", "y", "4", "n", "4", "y", "n")
    for _ in range(4):
        assert guided.main() == 0
    assert calls == ["computer", "run", "computer", "board"]


def test_missing_dependencies_stop_before_changes(folder, monkeypatch, capsys):
    monkeypatch.setattr(guided.shutil, "which", lambda name: None)
    answers(monkeypatch, "1", "n")
    assert guided.main() == 1
    assert "Git" in capsys.readouterr().out
    assert not list(folder.iterdir())


def test_missing_adb_does_not_download(folder, monkeypatch):
    monkeypatch.setattr(guided.shutil, "which", lambda *args, **kwargs: None)
    monkeypatch.setattr(guided.webbrowser, "open", lambda url: pytest.fail(url))
    answers(monkeypatch, "")
    with pytest.raises(SystemExit, match="Platform-Tools"):
        guided.find_adb()


@pytest.mark.parametrize("devices", ["", "one unauthorized", "one offline"])
def test_finish_computer_even_if_board_unavailable(folder, monkeypatch, capsys, devices):
    monkeypatch.setattr(guided, "desktop", lambda: None)
    monkeypatch.setattr(guided, "find_adb", lambda: None)
    monkeypatch.setattr(board, "verify", lambda path: None)
    monkeypatch.setattr(board, "adb", lambda *args: "List of devices attached\n" + devices)
    monkeypatch.setattr(board, "install", lambda *args, **kwargs: pytest.fail("unexpected write"))
    answers(monkeypatch, "1", "", "n", "3", "")
    assert guided.main() == 0
    assert "option 3" in capsys.readouterr().out
    assert guided.main() == 1


@pytest.mark.parametrize("address", ["example.com:5555", "8.8.8.8:1234", "192.168.1.1", "10.0.0.1:0", "-s"])
def test_explicit_private_lan_target_only(address):
    with pytest.raises(ValueError):
        guided.network_target(address)
    assert guided.network_target("192.168.1.20:5555") == "192.168.1.20:5555"


def test_choose_only_authorized_device(monkeypatch):
    devices = "List of devices attached\nphone device\nboard device\nother unauthorized"
    answers(monkeypatch, "3", "", "2")
    for _ in range(2):
        with pytest.raises(SystemExit):
            board.select_device(devices, None, guided=True)
    assert board.select_device(devices, None, guided=True) == "board"
    assert board.select_device(devices, "board", guided=True) == "board"
    with pytest.raises(SystemExit):
        board.select_device(devices, "absent", guided=True)


@pytest.mark.parametrize("case", ["phone", "no_launcher", "unknown", "declined", "clean", "update", "bad_pull"])
def test_board_write_and_readback(folder, monkeypatch, case):
    apk = folder / board.APK
    apk.write_bytes(b"signed")
    monkeypatch.setattr(board, "DIGEST", board.hashlib.sha256(apk.read_bytes()).hexdigest())
    monkeypatch.setattr(board.shutil, "which", lambda name: None)
    writes = []
    pulls = []

    def adb(*args, **kwargs):
        assert args[:2] == ("-s", "board")
        if "ro.product.model" in args:
            return "phone" if case == "phone" else "Uniwin M339"
        if "ro.build.version.sdk" in args:
            return "25"
        if "list" in args:
            return "" if case == "clean" else "package:" + board.PACKAGE
        if "path" in args:
            return "" if case == "no_launcher" else "package:/data/app/base.apk"
        if "pull" in args:
            pulls.append(args)
            bad = case == "unknown" or (case == "bad_pull" and writes)
            Path(args[-1]).write_bytes(b"other" if bad else apk.read_bytes())
            return ""
        if "dumpsys" in args:
            return "versionName=" + board.VERSION
        assert args[2:] == ("install", "--no-streaming", "-r", str(apk))
        writes.append(args)
        return "Success"

    monkeypatch.setattr(board, "adb", adb)
    answers(monkeypatch, "INSTALL" if case != "declined" else "")
    if case in ("clean", "update"):
        board.install(apk, "board", guided=True)
        assert len(pulls) == (1 if case == "clean" else 2)
    else:
        with pytest.raises(SystemExit):
            board.install(apk, "board", guided=True)
    assert len(writes) == int(case in ("clean", "update", "bad_pull"))


def test_wrong_signer_cannot_be_overridden(folder, monkeypatch):
    apk = folder / board.APK
    apk.write_bytes(b"other")
    monkeypatch.setattr(board.shutil, "which", lambda name: "apksigner")
    monkeypatch.setattr(subprocess, "check_output", lambda *args, **kwargs: "Signer #1 certificate SHA-256 digest: different")
    with pytest.raises(SystemExit, match="certificate"):
        board.verify(apk, existing=True)


def test_local_platform_tools_without_system_path(folder, monkeypatch):
    folder = folder / "platform-tools"
    folder.mkdir()
    program = folder / ("adb.exe" if manage.WIN else "adb")
    program.touch(mode=0o700)
    monkeypatch.setenv("PATH", str(folder.parent))
    guided.find_adb()
    assert Path(guided.shutil.which("adb")) == program


def test_apk_changed_during_confirmation(folder, monkeypatch):
    apk = folder / board.APK
    apk.write_bytes(b"changed")
    monkeypatch.setattr(board, "adb", lambda *args: {
        "ro.product.model": "Uniwin M339",
        "com.example.lxf.laucher2": "package:/data/launcher.apk",
        "ro.build.version.sdk": "25",
        board.PACKAGE: "",
    }[args[-1]])
    answers(monkeypatch, "INSTALL")
    with pytest.raises(SystemExit, match="SHA-256"):
        board.install(apk, "board", guided=True)
