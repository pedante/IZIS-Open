"""Bounded analysis and provisional teaching moves for touchscreen games."""

import json
from collections import OrderedDict
from copy import deepcopy
import copy
import math
import re
import time

from .control import ControlError


def rank_number(rank):
    number = int(rank[:-1])
    return 1 - number if rank.endswith("k") else number


STYLES = {"simple": "ai:simple", "influence": "ai:p:influence", "territory": "ai:p:territory", "jigo": "ai:jigo"}


def supported_styles(engine):
    from katrain.core.ai import STRATEGY_REGISTRY
    styles = [name for name, strategy in STYLES.items() if strategy in STRATEGY_REGISTRY]
    if "-human-model" in (getattr(engine, "command", None) or []):
        styles.extend(["human", "pro"])
    return styles


def game_options(value, engine):
    if not value:
        return None
    from katrain.core.constants import AI_OPTION_VALUES

    if not isinstance(value, dict):
        raise ControlError("Invalid game options")
    program, strength, rank, threshold = (value.get(k) for k in ("program", "strength", "rank", "threshold"))
    if strength in (*STYLES, "pro"):
        if program != "katrain" or strength not in supported_styles(engine):
            raise ControlError("Unavailable KaTrain strategy. Historical Pro requires the Human SL model.")
        if strength == "pro" and (not isinstance(rank, str) or not re.fullmatch("[0-9]{4}", rank)
                                  or int(rank) not in AI_OPTION_VALUES["pro_year"]):
            raise ControlError("Select a supported professional year")
    elif program not in ("katago", "katrain") or strength not in ("full", "limited", "rank", "human"):
        raise ControlError("Unsupported opponent options")
    if threshold is not None and (program != "katrain" or type(threshold) not in (float, int) or not 0 <= threshold <= 100):
        raise ControlError("Teaching requires KaTrain and a threshold from 0 to 100")
    if strength in ("rank", "human"):
        if not isinstance(rank, str) or not re.fullmatch(r"(?:[1-9]|1[0-9]|20)k|[1-9]d", rank):
            raise ControlError("Enter a rank from 20k through 9d")
        kyu = 1 - rank_number(rank)
        if strength == "rank" and (program != "katrain" or kyu not in dict(AI_OPTION_VALUES["kyu_rank"])):
            strength = "human"
        if strength == "human" and "-human-model" not in (getattr(engine, "command", None) or []):
            raise ControlError("This rank needs the Human SL model. Start the updated local companion after installing Human SL from the desktop guide.")
    options = dict(program=program, strength=strength, rank=rank, threshold=threshold)
    if "teaching" in value:
        if value["teaching"] not in ("interactive", "feedback", "review"):
            raise ControlError("Invalid teaching behavior")
        options["teaching"] = value["teaching"]
    return options


def analysis_options(value):
    if (not isinstance(value, dict) or type(value.get("visits")) is not int
            or value["visits"] not in (64, 160, 400) or type(value.get("after_each")) is not bool):
        raise ControlError("Invalid analysis options")
    return value["visits"], value["after_each"]


def teaching_decision(loss, threshold, original_loss):
    if loss is None or not math.isfinite(loss):
        return "unavailable"
    if original_loss is None:
        return "keep" if loss <= threshold else "flag"
    return "keep" if loss < original_loss else "retry"


def _desktop_recorded(value):
    try:
        return json.loads(value).get("recordOrigin") == "smartgo-desktop"
    except (ValueError, TypeError, AttributeError):
        return False


OPPONENT_SPEEDS = {
    "VERY_FAST": (16, 0.35),
    "FAST": (32, 0.75),
    "BALANCED": (64, 2.0),
    "DEEP": (400, 8.0),
}


class TouchPlay:
    def __init__(self, app):
        self.evaluation_revision = 0
        self.app = app
        self.options = None
        self.visits = 64
        self.after_each = False
        self.cache = OrderedDict()
        self.failed = set()
        self.job = None
        self.attempt = None
        self.original = None
        self.original_loss = None
        self.teaching_visits = 64
        self.feedback = {}
        self.message = ""
        self.issue = ""
        self.ai_blocked = None
        self.manual = None
        self.opponent_speed = None
        self.opponent_budget = None

    def reset(self, options):
        app = self.app
        self.__init__(app)
        self.options = options

    def configure(self, value):
        self.visits, self.after_each = analysis_options(value)

    def key(self, node, visits, profile=None, max_time=None):
        engine = self.app.engine
        history = tuple((tuple(n.moves), tuple(n.placements)) for n in node.nodes_from_root)
        return (id(engine), engine.query_generation, node.board_size, str(node.ruleset), node.komi,
                node.initial_player, node.next_player, history, visits, profile, max_time)

    def result(self, node, visits=None, profile=None, max_time=None):
        return self.cache.get(self.key(node, self.visits if visits is None else visits, profile, max_time))

    def request(self, node, visits, profile=None, max_time=None, opponent=False):
        key = self.key(node, visits, profile, max_time)
        if key in self.cache or key in self.failed or self.job:
            return
        marker = object()
        self.job = (marker, key, time.monotonic())

        def apply_result(result, partial):
            if partial or not self.job or self.job[0] is not marker:
                return
            if result.get("rootInfo", {}).get("visits", 0) <= 0:
                return apply_error(result)
            if self.options and self.options["strength"] == "simple":
                node.set_analysis(deepcopy(result))
            for candidate in result.get("moveInfos", []):
                candidate.pop("ownership", None)
            winrate = result["rootInfo"].get("winrate")
            if profile is None and isinstance(winrate, (int, float)) and 0 <= winrate <= 1:
                node.smartgo_winrate = winrate
                summary = {
                    "engine": "KaTrain · KataGo",
                    "moveInfos": [{k: d[k] for k in ("move", "prior", "order", "scoreLead", "winrate", "visits", "pv") if k in d}
                                  if i < 5 else {k: d[k] for k in ("move", "prior", "order", "scoreLead") if k in d}
                                  for i, d in enumerate(result.get("moveInfos", []))],
                    "rootInfo": result["rootInfo"],
                    "settings": {"maxVisits": visits, "komi": node.komi, "rules": str(node.ruleset),
                                 "reportAnalysisWinratesAs": "BLACK"},
                    "recordOrigin": "smartgo-desktop",
                }
                model = result.get("model") or getattr(self.app.engine, "config", {}).get("model")
                if model:
                    from pathlib import Path
                    summary["model"] = Path(model).name
                old = node.get_list_property("IZISAI", [])
                retained = [value for value in old if not _desktop_recorded(value)]
                node.set_property("IZISAI", retained + [json.dumps(summary, ensure_ascii=False)])
                self.evaluation_revision += 1
            self.cache[key] = result
            while len(self.cache) > 32:
                self.cache.popitem(last=False)
            self.job = None
            if profile is None and visits == self.visits and node is self.app.game.current_node:
                self.publish_analysis(node, result)

        def apply_error(_result):
            if self.job and self.job[0] is marker:
                self.failed.add(key)
                self.issue = "Analysis unavailable. Check the engine and retry."
                self.job = None

        overrides = {"humanSLProfile": profile, "ignorePreRootHistory": False} if profile else {}
        if max_time is not None:
            overrides["maxTime"] = max_time
        try:
            self.app.engine.request_analysis(node, callback=lambda result, partial: self.app("touch_analysis", apply_result, result, partial),
                                             error_callback=lambda result: self.app("touch_analysis", apply_error, result), visits=visits,
                                             report_every=None, ownership=True, smartgo=True,
                                             priority=10 if opponent else 0, extra_settings=overrides)
        except Exception:
            apply_error(None)

    def publish_analysis(self, node, result):
        node.set_analysis(deepcopy(result))
        redraw = getattr(self.app, "update_state", None)
        if redraw:
            redraw()

    def expire_job(self):
        if self.job and (self.job[1][1] != self.app.engine.query_generation or time.monotonic() - self.job[2] > 90):
            self.failed.add(self.job[1])
            self.job = None
            self.issue = "Analysis interrupted or timed out. Retry explicitly."

    def tick(self, ready):
        game = self.app.game
        node = game.current_node
        self.expire_job()
        if game.end_result:
            return
        if self.attempt:
            self.evaluate(node)
            return
        if self.original is not None:
            return
        if ready and self.app.next_player_info.ai:
            if self.ai_blocked is node or node.move and node.move.is_pass and node.parent.move and node.parent.move.is_pass:
                return
            strength = self.options["strength"]
            prefix = {"human": "rank_", "pro": "proyear_"}.get(strength)
            profile = prefix + self.options["rank"] if prefix else None
            if self.opponent_budget is None or self.opponent_budget[0] is not node:
                if self.job:
                    return
                visits, max_time = OPPONENT_SPEEDS.get(self.opponent_speed,
                    ({"human": 2, "pro": 2, "limited": 16}.get(strength, 64), None))
                self.opponent_budget = node, visits, max_time
            _, visits, max_time = self.opponent_budget
            result = self.result(node, visits, profile, max_time)
            if result is None:
                self.request(node, visits, profile, max_time, opponent=True)
                return
            try:
                self.play_ai(game, node, result, profile)
            except Exception:
                self.ai_blocked = node
                self.issue = "Selected opponent could not produce a legal move. Check the engine and retry."

            return
        if self.opponent_budget and self.opponent_budget[0] is not node:
            self.opponent_budget = None
        if self.manual is node:
            self.request(node, self.visits)
        if ready and (self.after_each and node.parent or self.options["threshold"] is not None and self.app.next_player_info.human):
            self.request(node, self.visits)

    def play_ai(self, game, node, result, profile):
        from katrain.core.ai import generate_ai_move
        from katrain.core.constants import AI_RANK
        from katrain.core.game import Move

        size = node.board_size[0]
        if profile:
            policy = result.get("humanPolicy")
            if not policy or len(policy) != size * size + 1:
                raise ValueError("Human policy unavailable")
            # HumanStyleStrategy waits on a second engine query. Sample the already completed profile instead.
            from katrain.core.utils import weighted_selection_without_replacement
            choices = [(i, p) for i, p in enumerate(policy) if math.isfinite(p) and p > 0]
            index = weighted_selection_without_replacement(choices, 1)[0][0]
            move = Move(None if index == size * size else (index % size, size - 1 - index // size), player=node.next_player)
            game.play(move, analyze=False, expected_node=node)
        elif self.options["strength"] in STYLES:
            style = self.options["strength"]
            strategy = STYLES[style]
            if style != "simple" or not node.analysis_complete:
                node.set_analysis(deepcopy(result))
            if not node.analysis_complete or (style == "simple" and
                    not any("ownership" in c for c in node.candidate_moves)):
                raise ValueError("Incomplete analysis for selected strategy")
            generate_ai_move(game, strategy, self.app.config(f"ai/{strategy}"))
        elif self.options["strength"] == "rank":
            policy = result.get("policy")
            if not policy or len(policy) != size * size + 1 or not isinstance(result.get("moveInfos"), list):
                raise ValueError("KaTrain rank analysis unavailable")
            # The KaTrain strategy reads the node's analysis. Copy because it annotates candidate data.
            node.set_analysis(copy.deepcopy(result))
            kyu = 1 - rank_number(self.options["rank"])
            generate_ai_move(game, AI_RANK, {**self.app.config(f"ai/{AI_RANK}"), "kyu_rank": kyu})
        else:
            candidates = sorted(result["moveInfos"], key=lambda m: m.get("order", 999))
            if not candidates:
                raise ValueError("No candidates")
            from katrain.core.game import IllegalMoveException

            for entry in candidates:
                try:
                    game.play(Move.from_gtp(entry["move"], player=node.next_player), analyze=False, expected_node=node)
                    return
                except (ValueError, IllegalMoveException):
                    continue
            raise ValueError("No legal candidate")

    def propose(self, node, move, captures=()):
        from katrain.core.game_node import GameNode

        if self.attempt or self.original and move == self.original.move:
            return False
        child = GameNode(parent=node, move=move)
        node.children.remove(child)
        child.smartgo_captures = frozenset(captures)
        self.attempt = child
        if self.original is None:
            self.teaching_visits = self.visits
        self.feedback = {}
        self.message = ""
        return True

    def matches(self, candidate, *, stable=True):
        """Accept the placement with any subset of its authorized prisoners removed."""
        move = candidate.move
        observed = self.app.izis.observed
        if observed is None or not self.app.board_link.active:
            return False
        if time.monotonic() - self.app.board_link.received > 30:
            return False
        target = self.app.izis.target
        additions = {point: c for point, c in observed.items() if target.get(point) != c}
        removed = target.keys() - observed.keys()
        if additions != {move.coords: move.player} or not removed <= candidate.smartgo_captures:
            return False
        return not stable or time.monotonic() - self.app.board_link.changed >= 0.6

    def evaluate(self, node):
        candidate = self.attempt
        if candidate.parent is not node:
            self.attempt = None
            return
        self.request(node, self.teaching_visits)
        if self.result(node, self.teaching_visits) is not None:
            self.request(candidate, self.teaching_visits)
        feedback = self.options.get("teaching") == "feedback"
        if any(self.key(n, self.teaching_visits) in self.failed for n in (node, candidate)):
            if feedback and self.matches(candidate, stable=False):
                if self.matches(candidate):
                    self.commit(node, candidate)
                    self.feedback = dict(kind="none")
                    self.message = "No evaluation available for that move."
                return
            self.attempt = None
            if self.original is None:
                self.original = candidate
            self.feedback = dict(kind="restore")
            self.message = "Move evaluation unavailable. Restore and confirm your placement to retry, or choose Keep my move."
            return
        parent_result, result = self.result(node, self.teaching_visits), self.result(candidate, self.teaching_visits)
        if parent_result is None or result is None:
            return
        # KaTrain's move-loss calculation expects black-perspective root scores.
        if not all(type(r["rootInfo"].get("scoreLead")) in (float, int) for r in (parent_result, result)):
            loss = None
        else:
            node.analysis["root"] = parent_result["rootInfo"]
            candidate.analysis["root"] = result["rootInfo"]
            loss = candidate.points_lost
        decision = teaching_decision(loss, self.options["threshold"], self.original_loss)
        explanation = ""
        detail = {}
        if decision == "flag":
            detail = dict(kind="loss", move=candidate.move.gtp(), loss=loss)
            explanation = f"{candidate.move.gtp()} lost about {loss:.1f} points."
            before, after = parent_result["rootInfo"].get("winrate"), result["rootInfo"].get("winrate")
            if all(isinstance(v, (int, float)) for v in (before, after)):
                detail["change"] = (after-before) * (100 if candidate.player == "B" else -100)
                explanation += f" Win chance {detail['change']:+.1f} pp."
            moves = sorted(parent_result.get("moveInfos", []), key=lambda m: m.get("order", 999))
            if moves:
                variation = moves[0].get("pv") or [moves[0]["move"]]
                detail["line"] = " → ".join(variation[:4])
                explanation += " Suggested: " + detail["line"]
        if feedback:
            decision = "keep"
        if decision == "keep" and self.matches(candidate, stable=False) and not self.matches(candidate):
            return  # Capture removals can still be settling.
        self.attempt = None
        if decision == "keep" and self.matches(candidate):
            self.commit(node, candidate)
            if explanation:
                self.feedback = detail
                self.message = explanation
        elif decision == "flag":
            self.original, self.original_loss = candidate, loss
            self.feedback = dict(detail, retry=True)
            self.message = explanation + " Try another move."
        elif decision == "retry":
            self.feedback = dict(kind="retry", move=candidate.move.gtp(), original=self.original.move.gtp())
            self.message = f"{candidate.move.gtp()} did not improve on {self.original.move.gtp()}. Try another move."
        elif decision == "unavailable":
            if self.original is None:
                self.original = candidate
            self.feedback = dict(kind="estimate")
            self.message = "Score estimate unavailable. Try another move or choose Keep my move."
        else:
            self.feedback = dict(kind="changed")
            self.message = "Board changed during evaluation. Restore the accepted board and place your move again."

    def commit(self, node, candidate):
        if candidate.parent is not node or not self.matches(candidate):
            raise ControlError("Restore the original placement before keeping it")
        played = self.app.game.play(candidate.move, analyze=False, expected_node=node)
        result = self.result(candidate, self.teaching_visits)
        if played is not None and result is not None:
            self.publish_analysis(played, result)
            if candidate.get_list_property("IZISAI", []):
                played.set_property("IZISAI", candidate.get_list_property("IZISAI", []))
            if played.points_lost is not None:
                played.smartgo_loss = played.points_lost
        self.attempt = self.original = self.original_loss = None
        self.feedback = {}
        self.message = self.issue = ""
