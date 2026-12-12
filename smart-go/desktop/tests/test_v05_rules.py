from pathlib import Path

import pytest

from izis_katrain.control import ControlError
from izis_katrain.physical import PhysicalBoard
from izis_katrain.rules import SmartGame
from katrain.core.game import Move
from test_control import request, session
from test_physical_proposal import proposal
from test_sync import system


def make_game(app, rules="japanese", komi=6.5):
    app.engine.query_generation = 0
    app.engine.config = {"max_visits": 64, "fast_visits": 16, "max_time": 10}
    return SmartGame(app, app.engine, game_properties={"RU": rules, "KM": komi})


@pytest.mark.parametrize("rules,expected", [("japanese", "W+2.5"), ("chinese", "W+2.5")])
def test_two_passes_require_agreed_score_and_record(system, tmp_path: Path, rules, expected):
    app, link, sync, control = session(system, tmp_path)
    app.game = make_game(app, rules)
    for point, color in [((0, 1), "B"), ((0, 0), "W"), ((1, 1), "B"), ((1, 0), "W"),
                         ((2, 0), "B"), ((18, 18), "W"), (None, "B"), (None, "W")]:
        app.game.play(Move(point, color), analyze=False)
    link.board = {m.coords: m.player for m in app.game.stones}
    before = request(control, "acquire")
    assert before["two_passes"] and before["result"] is None
    assert before["komi"] == 6.5 and before["captures_black"] == 2
    finished = request(control, "finish", dead=[], neutral=[])
    assert finished["record"]["result"] == expected
    assert finished["record"]["score"]["black"]["captured"] == 2
    assert "KM[6.5]" in finished["record"]["sgf"] and f"RE[{expected}]" in finished["record"]["sgf"]


def test_resume_reconciles_against_saved_board(system, tmp_path):
    app, link, sync, control = session(system, tmp_path)
    app.board_link = sync.link = PhysicalBoard(19)
    app.game = make_game(app)
    app.game.play(Move((3, 3), "B"), analyze=False)
    saved_id = request(control, "acquire")["game_id"]
    app.game = make_game(app)
    app.play_mode = type("PlayMode", (), {"mode": None})()
    app._do_new_game = lambda move_tree: setattr(app, "game", SmartGame(app, app.engine, move_tree=move_tree))
    first = proposal(control)["physical"]
    app.board_link.observe(first, "old", 1)
    assert not request(control, "status")["ready"]
    assert request(control, "resume", saved_id=saved_id)["stones"] == [[3, 3, "B"]]
    app.board_link.observe(first, "new", 1)
    app.board_link.changed -= 1
    assert request(control, "status")["ready"]


@pytest.mark.parametrize("order", [((0, 0), (1, 0)), ((1, 0), (0, 0))])
def test_teaching_capture_accepts_partial_removals_during_evaluation(system, tmp_path, order):
    app, _, sync, control = session(system, tmp_path)
    link = app.board_link = sync.link = PhysicalBoard(19)
    app.game = make_game(app)
    for point, color in [((0, 1), "B"), ((0, 0), "W"), ((1, 1), "B"), ((1, 0), "W")]:
        app.game.play(Move(point, color), analyze=False)
    control.play.reset(dict(program="katrain", threshold=3, strength="full", rank=""))
    request(control, "acquire")
    physical = {m.coords: m.player for m in app.game.stones} | {(2, 0): "B"}
    physical.pop(order[0])
    first = proposal(control, (2, 0), stones=physical)
    link.observe(first["physical"], "test", 1)
    link.changed -= 1
    assert control.execute(first)["teaching_evaluating"]
    candidate = control.play.attempt
    assert control.play.matches(candidate)
    physical.pop(order[1])
    second = proposal(control, (2, 0), stones=physical)["physical"]
    link.observe(second, "test", 2)
    sync.refresh()
    assert control.play.matches(candidate, stable=False)
    assert not control.play.matches(candidate)
    link.changed -= 1
    control.play.commit(app.game.current_node, candidate)
    sync.refresh()
    assert sync.ready and app.game.current_node.depth == 5
    assert app.game.prisoner_count["W"] == 2


@pytest.mark.parametrize("size", [9, 13, 19])
@pytest.mark.parametrize("count", range(2, 10))
def test_fixed_handicap_setup_roundtrip_and_undo(system, tmp_path, size, count):
    app, _, sync, control = session(system, tmp_path)
    app.board_link = sync.link = PhysicalBoard(size)
    app.game = make_game(app)
    app.play_mode = type("PlayMode", (), {"mode": None})()
    app._do_new_game = lambda move_tree: setattr(app, "game", SmartGame(app, app.engine, move_tree=move_tree))
    request(control, "acquire")
    state = request(control, "new", size=size, rules="japanese", komi=.5, handicap=count, color="W")
    assert len(state["stones"]) == count and not state["ready"]
    assert state["next_player"] == "W" and state["depth"] == 0 and state["komi"] == .5
    assert f"HA[{count}]" in state["record"]["sgf"] and "PL[W]" in state["record"]["sgf"]
    app.game.play(Move((0, 0), "W"), analyze=False)
    app.game.undo(1)
    assert len(app.game.stones) == count
    saved = request(control, "resume", saved_id=state["game_id"])
    assert sorted(saved["stones"]) == sorted(state["stones"]) and saved["depth"] == 0
