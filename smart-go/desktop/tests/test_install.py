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
