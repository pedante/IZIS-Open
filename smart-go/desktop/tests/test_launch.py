import json
import sys

import pytest

import katrain.core.constants as constants
from izis_katrain.launch import configure


def test_profile_is_isolated_preserved_and_size_checked(tmp_path, monkeypatch):
    monkeypatch.setattr(sys, "argv", ["proof"])
    monkeypatch.setattr(constants, "DATA_FOLDER", constants.DATA_FOLDER)
    for name in ("KIVY_HOME", "KIVY_NO_ARGS", "KIVY_NO_CONSOLELOG"):
        monkeypatch.setenv(name, "test")
    monkeypatch.setenv("IZIS_LANGUAGE", "2")
    runtime = configure(tmp_path, tmp_path / "katago", 9, 40)
    config = runtime / "config.json"
    original = json.loads(config.read_text())
    assert original["general"]["lang"] == "cn"
    monkeypatch.setenv("IZIS_LANGUAGE", "1")
    assert original["game"]["size"] == 9
    assert original["engine"]["max_visits"] == 40
    (runtime / "analysis.cfg").write_text("numAnalysisThreads = 2\n")
    configure(tmp_path, tmp_path / "katago", 9, 10)
    assert json.loads(config.read_text()) == original
    assert (runtime / "analysis.cfg").read_text() == "numAnalysisThreads = 2\n"
    with pytest.raises(ValueError, match="Saved board size"):
        configure(tmp_path, tmp_path / "katago", 19, 10)
    assert json.loads(config.read_text()) == original


def test_default_human_model_install_is_verified_cached_and_loaded(tmp_path, monkeypatch):
    import hashlib
    import io
    from types import SimpleNamespace
    from izis_katrain import human_model, launch

    data = b"synthetic model"
    model_dir = tmp_path / "runtime/katago"
    monkeypatch.setattr(human_model, "SHA256", hashlib.sha256(data).hexdigest())
    downloads = []

    def download(url, timeout):
        downloads.append(url)
        return io.BytesIO(data)

    monkeypatch.setattr(human_model, "urlopen", download)
    model = human_model.install(model_dir)
    assert model.read_bytes() == data
    assert human_model.install(model_dir) == model
    assert downloads == [human_model.URL]
    model.write_bytes(b"corrupt")
    monkeypatch.setattr(human_model, "urlopen", lambda *_args, **_kw: io.BytesIO(b"bad download"))
    with pytest.raises(ValueError, match="checksum did not match"):
        human_model.install(model_dir)
    assert model.read_bytes() == b"corrupt"
    model.write_bytes(data)

    engine = tmp_path / "katago"
    engine.touch()
    profile = tmp_path / "game"
    # The default cache path is under the checkout. Route it to the synthetic model for this launch.
    calls = []
    monkeypatch.setattr(human_model, "install", lambda path: calls.append(path) or model)
    monkeypatch.setattr(sys, "argv", ["proof", "--katago", str(engine), "--runtime", str(profile)])
    monkeypatch.setattr(constants, "DATA_FOLDER", constants.DATA_FOLDER)
    monkeypatch.setattr(launch, "create_app", lambda *_a: SimpleNamespace(run=lambda: None))
    launch.main()
    assert calls == [launch.ROOT / "runtime" / "katago"]
    configured = json.loads((profile / "config.json").read_text())
    assert configured["engine"]["humanlike_model"] == str(model)
    default = json.loads((launch.ROOT / "vendor/katrain/katrain/config.json").read_text())
    assert configured["engine"]["model"] == default["engine"]["model"]


def test_optional_rank_download_failure_keeps_standard_available(tmp_path, monkeypatch):
    from izis_katrain import human_model
    from izis_katrain.launch import optional_human_model

    def unavailable(_directory):
        raise ValueError("Offline")
    monkeypatch.setattr(human_model, "install", unavailable)
    assert optional_human_model(tmp_path) is None


def test_on_demand_waits_for_authenticated_readiness_and_does_not_run_mutations(tmp_path, monkeypatch):
    from concurrent.futures import Future
    from izis_katrain import control, launch

    def serve(callback, directory, port):
        assert port == 8767
        move = Future()
        callback("touch_request", {"op": "pass"}, move, 0)
        with pytest.raises(control.ControlError):
            move.result()
        ready = Future()
        callback("touch_request", {"op": "study_capabilities"}, ready, 0)
        assert ready.result() == {"local": True, "starting": True}
        return "listening"

    monkeypatch.setattr(control, "ControlServer", serve)
    assert launch.wait_for_board(tmp_path, 8767, False) == "listening"


def test_installed_companion_on_isolated_runner():
    """Only on the disposable VM, with run.bat already started."""
    import os
    import socket
    import ssl
    import time
    import urllib.request
    import uuid
    from pathlib import Path
    if os.getenv("SMART_GO_PROBE") != "1":
        pytest.skip("Needs an isolated running installation")
    pairing = Path("runtime/local-9/pairing")
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        sock.settimeout(1)
        for _ in range(45):
            sock.sendto(b"IZIS_DISCOVER_1 test", ("127.0.0.1", 8767))
            try:
                assert sock.recv(128) == b"IZIS_DISCOVER_1 test 8767"
                break
            except socket.timeout:
                continue
        else:
            pytest.fail("No discovery reply")
    ctx = ssl.create_default_context(cafile=str(pairing / "cert.pem"))
    ctx.check_hostname = False  # Only the ephemeral runner's self-signed certificate is trusted.
    token = json.loads((pairing / "pairing.json").read_text())["token"]
    for _ in range(90):
        data = dict(op="study_capabilities", client="install-test", id=uuid.uuid4().hex)
        request = urllib.request.Request("https://127.0.0.1:8767/v1/control", json.dumps(data).encode(),
                                         {"Authorization": "Bearer " + token})
        with urllib.request.urlopen(request, context=ctx, timeout=15) as response:
            state = json.load(response)
        if not state.get("starting"):
            assert state["local"]
            return
        time.sleep(1)
    pytest.fail("Engine did not answer the warm-up query")
