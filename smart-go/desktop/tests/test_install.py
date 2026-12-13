import pytest
import board
import manage


def test_devices_and_apk_fail_closed(tmp_path):
    header = "List of devices attached\n"
    assert board.select_device(header + "one device", None) == "one"
    for state in ("", "one offline", "one unauthorized", "one device\ntwo device"):
        with pytest.raises(SystemExit):
            board.select_device(header + state, None)
    assert board.select_device(header + "one device\ntwo device", "two") == "two"
    apk = tmp_path / board.APK
    apk.write_bytes(b"partial")
    with pytest.raises(SystemExit, match="SHA-256"):
        board.verify(apk)


def test_removal_keeps_data_and_unowned_paths(tmp_path, monkeypatch):
    monkeypatch.chdir(tmp_path)
    monkeypatch.setattr(manage, "ROOT", tmp_path)
    monkeypatch.setattr(manage, "startup", lambda remove: None)
    env = tmp_path / ".venv"
    env.mkdir()
    profile = tmp_path / "runtime/local-9"
    profile.mkdir(parents=True)
    manage.mark(profile)
    manage.uninstall(False)
    assert env.exists() and profile.exists()
    manage.mark(env)
    monkeypatch.setattr("builtins.input", lambda question: "no")
    with pytest.raises(SystemExit, match="Cancelled"):
        manage.uninstall(True)
    assert env.exists() and profile.exists()
    manage.uninstall(False)
    assert not env.exists() and profile.exists()


def test_slow_install_does_not_repeat_or_remove(monkeypatch):
    monkeypatch.setattr("sys.argv", ["board.py"])
    monkeypatch.setattr(board, "verify", lambda path: None)
    monkeypatch.setattr(board.shutil, "which", lambda name: name)
    monkeypatch.setattr("builtins.input", lambda prompt: "INSTALL")
    calls = []

    def respond(command, **kwargs):
        calls.append(command)
        if "install" in command:
            assert kwargs["timeout"] == 900
            raise board.subprocess.TimeoutExpired(command, kwargs["timeout"])
        assert kwargs["timeout"] == 240
        return "List of devices attached\none device" if "devices" in command else "25"

    monkeypatch.setattr(board.subprocess, "check_output", respond)
    with pytest.raises(SystemExit, match="still be installing"):
        board.main()
    assert sum("install" in cmd for cmd in calls) == 1
    assert all("uninstall" not in cmd for cmd in calls)


@pytest.mark.skipif(manage.WIN, reason="XDG startup file")
def test_startup_upgrades_only_our_previous_entry(tmp_path, monkeypatch):
    monkeypatch.setenv("XDG_CONFIG_HOME", str(tmp_path))
    path = tmp_path / "autostart/smart-go.desktop"
    path.parent.mkdir()
    path.write_text(f'[Desktop Entry]\nType=Application\nName=Smart Go\nExec="{manage.ROOT}/run.sh"\n')
    manage.startup()
    assert "Name=IZIS Open Companion\n" in path.read_text()
    path.write_text("unrelated")
    with pytest.raises(SystemExit, match="Different startup"):
        manage.startup(remove=True)
    assert path.read_text() == "unrelated"
