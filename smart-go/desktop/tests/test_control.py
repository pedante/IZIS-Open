import json
import sys
from types import SimpleNamespace
import uuid

import pytest
from katrain.core.game import Move
from izis_katrain.control import ControlError, DesktopSession, atomic_json
from test_sync import system


def session(system, tmp_path):
    app, link, sync = system
    app.izis, app.board_link, app.engine = sync, link, app.game.engines["B"]
    app.engine.check_alive = lambda: True
    app._do_undo = lambda n: app.game.undo(1)
    return app, link, sync, DesktopSession(app, tmp_path)


def request(control, op, client="phone", **extra):
    return control.execute(dict(client=client, id=uuid.uuid4().hex, op=op,
                                game_id=control.game_id, revision=control.revision, **extra))


def test_lease_revision_and_idempotent_pass(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    initial = request(control, "acquire")
    assert initial["controller"] == "touchscreen"
    assert initial["analysis"] == "unverified"
    with pytest.raises(ControlError, match="Another"):
        request(control, "acquire", client="other")
    command = dict(client="phone", id="once", op="pass", revision=control.revision, game_id=control.game_id)
    response = control.execute(command)
    assert app.game.current_node.depth == 1
    assert control.execute(command) == response
    assert app.game.current_node.depth == 1
    with pytest.raises(ControlError, match="Game changed"):
        control.execute({**command, "id": "different"})
    assert len(list(control.directory.glob("*.json"))) == 1
    saved = json.loads(next(control.directory.glob("*.json")).read_text())
    assert saved["path"] == [0] and ";B[]" in saved["sgf"]


def test_correction_blocks_commands_and_saves_undo_path(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    request(control, "acquire")
    app.game.play(Move((3, 3), "B")); sync.refresh()
    request(control, "status")
    with pytest.raises(ControlError, match="correction"):
        request(control, "undo")
    link.board = {(3, 3): "B"}; sync.refresh()
    request(control, "undo")
    saved = control.capture()
    assert saved["path"] == []
    assert "B[" in saved["sgf"]  # the variation is retained
    assert not sync.ready


def test_return_to_move_leaves_physical_stones_for_reconciliation(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    request(control, "acquire")
    app.game.play(Move((3, 3), "B"))
    app.game.play(Move((4, 4), "W"))
    link.board = {(3, 3): "B", (4, 4): "W"}
    sync.refresh()
    request(control, "status")
    with pytest.raises(ControlError, match="earlier move"):
        request(control, "undo", to_depth=2)
    response = request(control, "undo", to_depth=0)
    assert response["depth"] == 0 and response["record"]["path"] == []
    assert set(link.board) == {(3, 3), (4, 4)}
    assert not sync.ready


def test_screen_policy_does_not_change_led_hint(system, tmp_path):
    from test_training import analysis
    app, link, sync, control = session(system, tmp_path)
    analysis(app.game.current_node)
    app.engine.last_analysis_response = 1234.0
    sync.hint = "five"; sync.refresh()
    assert len(link.points) == 5
    state = request(control, "status")
    assert len(state["policy"]) == 362 and len(link.points) == 5
    assert state["last_analysis"] is not None


def test_resume_rejects_paths_and_bad_options(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    request(control, "acquire")
    with pytest.raises(ControlError, match="Invalid saved"):
        request(control, "resume", saved_id="../../secret")
    with pytest.raises(ControlError, match="Unsupported board"):
        request(control, "new", size=12)
    with pytest.raises(ControlError, match="Thresholds"):
        request(control, "thresholds", values=[float("nan")] * 6)


def test_delete_game_protects_active_record_and_confines_paths(system, tmp_path):
    _, _, _, control = session(system, tmp_path)
    request(control, "acquire")
    with pytest.raises(ControlError, match="different game"):
        request(control, "delete_game", saved_id=control.game_id)
    with pytest.raises(ControlError, match="Invalid saved"):
        request(control, "delete_game", saved_id="../pairing")
    saved_id = uuid.uuid4().hex
    atomic_json(control.saved_path(saved_id), {"id": saved_id})
    with pytest.raises(ControlError, match="Another"):
        request(control, "delete_game", client="other", saved_id=saved_id)
    assert request(control, "delete_game", saved_id=saved_id) == {"deleted": True}
    assert request(control, "delete_game", saved_id=saved_id) == {"deleted": True}
    assert [game["id"] for game in request(control, "library")["games"]] == [control.game_id]


def test_atomic_json_preserves_previous_on_serialization_failure(tmp_path):
    path = tmp_path / "game.json"
    atomic_json(path, {"moves": [1]})
    with pytest.raises(ValueError):
        atomic_json(path, {"moves": float("nan")})
    assert json.loads(path.read_text()) == {"moves": [1]}
    if sys.platform != "win32":  # Windows uses inherited NTFS ACLs, checked on the installer VM.
        assert path.stat().st_mode & 0o777 == 0o600


def test_review_never_overwrites_saved_cursor_or_result(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    app.game.play(Move((3, 3), "B"))
    app.game.current_node.end_state = "B+R"
    saved = control.capture()
    control.review = True
    app.game.undo()
    assert control.capture() == saved
    assert saved["result"] == "B+R" and saved["path"] == [0]


def test_tls_responses_explicitly_close_connections(tmp_path):
    import http.client
    import ssl
    from izis_katrain.control import ControlServer

    def app(message, request, future, deadline):
        future.set_result({"ok": True})

    server = ControlServer(app, tmp_path / "pairing", host="127.0.0.1", port=0)
    try:
        context = ssl._create_unverified_context()
        for token, expected in [(server.pairing["token"], 200), ("invalid", 401)]:
            connection = http.client.HTTPSConnection("127.0.0.1", server.http.server_port, context=context)
            try:
                connection.request("POST", "/v1/control", json.dumps({"op": "status"}),
                                   {"Authorization": "Bearer " + token})
                response = connection.getresponse()
                assert response.status == expected
                assert response.getheader("Connection") == "close"
                assert len(response.read()) == int(response.getheader("Content-Length"))
            finally:
                connection.close()
    finally:
        server.close()


def test_fast_profile_restores_full_and_rejects_remote(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    original = dict(backend="local", max_visits=500, fast_visits=100, max_time=30)
    app.engine.config = original.copy()
    control.set_engine_profile("fast")
    assert app.engine.config == dict(backend="local", max_visits=64, fast_visits=32, max_time=1.0)
    control.set_engine_profile("full")
    assert app.engine.config == original
    app.engine.config["backend"] = "remote"
    remote = app.engine.config.copy()
    with pytest.raises(ControlError, match="local"):
        control.set_engine_profile("fast")
    control.set_engine_profile("full")
    assert app.engine.config == remote


def test_saved_legacy_game_can_return_position_analysis(system, tmp_path, monkeypatch):
    app, _, _, control = session(system, tmp_path)
    app.engine.query_generation = 0
    submitted = []
    monkeypatch.setattr(app.engine, "request_analysis",
                        lambda *args, **kwargs: submitted.append(kwargs["callback"]))
    monkeypatch.setattr(type(app), "__call__", lambda self, op, callback, *args: callback(*args))
    state = request(control, "acquire")
    assert "smartgo" not in state["record"]
    request(control, "analyze", controller_epoch=control.epoch, visits=64, after_each=False)
    final = {"rootInfo": {"visits": 64, "winrate": .5, "scoreLead": 0}, "moveInfos": []}
    submitted[0](final, False)
    state = request(control, "status")
    assert state["smartgo_active"]
    assert state["position_analysis"] == final


def test_study_analysis_isolated_and_cancellable(system, tmp_path):
    app, _, _, control = session(system, tmp_path)
    node = app.game.current_node
    jobs = {}
    cancelled = []
    engine = SimpleNamespace(config={"backend": "local"}, command=["katago", "-model", "/models/standard.bin.gz"],
                             send_query=lambda query, complete, failure: jobs.update(query=query, done=complete),
                             terminate_query=cancelled.append)
    app.engine = engine
    pos = dict(boardXSize=19, boardYSize=19, rules="japanese", komi=0, maxVisits=2, initialPlayer="B",
               initialStones=[], moves=[["B", "Q16"], ["W", "S14"]])
    job = str(uuid.uuid4())
    with pytest.raises(ControlError, match="model is unavailable"):
        request(control, "study_analyze", job=job, query=pos | {"humanRank": "7k"})
    assert request(control, "study_analyze", job=job, query=pos) == {"pending": True}
    assert jobs["query"]["analyzeTurns"] == [2] and jobs["query"]["includeOwnership"]
    with pytest.raises(ControlError, match="expired"):
        request(control, "study_poll", client="other", job=job)
    assert request(control, "study_poll", job=job) == {"pending": True}
    jobs["done"]({"rootInfo": {"visits": 2}, "moveInfos": [{"move": "R16", "ownership": [0]}]}, False)
    evaluation = request(control, "study_poll", job=job)["result"]
    assert evaluation["model"] == "standard.bin.gz" and evaluation["moveInfos"] == [{"move": "R16"}]
    assert app.game.current_node is node and not control.leased
    job = str(uuid.uuid4())
    request(control, "study_analyze", job=job, query=pos)
    assert request(control, "study_cancel", job=job) == {"cancelled": True}
    assert cancelled == [jobs["query"]["id"]]
    for region in ([0, 3, 0, 3], [3, 7, 0, 6], [8, 10, 8, 10]):
        job = str(uuid.uuid4())
        request(control, "study_analyze", job=job, query=pos | {"region": region})
        query = jobs["query"]
        assert query["moves"] == pos["moves"] and query["initialStones"] == []
        assert [r["player"] for r in query["avoidMoves"]] == ["B", "W"]
        for rule in query["avoidMoves"]:
            assert rule["untilDepth"] == 1
            assert len(rule["moves"]) == 361 - (region[1]-region[0]+1)*(region[3]-region[2]+1)
        request(control, "study_cancel", job=job)
    with pytest.raises(ControlError, match="region"):
        request(control, "study_analyze", job=str(uuid.uuid4()), query=pos | {"region": [-1, 4, 2, 8]})


def test_readiness_waits_for_one_engine_response_without_acquiring_game(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    sent = []
    app.engine = SimpleNamespace(config={}, command=[], check_alive=lambda: True, base_priority=0,
                                 query_generation=0, send_query=lambda *args: sent.append(args))
    for _ in range(2):
        assert request(control, "study_capabilities")["starting"]
    assert len(sent) == 1
    sent[0][1]({"rootInfo": {"visits": 2}})
    assert request(control, "study_capabilities")["local"]
    assert control.owner is None
    app.engine.check_alive = lambda: False
    with pytest.raises(ControlError, match="failed to start"):
        request(control, "study_capabilities")


def test_restored_pairing_rejects_truncated_token_without_replacing_it(tmp_path):
    from izis_katrain.control import prepare_pairing
    identity = prepare_pairing(tmp_path)
    config = tmp_path / "pairing.json"
    identity["token"] = identity["token"][:4]
    config.write_text(json.dumps(identity))
    if sys.platform != "win32":
        config.chmod(0o644)
    with pytest.raises(ValueError, match="Invalid pairing token"):
        prepare_pairing(tmp_path)
    assert json.loads(config.read_text()) == identity
    if sys.platform != "win32":
        assert config.stat().st_mode & 0o777 == 0o600


def test_incomplete_pairing_preserves_the_original_key(tmp_path):
    from izis_katrain.control import prepare_pairing
    key = tmp_path / "key.pem"
    key.write_bytes(b"partial fixture")
    with pytest.raises(ValueError, match="Incomplete pairing"):
        prepare_pairing(tmp_path)
    assert key.read_bytes() == b"partial fixture"


@pytest.mark.parametrize("case", ["match", "declined", "expired", "different", "late"])
def test_pairing_is_bound_to_commitment_and_single_use(monkeypatch, case):
    import hashlib
    from izis_katrain import control
    clock = [1]
    monkeypatch.setattr(control.time, "monotonic", lambda: clock[0])
    monkeypatch.setattr(control.secrets, "token_hex", lambda _: "c" * 64)
    gate = control.PairingRequests({"fingerprint": "a" * 64, "token": "private"})
    nonce = "b" * 64
    commit = hashlib.sha256(("IZIS2:" + "a" * 64 + ":" + nonce).encode()).hexdigest()
    request = gate.request({"commit": commit})
    assert set(request) == {"challenge"}
    with pytest.raises(ControlError):
        gate.request({"commit": commit})
    request["nonce"] = "d" * 64 if case == "different" else nonce
    if case == "expired":
        clock[0] += 11

    def approve(code):
        assert code == "80933280" and case not in ("different", "expired")
        if case == "late":
            clock[0] += 61
        return case != "declined"

    monkeypatch.setattr(control, "approve_pairing", approve)
    if case == "match":
        assert gate.request(request) == {"token": "private"}
    else:
        with pytest.raises(ControlError):
            gate.request(request)
    with pytest.raises(ControlError):
        gate.request(request)
