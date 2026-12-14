from pathlib import Path
import subprocess
from unittest.mock import Mock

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


def test_desktop_update_repair_and_uninstall(folder, monkeypatch):
    calls = []
    (folder / board.APK).touch()
    monkeypatch.setattr(guided, "desktop", lambda repair: calls.append(("computer", repair)))
    monkeypatch.setattr(guided, "board_step", lambda: calls.append("board"))
    monkeypatch.setattr(guided, "startup", lambda: None)
    monkeypatch.setattr(guided, "script", calls.append)
    answers(monkeypatch, "1", "1", "y", "n", "4", "y", "", "2", "y", "y", "n",
            "", "3", "1", "y", "n", "", "4", "y")
    for _ in range(4):
        assert guided.main() == 0
    assert calls == [("computer", False), "run", ("computer", False), "board", ("computer", True), "uninstall"]


def test_language_remembered(folder, monkeypatch, capsys):
    monkeypatch.setenv("IZIS_LANGUAGE", "1")
    answers(monkeypatch, "2", "5", "", "5")
    assert guided.main() == guided.main() == 0
    output = capsys.readouterr().out
    assert output.count("卸载") == 2 and "Uninstall" not in output


def test_missing_adb_does_not_download_without_consent(folder, monkeypatch):
    monkeypatch.setattr(guided.shutil, "which", lambda *args, **kwargs: None)
    monkeypatch.setattr(guided.urllib.request, "urlopen", lambda *a, **k: pytest.fail())
    answers(monkeypatch, "")
    assert not guided.find_adb()


def test_interrupted_download_does_not_install(folder, monkeypatch):
    import io
    target = folder / "adb"
    monkeypatch.setattr(guided, "download", lambda url, path, limit: path.write_bytes(b"partial"))
    with pytest.raises(SystemExit):
        guided.download_tools(target)
    assert not target.exists()


@pytest.mark.parametrize("devices", ["", "one unauthorized", "one offline"])
def test_finish_computer_even_if_board_unavailable(folder, monkeypatch, capsys, devices):
    (folder / board.APK).touch()
    monkeypatch.setattr(guided, "desktop", lambda repair: None)
    monkeypatch.setattr(guided, "startup", lambda: None)
    monkeypatch.setattr(guided, "find_adb", lambda: True)
    monkeypatch.setattr(board, "verify", lambda path: None)
    monkeypatch.setattr(board, "adb", lambda *args: "List of devices attached\n" + devices)
    monkeypatch.setattr(board, "install", lambda *args, **kwargs: pytest.fail("unexpected write"))
    answers(monkeypatch, "1", "1", "y", "y", "1", "3", "4", "n")
    assert guided.main() == 0
    assert capsys.readouterr().out.count("Retry") == 2


def test_changed_board_address_retries_only_board(folder, monkeypatch):
    guided.ADDRESS.write_text("192.168.1.1:5555")
    monkeypatch.setattr(guided, "find_adb", lambda: True)
    monkeypatch.setattr(board, "verify", lambda path: None)
    monkeypatch.setattr(board, "adb", lambda *a, **k: "List of devices attached\n192.168.1.2:5555 device")
    calls = []
    monkeypatch.setattr(board, "install", lambda apk, serial, guided: calls.append(serial))
    answers(monkeypatch, "2", "192.168.1.2")
    guided.board_step()
    assert calls == [guided.ADDRESS.read_text()] == ["192.168.1.2:5555"]


@pytest.mark.parametrize("address", ["example.com:5555", "8.8.8.8:1234", "192.168.1.1:", "10.0.0.1:0", "-s"])
def test_explicit_private_lan_target_only(address):
    with pytest.raises(ValueError):
        guided.network_target(address)
    assert guided.network_target("192.168.1.20") == "192.168.1.20:5555"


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


@pytest.mark.parametrize("case", ["phone", "no_launcher", "unknown", "declined", "clean", "update", "current", "bad_pull"])
def test_board_write_and_readback(folder, monkeypatch, case):
    apk = folder / board.APK
    apk.write_bytes(b"signed")
    monkeypatch.setattr(board, "DIGEST", board.hashlib.sha256(apk.read_bytes()).hexdigest())
    monkeypatch.setattr(board.shutil, "which", lambda name: None)
    old = b"old"
    original = board.verify

    def verify(path, *, existing=False):
        if existing and path.read_bytes() == old:
            return
        original(path, existing=existing)

    monkeypatch.setattr(board, "verify", verify)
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
            Path(args[-1]).write_bytes(b"other" if bad else (apk.read_bytes() if writes or case == "current" else old))
            return ""
        if "dumpsys" in args:
            return "versionName=" + board.VERSION
        assert args[2:] == ("install", "--no-streaming", "-r", str(apk))
        writes.append(args)
        return "Success"

    monkeypatch.setattr(board, "adb", adb)
    answers(monkeypatch, "INSTALL" if case != "declined" else "")
    if case in ("clean", "update", "current"):
        board.install(apk, "board", guided=True)
        assert len(pulls) == (2 if case == "update" else 1)
    else:
        with pytest.raises(SystemExit):
            board.install(apk, "board", guided=True)
    assert len(writes) == int(case in ("clean", "update", "bad_pull"))


@pytest.mark.parametrize("guided, language, warning", [(True, "2", "一次性迁移"), (False, "1", "one-time migration")])
def test_rc3_stops_before_writing(folder, monkeypatch, guided, language, warning):
    monkeypatch.setenv("IZIS_LANGUAGE", language)
    digest = Mock()
    digest.hexdigest.return_value = "259f90df63ee67b9ba8e1b9ef2398377ac07e6d618cfd3a8d6bbae00072bdb13"
    monkeypatch.setattr(board.hashlib, "sha256", lambda data: digest)

    def adb(*args, **kwargs):
        if "pull" in args:
            Path(args[-1]).write_bytes(b"fixture")
            return ""
        assert "shell" in args
        if "list" in args:
            return "package:" + board.PACKAGE
        if "path" in args:
            return "package:/data/app/base.apk"
        return {"ro.product.model": "Uniwin M339", "ro.build.version.sdk": "25"}[args[-1]]

    monkeypatch.setattr(board, "adb", adb)
    with pytest.raises(SystemExit, match=warning):
        board.install(folder / board.APK, "board", guided=guided)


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
    monkeypatch.setattr(subprocess, "check_output", lambda *a, **k: "Android Debug Bridge")
    monkeypatch.setenv("IZIS_ADB", "")
    assert guided.find_adb()
    assert Path(guided.os.environ["IZIS_ADB"]) == program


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


def test_correct_board_address_without_leaving_prompt(monkeypatch, capsys):
    answers(monkeypatch, "8.8.8.8", "192.168.0.37:65536", "192.168.0.37:5555")
    assert guided.prompt_address() == guided.network_target("192.168.0.37") == "192.168.0.37:5555"
    assert capsys.readouterr().out.count("5555") == 2


def test_download_progress(monkeypatch, tmp_path, capsys):
    import io
    import progress
    response = io.BytesIO(b"test")
    response.headers = {"Content-Length": "4"}
    monkeypatch.setattr(progress.urllib.request.OpenerDirector, "open", lambda *a, **k: response)
    progress.download("https://example.org/", tmp_path / "test", 4)
    assert "100%" in capsys.readouterr().out


def test_provider_flow_verifies_before_paste_and_confirms_overwrite(folder, monkeypatch, capsys):
    import providers
    import ssl
    import hashlib
    cert = folder / "pairing/cert.pem"
    cert.parent.mkdir()
    cert.write_text(ssl.DER_cert_to_PEM_cert(b"certificate"))
    monkeypatch.setattr(manage, "profile", lambda: folder)
    monkeypatch.setattr(providers, "board_certificate", lambda *a: (None, None))
    requests = []

    class Session:
        status = 200
        paired = False

        def request(self, method, path, *args):
            requests.append((method, args))

        def getresponse(self):
            return self

        def getheader(self, name):
            return hashlib.sha256(b"certificate").hexdigest() if self.paired else None

        def close(self):
            pass

    monkeypatch.setattr(providers, "pinned_connection", lambda *a: Session())
    link = "https://192.168.0.37:12345/setup/" + "a" * 36
    answers(monkeypatch, "3", "n", "n")
    monkeypatch.setattr(providers, "hidden", lambda prompt: link)
    providers.offer(guided.yes, guided.network_target)
    assert requests == [("GET", ()), ("GET", ())]
    Session.paired = True
    secrets = iter([link, link, "synthetic-private-input"])
    monkeypatch.setattr(providers, "hidden", lambda prompt: next(secrets))
    answers(monkeypatch, "3", "n", "y")
    providers.offer(guided.yes, guided.network_target)
    assert [r[0] for r in requests] == ["GET"] * 4 + ["POST"]
    assert "provider=kifubara" in requests[-1][1][0]
    assert "synthetic-private-input" not in capsys.readouterr().out
    assert not guided.LOG.exists()


def test_pinned_setup_tls_rejects_another_leaf(tmp_path):
    import providers
    import ssl
    import threading
    from http.server import HTTPServer, BaseHTTPRequestHandler

    key, cert = tmp_path / "key", tmp_path / "cert"
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-keyout", key,
                    "-out", cert, "-days", "1", "-subj", "/CN=127.0.0.1"], check=True, capture_output=True)
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.load_cert_chain(cert, key)
    with HTTPServer(("127.0.0.1", 0), BaseHTTPRequestHandler) as server:
        server.socket = tls.wrap_socket(server.socket, server_side=True)
        worker = threading.Thread(target=server.serve_forever, daemon=True)
        worker.start()
        try:
            address = server.server_address
            assert providers.board_certificate(*address, lambda _: False) is None
            context, leaf = providers.board_certificate(*address, lambda _: True)
            assert context.verify_mode == ssl.CERT_REQUIRED
            providers.pinned_connection(*address, context, leaf).close()
            with pytest.raises(ssl.SSLError):
                providers.pinned_connection(*address, context, b"wrong")
        finally:
            server.shutdown()
