import pytest

from izis_katrain.control import ControlError
from izis_katrain.physical import PhysicalBoard
from izis_katrain.play import game_options, teaching_decision
from test_control import request, session
from test_physical_proposal import proposal
from test_sync import system


@pytest.mark.parametrize("keep", [False, True, "feedback", "review"])
def test_teaching_attempt_is_provisional_and_requires_physical_confirmation(system, tmp_path, keep):
    app, _, sync, session_ = session(system, tmp_path)
    link = PhysicalBoard(19)
    app.board_link = sync.link = link
    app.engine.query_generation = 1
    play = session_.play
    play.reset(dict(program="katrain", strength="full", rank="", threshold=3.0))
    if isinstance(keep, str):
        play.options["teaching"] = keep
    sent = []
    app.engine.request_analysis = lambda node, callback, **kwargs: sent.append((node, callback))
    app.__class__ = type("InlineCallbacks", (app.__class__,), {
        "__call__": lambda self, op, callback, *args: callback(*args),
    })

    def respond(score):
        _, callback = sent.pop(0)
        callback({"rootInfo": {"visits": 6, "scoreLead": score}, "moveInfos": []}, True)
        assert play.job
        callback({"rootInfo": {"visits": 64, "scoreLead": score}, "moveInfos": []}, False)

    request(session_, "acquire")
    first = proposal(session_)
    link.observe(first["physical"], "test", 1)
    link.changed -= 1
    staged = session_.execute(first)
    if keep == "review":
        assert staged["depth"] == 1 and not staged["teaching_evaluating"]
        return
    assert staged["depth"] == 0 and staged["teaching_evaluating"]
    assert session_.execute(first) == staged
    parent = app.game.current_node
    assert not parent.children
    for _ in range(3):
        play.tick(False)
    assert len(sent) == 1
    respond(5)
    play.tick(False)
    assert len(sent) == 1
    respond(0)
    play.tick(False)
    flagged = request(session_, "status")
    if keep == "feedback":
        assert flagged["depth"] == 1 and "5.0 points" in flagged["teaching_message"]
        assert not flagged["teaching_keep_ready"]
        return
    assert flagged["depth"] == 0 and flagged["teaching_keep_ready"]
    assert flagged["teaching_feedback"]["move"] == "D4"
    assert flagged["teaching_feedback"]["retry"]
    assert "D4" in flagged["teaching_message"] and "Try another move." in flagged["teaching_message"]
    assert not parent.children
    link.observe([0] * 361, "test", 2)
    link.changed -= 1
    with pytest.raises(ControlError, match="Restore"):
        request(session_, "keep_move", controller_epoch=session_.epoch, physical=[0] * 361)
    if keep:
        link.observe(first["physical"], "test", 3)
        link.changed -= 1
        result = request(session_, "keep_move", controller_epoch=session_.epoch, physical=first["physical"])
        assert result["stones"] == [[3, 3, "B"]]
    else:
        corrected = proposal(session_, point=(4, 4), id="corrected")
        link.observe(corrected["physical"], "test", 3)
        link.changed -= 1
        session_.execute(corrected)
        play.tick(False)
        assert len(sent) == 1  # parent analysis reused
        respond(2)  # still a loss of 3, but an improvement on the flagged move
        play.tick(False)
        result = request(session_, "status")
        assert result["stones"] == [[4, 4, "B"]]
        assert result["position_analysis"]["rootInfo"]["scoreLead"] == 2
    assert result["depth"] == 1 and not result["teaching_message"]


def test_strength_capability_and_loss_threshold(system):
    app, _, _ = system
    engine = app.game.engines["B"]
    options = dict(program="katrain", strength="rank", rank="3d", threshold=4)
    assert game_options(options, engine) == options
    with pytest.raises(ControlError, match="Start the updated local companion"):
        game_options(options | {"rank": "16k"}, engine)
    engine.command = ["katago", "-human-model", "model.bin.gz"]
    for rank in ("16k", "20k", "9d"):
        assert game_options(options | {"rank": rank}, engine)["strength"] == "human"
    assert game_options(options | {"program": "katago", "threshold": None}, engine)["strength"] == "human"
    with pytest.raises(ControlError, match="requires KaTrain"):
        game_options(options | {"program": "katago"}, engine)
    assert teaching_decision(3, 3, None) == "keep"
    assert teaching_decision(3, 3, 3) == "retry"
    assert teaching_decision(None, 3, None) == "unavailable"


def test_playing_speed_applies_to_owned_match_without_changing_strength_or_teaching(system, tmp_path):
    app, _, _, control = session(system, tmp_path)
    app.engine.query_generation = 1
    play = control.play
    play.reset(dict(program="katrain", strength="rank", rank="3d", threshold=3.0))
    play.visits = 160
    request(control, "acquire")
    origin = app.game.current_node
    with pytest.raises(ControlError, match="Acquire control"):
        request(control, "opponent_speed", client="other", controller_epoch=control.epoch, preset="DEEP")
    revision = control.revision
    speed = request(control, "opponent_speed", controller_epoch=control.epoch, preset="VERY_FAST")
    assert speed["opponent_speed"] == "VERY_FAST"
    assert control.capture()["opponent_speed"] == "VERY_FAST"
    assert speed["analysis_visits"] == play.visits == 160
    assert play.options["rank"] == "3d" and play.options["threshold"] == 3.0
    assert app.game.current_node is origin
    assert control.revision == revision
    from katrain.core.game import Move
    from katrain.core.constants import PLAYER_AI
    app.players_info["B"].player_type = PLAYER_AI
    sent = []
    def record_search(node, **kwargs):
        if kwargs.get("smartgo"):
            sent.append((kwargs["visits"], kwargs["extra_settings"]["maxTime"]))
    app.engine.request_analysis = record_search
    play.tick(True)
    assert sent == [(16, 0.35)]
    for preset in ("FAST", "DEEP"):
        request(control, "opponent_speed", controller_epoch=control.epoch, preset=preset)
        play.tick(True)
    assert sent == [(16, 0.35)]
    assert control.capture()["opponent_speed"] == "DEEP"
    assert len(list(control.directory.glob("*.json"))) == 1
    play.job = None
    app.game.play(Move((3, 3), "B"))
    app.game.play(Move((4, 4), "W"))
    play.tick(True)
    assert sent == [(16, 0.35), (400, 8.0)]


def test_style_capabilities_and_optional_model(system):
    from izis_katrain.play import supported_styles
    engine = system[0].game.engines["B"]
    for style in ("simple", "territory", "influence", "jigo"):
        assert style in supported_styles(engine)
        opts = dict(program="katrain", strength=style, rank="", threshold=None)
        assert game_options(opts, engine) == opts
    pro = opts | {"strength": "pro", "rank": "1950"}
    with pytest.raises(ControlError, match="Human SL"):
        game_options(pro, engine)
    engine.command = ["katago", "-human-model", "optional"]
    assert game_options(pro, engine) == pro
    with pytest.raises(ControlError, match="year"):
        game_options(pro | {"rank": "1799"}, engine)
