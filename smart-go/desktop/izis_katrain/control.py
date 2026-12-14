"""Opt-in TLS touchscreen API; all game work runs in KaTrain's message queue."""

from collections import OrderedDict
from concurrent.futures import Future, TimeoutError
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import math
import re
import os
from pathlib import Path
import secrets
import socket
import ssl
import subprocess
import sys
import threading
import time
import uuid


from .rules import passed_twice, score_position

def atomic_json(path, value):
    path = Path(path)
    temporary = path.with_suffix(".tmp")
    with open(temporary, "w", encoding="utf-8") as stream:
        os.chmod(temporary, 0o600)
        json.dump(value, stream, allow_nan=False)
        stream.flush()
        os.fsync(stream.fileno())
    os.replace(temporary, path)
    if os.name == "nt":  # Windows cannot open a directory for fsync.
        return
    descriptor = os.open(path.parent, os.O_RDONLY)
    try:
        os.fsync(descriptor)
    finally:
        os.close(descriptor)


def prepare_pairing(directory):
    directory = Path(directory)
    directory.mkdir(mode=0o700, parents=True, exist_ok=True)
    directory.chmod(0o700)
    cert, key, config = (directory / name for name in ("cert.pem", "key.pem", "pairing.json"))
    if not config.exists():
        # Never replace an existing identity silently after partial setup.
        if cert.exists() != key.exists():
            raise ValueError("Incomplete pairing identity. Restore the matching certificate and key from backup.")
        if not cert.exists():
            subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:3072", "-nodes",
                            "-keyout", str(key), "-out", str(cert), "-days", "3650",
                            "-subj", "/CN=Izis Desktop"], check=True, capture_output=True)
            if os.name == "nt":
                # Python's Windows mode 0700 includes Administrators. Limit the key to this user and SYSTEM.
                sid = subprocess.check_output(["whoami", "/user", "/fo", "csv", "/nh"], text=True).strip().split(",")[-1].strip('"')
                subprocess.run(["icacls", str(key), "/inheritance:r", "/grant:r", f"*{sid}:F", "*S-1-5-18:F"],
                               check=True, capture_output=True)
        der = ssl.PEM_cert_to_DER_cert(cert.read_text())
        atomic_json(config, {"token": secrets.token_urlsafe(32),
                             "fingerprint": hashlib.sha256(der).hexdigest()})
    if os.name != "nt":
        key.chmod(0o600)
        config.chmod(0o600)
    identity = json.loads(config.read_text())
    if not isinstance(identity.get("token"), str) or not re.fullmatch(r"[A-Za-z0-9_-]{40,80}", identity["token"]):
        raise ValueError("Invalid pairing token. Restore the original pairing file.")
    der = ssl.PEM_cert_to_DER_cert(cert.read_text())
    if identity["fingerprint"] != hashlib.sha256(der).hexdigest():
        raise ValueError("Restore the original matching certificate and pairing file")
    return identity


class ControlError(Exception):
    pass


class DesktopSession:
    """One controller lease, revision checks, idempotent commands and durable SGFs."""

    def __init__(self, app, directory):
        self.app = app
        self.directory = Path(directory) / "games"
        self.directory.mkdir(parents=True, exist_ok=True)
        self.epoch = uuid.uuid4().hex
        self.owner = None
        self.expires = 0
        self.cache = OrderedDict()
        self.game = None
        self.game_id = None
        self.revision = 0
        self.signature = None
        self.last_analysis = None
        self.review = False
        self.final_score = None
        self.legacy_analysis = None
        self.save_error = False
        self.test_status = "Not requested"
        self.test_started = 0
        self.study_jobs = {}
        self.warming = None
        from .play import TouchPlay
        self.play = TouchPlay(app)

    @property
    def leased(self):
        return self.owner is not None and time.monotonic() < self.expires

    def saved_path(self, identifier):
        if (not isinstance(identifier, str) or len(identifier) != 32
                or any(c not in "0123456789abcdef" for c in identifier)):
            raise ControlError("Invalid saved game")
        return self.directory / f"{identifier}.json"

    @staticmethod
    def winrate_history(node):
        return {n.depth: n.smartgo_winrate for n in node.nodes_from_root if hasattr(n, "smartgo_winrate")}

    def capture(self):
        game = self.app.game
        if game is not self.game:
            self.game, self.game_id = game, uuid.uuid4().hex
            self.signature = None
            self.final_score = None
            self.legacy_analysis = None
        node = game.current_node
        path = []
        cursor = node
        while cursor.parent:
            path.append(cursor.parent.ordered_children.index(cursor))
            cursor = cursor.parent
        path.reverse()
        signature = (id(game), tuple(path), game.end_result, self.play.evaluation_revision,
                     self.play.visits, self.play.after_each, self.play.opponent_speed)
        self.last_analysis = getattr(self.app.engine, "last_analysis_response", None)
        if signature != self.signature:
            if not self.review:
                game.update_root_properties()
                if not game.end_result:
                    game.root.properties.pop("RE", None)
            record = {
                "id": self.game_id, "sgf": game.root.sgf(), "path": path,
                "result": game.end_result, "size": game.board_size[0], "handicap": int(game.root.handicap), "updated": time.time(),
                "winrate_history": self.winrate_history(node),
                "players": {c: {"player_type": p.player_type, "player_subtype": p.player_subtype}
                            for c, p in self.app.players_info.items()},
            }
            if self.legacy_analysis is not None:
                record["legacy_analysis"] = self.legacy_analysis
            if self.final_score is not None:
                record["score"] = self.final_score
            if self.play.options:
                record["smartgo"] = self.play.options
                record["opponent_speed"] = self.play.opponent_speed
                record["analysis_options"] = {"visits": self.play.visits, "after_each": self.play.after_each}
            try:
                if not self.review:
                    atomic_json(self.directory / f"{self.game_id}.json", record)
            except OSError:
                self.save_error = True
                raise ControlError("Autosave failed; free desktop storage before continuing") from None
            self.save_error = False
            # A speed-only autosave must not invalidate physical guidance or pending moves.
            if self.signature is None or self.signature[:-1] != signature[:-1]:
                self.revision += 1
            self.signature = signature
        return json.loads((self.directory / f"{self.game_id}.json").read_text())

    def quality(self, node):
        if not self.play.options or self.play.options.get("teaching") == "review":
            return []
        marks = {}
        for step in node.nodes_from_root:
            if step.move and step.move.coords:
                marks[step.move.coords] = getattr(step, "smartgo_loss", 0)
        return [[x, y, loss] for (x, y), loss in marks.items() if loss >= .5]

    def state(self):
        record = self.capture()
        self.app.izis.refresh()
        state = self.app.izis.state()
        node = self.app.game.current_node
        engine = self.app.engine
        alive = bool(engine and getattr(engine, "check_alive", lambda: False)())
        if self.test_status == "Analyzing" and time.monotonic() - self.test_started > 90:
            self.test_status = "Timed out; retry explicitly"
        self.play.expire_job()
        prisoners = getattr(self.app.game, "prisoner_count", {})
        from .play import supported_styles
        state.update(
            game_rules=str(node.ruleset), komi=node.komi, two_passes=passed_twice(node),
            captures_black=prisoners.get("W", 0), captures_white=prisoners.get("B", 0),
            last_captures=[s.coords for s in getattr(self.app.game, "last_capture", ())],
            # The Android client uses this to enable position analysis, including for older saved games.
            smartgo_active=True,
            analysis_visits=self.play.visits, opponent_speed=self.play.opponent_speed,
            position_analysis=self.play.result(node) if self.play.options or self.play.manual is node else None,
            winrate_history=self.winrate_history(node),
            quality=self.quality(node),
            teaching_message=self.play.message or ("Evaluating your move…" if self.play.attempt else ""),
            teaching_feedback=self.play.feedback if self.play.message else {},
            teaching_evaluating=self.play.attempt is not None,
            teaching_attempt=self.play.attempt.move.gtp() if self.play.attempt else None,
            teaching_captures=sorted(getattr(self.play.attempt or self.play.original, "smartgo_captures", ())),
            teaching_original=self.play.original.move.gtp() if self.play.original else None,
            teaching_mistake=bool(self.play.original_loss is not None and not self.play.attempt),
            teaching_keep_ready=bool(self.play.original is not None and not self.play.attempt and self.play.matches(self.play.original)),
            analysis_issue=self.play.issue,
            protocol=1, controller_epoch=self.epoch, game_id=self.game_id, revision=self.revision, record=record,
            computer=True, katrain=True, engine=alive,
            analysis="ready" if alive and self.last_analysis is not None else "unverified",
            current_analysis_complete=node.analysis_complete,
            last_analysis=self.last_analysis, result=self.app.game.end_result,
            test_analysis=self.test_status,
            policy=node.policy, candidate_details=[{k: v for k, v in move.items() if k != "ownership"}
                                                  for move in node.candidate_moves[:10]],
            physical=[[x, y, c] for (x, y), c in (self.app.izis.observed or {}).items()],
            physical_available=self.app.izis.observed is not None,
            observation_stable=(hasattr(self.app.board_link, "changed") and self.app.board_link.active
                and time.monotonic() - self.app.board_link.changed >= 0.6
                and time.monotonic() - self.app.board_link.received <= 30),
            controller="touchscreen" if self.leased else "desktop", review=self.review,
            capabilities={"styles": supported_styles(engine), "teaching_modes": True, "fixed_handicap": True, "smartgo_v04": True, "smartgo_v05": True, "undo_to": True, "human_model": "-human-model" in (getattr(engine, "command", None) or []), "teaching": True, "opponent_speed": bool(self.play.options), "sizes": [9, 13, 19],
                          "difficulty": ["ai:default", "ai:rank"], "thresholds": True},
            thresholds=self.app.config("trainer/eval_thresholds"),
        )
        return state

    def execute(self, request):
        client, request_id, op = (request.get(k) for k in ("client", "id", "op"))
        if not all(isinstance(v, str) and 1 <= len(v) <= 80 for v in (client, request_id, op)):
            raise ControlError("Invalid command envelope")
        key = (client, request_id)
        if key in self.cache:
            original, result = self.cache[key]
            if original != request:
                raise ControlError("Request ID reused with different content")
            return result
        if op == "study_capabilities":
            engine = self.app.engine
            local = engine.config.get("backend", "local") == "local"
            if local and not engine.check_alive():
                raise ControlError("KataGo failed to start. Check the engine and model on the computer.")
            if local and getattr(engine, "last_analysis_response", None) is None:
                generation = engine.query_generation
                if self.warming != generation:
                    self.warming = generation

                    def ready(result, partial=False):
                        if not partial and result.get("rootInfo", {}).get("visits", 0):
                            engine.last_analysis_response = time.time()

                    engine.send_query(dict(boardXSize=9, boardYSize=9, moves=[], rules="japanese",
                                           komi=6.5, maxVisits=2, priority=engine.base_priority + 1), ready, None)
                return {"local": True, "starting": True}
            return {"local": local, "human_model": local and "-human-model" in (engine.command or []),
                    "version": "0.9.2"}
        if op in ("study_analyze", "study_poll", "study_cancel"):
            return self.study_analysis(op, client, request)
        self.capture()
        if op == "acquire":
            if self.leased and client != self.owner:
                raise ControlError("Another touchscreen controls this session")
            self.owner, self.expires = client, time.monotonic() + 20
            self.app.disabled = True
        elif op not in ("status", "library", "delete_game"):
            if not self.leased or self.owner != client:
                raise ControlError("Acquire control before changing this game")
            self.expires = time.monotonic() + 20
        elif self.leased and self.owner == client:
            self.expires = time.monotonic() + 20
        if op in ("status", "acquire"):
            return self.state()
        if op == "library":
            return {"games": [json.loads(p.read_text()) for p in sorted(self.directory.glob("*.json"))]}
        if op == "delete_game":
            if self.leased and self.owner != client:
                raise ControlError("Another touchscreen controls this session")
            identifier = request.get("saved_id")
            path = self.saved_path(identifier)
            if identifier == self.game_id:
                raise ControlError("Open a different game on the computer before deleting this one")
            try:
                path.unlink(missing_ok=True)
            except OSError:
                raise ControlError("Unable to delete the desktop game") from None
            return {"deleted": True}
        if op == "observe":
            if request.get("controller_epoch") != self.epoch:
                raise ControlError("Controller changed; reconnect")
            try:
                self.app.board_link.observe(request.get("physical"), request.get("stream"), request.get("sequence"))
                if self.play.options and "analysis_options" in request:
                    self.play.configure(request["analysis_options"])
            except ValueError as exc:
                raise ControlError(str(exc)) from None
            self.app.izis.refresh()
            return self.state()
        if op == "physical_proposal":
            result = self.physical_proposal(request)
            self.cache[key] = (json.loads(json.dumps(request)), result)
            while len(self.cache) > 256:
                self.cache.popitem(last=False)
            return result
        if op == "release":
            self.app.board_link.close()
            self.owner = None
            self.app.disabled = False
        elif op == "connect_board":
            self.app.board_link.start()
        elif op == "opponent_speed":
            from .play import OPPONENT_SPEEDS

            preset = request.get("preset")
            if (not self.leased or self.owner != client or self.review or self.app.game.end_result
                    or not self.play.options or not isinstance(preset, str)
                    or preset not in OPPONENT_SPEEDS or request.get("game_id") != self.game_id
                    or request.get("controller_epoch") != self.epoch):
                raise ControlError("Refresh the active IZIS Open Go game before changing playing speed")
            self.play.opponent_speed = preset
        elif op in ("analyze", "keep_move"):
            node = self.app.game.current_node
            if ((self.review or self.app.game.end_result) and op == "keep_move"
                    or request.get("game_id") != self.game_id or request.get("revision") != self.revision
                    or request.get("controller_epoch") != self.epoch):
                raise ControlError("Refresh the active game before retrying")
            if op == "keep_move":
                self.app.izis.refresh()
                if not self.play.original or self.play.attempt:
                    raise ControlError("No flagged move ready to keep")
                grid = request.get("physical")
                size = node.board_size[0]
                offset = (19 - size) // 2
                if (not isinstance(grid, list) or len(grid) != 361
                        or any(type(v) is not int or v not in (0, 1, 2) for v in grid)):
                    raise ControlError("A complete 361-position snapshot is required")
                physical = {(i % 19 - offset, i // 19 - offset): "BW"[v - 1] for i, v in enumerate(grid) if v}
                if self.app.izis.observed != physical:
                    raise ControlError("Wait for desktop sensor synchronization")
                self.play.commit(node, self.play.original)
            else:
                self.play.configure(request)
                self.play.failed.clear()
                self.play.ai_blocked = None
                self.play.issue = ""
                self.play.manual = node
                self.play.request(node, self.play.visits)
        elif op == "suggest":
            if self.review or self.app.game.end_result or not self.app.izis.ready:
                raise ControlError("Suggestions require a synchronized active game")
            node = self.app.game.current_node
            if not node.analysis_complete:
                node.analyze(self.app.engine)
        elif op == "test_analysis":
            if self.test_status == "Analyzing":
                raise ControlError("Test analysis already running")
            self.test_status, self.test_started = "Analyzing", time.monotonic()
            def completed(result, partial):
                if not partial and result.get("rootInfo", {}).get("visits", 0) > 0:
                    self.last_analysis = time.time()
                    self.test_status = "Successful analysis response"
            def rejected(_result):
                self.test_status = "Analysis rejected by backend; inspect engine status"
            self.app.engine.request_analysis(self.app.game.current_node, callback=completed,
                                             error_callback=rejected, visits=2, **({"smartgo": True} if self.play.options else {}))
        else:
            if request.get("revision") != self.revision or request.get("game_id") != self.game_id:
                raise ControlError("Game changed; refresh before retrying")
            self.app.izis.refresh()
            if op == "new":
                link = self.app.board_link
                if getattr(link, "active", True):
                    physical, received, _, _ = link.read()
                    if physical is None or time.monotonic() - received > 30:
                        raise ControlError("Wait for fresh board sensors before starting a new game")
                    if physical:
                        raise ControlError("Clear the board to start a new game")
            elif op not in ("resign", "finish", "resume", "review", "previous", "next") and not self.app.izis.ready:
                raise ControlError("Resolve physical-board correction before changing the game")
            if self.play.attempt or self.play.original:
                if op not in ("new", "resume", "review", "resign", "finish"):
                    raise ControlError("Resolve the teaching move first")
            self.apply(op, request)
            if op in ("resign", "finish"):
                self.play.attempt = self.play.original = None
                self.play.message = ""
        self.app.izis.refresh()
        result = self.state()
        self.cache[key] = (json.loads(json.dumps(request)), result)
        while len(self.cache) > 256:
            self.cache.popitem(last=False)
        return result

    def study_analysis(self, op, client, request):
        engine = self.app.engine
        if engine.config.get("backend", "local") != "local":
            raise ControlError("Start the desktop companion with its local KataGo backend")
        now = time.monotonic()
        for key, job in list(self.study_jobs.items()):
            if now - job["started"] > 100:
                engine.terminate_query(job["id"])
                del self.study_jobs[key]
        identifier = request.get("job")
        if not isinstance(identifier, str) or not re.fullmatch(r"[a-f0-9-]{36}", identifier):
            raise ControlError("Invalid study analysis job")
        key = (client, identifier)
        job = self.study_jobs.get(key)
        if op == "study_cancel":
            if job:
                engine.terminate_query(job["id"])
                del self.study_jobs[key]
            return {"cancelled": True}
        if op == "study_poll":
            if not job:
                raise ControlError("Study analysis expired; retry")
            response = job.get("response")
            if response is None:
                return {"pending": True}
            del self.study_jobs[key]
            return response
        if job:
            return {"pending": True}
        if len(self.study_jobs) >= 4 or any(owner == client for owner, _ in self.study_jobs):
            raise ControlError("Wait for pending study analysis before starting another")
        query = request.get("query")
        if not isinstance(query, dict):
            raise ControlError("Missing study position")
        size = query.get("boardXSize")
        visits = query.get("maxVisits")
        komi = query.get("komi")
        rules = query.get("rules")
        if (type(size) is not int or not 2 <= size <= 25 or size != query.get("boardYSize")
                or type(visits) is not int or not 1 <= visits <= 1000
                or type(komi) not in (int, float) or not math.isfinite(komi) or abs(komi) > 1000
                or rules not in ("japanese", "korean", "aga", "chinese-ogs", "tromp-taylor", "new-zealand")
                or query.get("initialPlayer") not in ("B", "W")):
            raise ControlError("Unsupported study position")
        stones, moves = query.get("initialStones"), query.get("moves")
        if not isinstance(stones, list) or not isinstance(moves, list) or len(stones) > size * size or len(moves) > 1500:
            raise ControlError("Invalid study position history")
        columns = "ABCDEFGHJKLMNOPQRSTUVWXYZ"[:size]
        for index, record in enumerate(stones + moves):
            if not isinstance(record, list) or len(record) != 2 or record[0] not in ("B", "W") or not isinstance(record[1], str):
                raise ControlError("Invalid study move")
            point = record[1]
            if index >= len(stones) and point == "pass":
                continue
            if not re.fullmatch(rf"[{columns}][1-9][0-9]?", point) or int(point[1:]) > size:
                raise ControlError("Invalid study coordinate")
        region = query.get("region")
        restrictions = {}
        if region is not None:
            if (not isinstance(region, list) or len(region) != 4 or
                    any(type(v) is not int or not 0 <= v < size for v in region) or
                    region[0] > region[1] or region[2] > region[3]):
                raise ControlError("Invalid analysis region")
            # Same depth-one exclusions as KataGoEngine.request_analysis(region_of_interest).
            from katrain.core.game import Move
            left, right, bottom, top = region
            outside = [Move((x, y)).gtp() for x in range(size) for y in range(size)
                       if not (left <= x <= right and bottom <= y <= top)]
            restrictions["avoidMoves"] = [dict(player=c, moves=outside, untilDepth=1) for c in "BW"]
        rank = request.get("query", {}).get("humanRank")
        from .play import OPPONENT_SPEEDS

        opponent = query.get("opponentMove", False)
        max_time = query.get("opponentMaxTime", 30)
        if type(opponent) is not bool or "opponentMaxTime" in query and (
                not opponent or type(max_time) not in (int, float) or (visits, max_time) not in OPPONENT_SPEEDS.values()):
            raise ControlError("Invalid opponent search budget")
        overrides = {"reportAnalysisWinratesAs": "BLACK", "maxTime": max_time, "wideRootNoise": 0}
        if rank is not None:
            if not isinstance(rank, str) or not re.fullmatch(r"(?:[1-9]|1[0-9]|20)k|[1-9]d", rank):
                raise ControlError("Invalid KataGo human rank")
            if "-human-model" not in (engine.command or []):
                raise ControlError("KataGo Human SL model is unavailable on the companion")
            overrides["humanSLProfile"] = "rank_" + rank
        query_id = f"study:{uuid.uuid4().hex}"
        job = {"started": now, "id": query_id}
        self.study_jobs[key] = job

        def finish(result, partial=False):
            if partial:
                return
            if result.get("rootInfo", {}).get("visits", 0) <= 0:
                job["response"] = {"error": "KataGo rejected this study position or profile"}
                return
            for candidate in result.get("moveInfos", []):
                candidate.pop("ownership", None)
            if region is not None:
                result["region"] = region
                result.pop("policy", None)
                result.pop("ownership", None)
            result["providerEngine"] = "KataGo"
            command = engine.command or []
            if "-model" in command:
                result["model"] = Path(command[command.index("-model") + 1]).name
            if rank is not None:
                result["humanRank"] = rank
            job["response"] = {"result": result}

        try:
            engine.send_query(dict(id=query_id, rules=rules, komi=komi, maxVisits=visits, boardXSize=size, boardYSize=size,
                                   priority=getattr(engine, "base_priority", 0) + 10 if opponent else 0,
                                   initialStones=stones, initialPlayer=query["initialPlayer"], moves=moves,
                                   analyzeTurns=[len(moves)], includePolicy=True, includeOwnership=True,
                                   overrideSettings=overrides, **restrictions), finish, finish)
        except Exception:
            del self.study_jobs[key]
            raise ControlError("Unable to submit position to local KataGo") from None
        return {"pending": True}

    def physical_proposal(self, request):
        """Explicit confirmation on the existing authenticated KaTrain queue."""
        from katrain.core.game import IllegalMoveException, Move

        def rejected(code, reason):
            return dict(self.state(), proposal={"id": request["id"], "accepted": False, "reason": reason, "code": code})

        if (request.get("controller_epoch") != self.epoch or
                request.get("revision") != self.revision or request.get("game_id") != self.game_id):
            return rejected("stale_game", "Stale controller or game; reconcile before proposing")
        game = self.app.game
        node = game.current_node
        if self.review or game.end_result or passed_twice(node) or game.insert_mode or not self.app.next_player_info.human:
            return rejected("wrong_turn", "No active human turn")
        point, color, grid = (request.get(k) for k in ("point", "color", "physical"))
        size = game.board_size[0]
        if (not isinstance(point, list) or len(point) != 2 or
                any(type(v) is not int or not 0 <= v < size for v in point) or color != node.next_player):
            return rejected("invalid_move", "Invalid move or color")
        if (not isinstance(grid, list) or len(grid) != 361 or
                any(type(v) is not int or v not in (0, 1, 2) for v in grid)):
            return rejected("incomplete_board", "A complete 361-position snapshot is required")
        offset = (19 - size) // 2
        physical = {(i % 19 - offset, i // 19 - offset): "BW"[v - 1]
                    for i, v in enumerate(grid) if v}
        target = {s.coords: s.player for s in game.stones}
        additions = {p: c for p, c in physical.items() if target.get(p) != c}
        removed = {p for p, c in target.items() if physical.get(p) != c}
        if additions != {tuple(point): color} or tuple(point) in target:
            return rejected("wrong_stones", "Correct extra, replaced or wrong-color stones")
        link = self.app.board_link
        if hasattr(link, "observe") and (not link.active or link.board != physical or
                time.monotonic() - link.received > 30 or time.monotonic() - link.changed < 0.6):
            return rejected("unstable_board", "Wait for a fresh stable observation")
        move = Move(tuple(point), player=color)
        try:
            with game._lock:
                try:
                    game._validate_move_and_update_chains(move, False)
                    captures = {s.coords for s in game.last_capture}
                    if not removed <= captures:
                        raise IllegalMoveException("Restore unrelated removed stones")
                finally:
                    game._calculate_groups()
            if self.play.options and self.play.options["threshold"] is not None and self.play.options.get("teaching") != "review":
                if not self.play.propose(node, move, captures):
                    return rejected("retry_placement", "Remove the flagged stone and try another move, or choose Keep my move")
                return dict(self.state(), proposal={"id": request["id"], "accepted": False, "reason": ""})
            game.play(move, expected_node=node)
        except IllegalMoveException as exc:
            return rejected("illegal_placement", str(exc))
        if game.current_node is node:
            return rejected("stale_game", "Game changed before acceptance")
        self.app.izis.refresh()
        return dict(self.state(), proposal={"id": request["id"], "accepted": True})

    def set_engine_profile(self, profile):
        if profile not in ("full", "fast"):
            raise ControlError("Unsupported engine profile")
        config = self.app.engine.config
        if config.get("backend", "local") != "local":
            if profile == "fast":
                raise ControlError("Fast Testing requires local KataGo")
            return
        if not hasattr(self, "full_engine_limits"):
            self.full_engine_limits = {k: config[k] for k in ("max_visits", "fast_visits", "max_time")}
        config.update(dict(max_visits=64, fast_visits=32, max_time=1.0) if profile == "fast" else self.full_engine_limits)

    def apply(self, op, request):
        from katrain.core.constants import AI_DEFAULT, AI_RANK, PLAYER_AI, PLAYER_HUMAN, PLAYING_NORMAL, PLAYING_TEACHING
        from katrain.core.game import KaTrainSGF, Move

        app, game = self.app, self.app.game
        if op in ("new", "resume", "review"):
            size = request.get("size", game.board_size[0])
            record = None
            if op != "new":
                path = self.saved_path(request.get("saved_id"))
                if not path.is_file():
                    raise ControlError("Saved game not found")
                record = json.loads(path.read_text())
                size = record["size"]
                if op == "resume" and record["result"]:
                    raise ControlError("Finished games can be reviewed, not resumed")
            if not record and "rules" in request:
                rules, komi = request.get("rules"), request.get("komi")
                if rules not in ("japanese", "chinese") or type(komi) not in (int, float) or not -100 <= komi <= 100:
                    raise ControlError("Choose Japanese or Chinese rules and a valid komi")
            if size not in (9, 13, 19):
                raise ControlError("Unsupported board size")
            handicap = request.get("handicap", 0) if not record else 0
            if type(handicap) is not int or handicap not in (0, *range(2, 10)):
                raise ControlError("Choose an even game or 2–9 fixed black stones")
            color = request.get("color", "B")
            difficulty = request.get("difficulty", AI_DEFAULT)
            mode = request.get("mode", "normal")
            if color not in ("B", "W", "random") or difficulty not in (AI_DEFAULT, "ai:rank", AI_RANK) or mode not in ("normal", "teaching"):
                raise ControlError("Unsupported game options")
            if color == "random":
                color = secrets.choice("BW")
            from .play import game_options, analysis_options
            options = game_options(record.get("smartgo") if record else request.get("smartgo"), app.engine)
            analysis = (record or request).get("analysis_options", {"visits": 64, "after_each": False})
            if options:
                analysis_options(analysis)
            self.set_engine_profile(request.get("engine_profile", "full"))
            self.play.reset(options)
            if options:
                self.play.configure(analysis)
                if record:
                    self.play.opponent_speed = record.get("opponent_speed")
            app.board_link.close()
            app.board_link.size = size
            app._config["game"].update(size=size, handicap=handicap)
            from katrain.core.constants import MODE_ANALYZE, MODE_PLAY
            app.play_mode.mode = MODE_ANALYZE if record else MODE_PLAY
            game_config = app._config["game"]
            old_rules, old_komi = game_config.get("rules"), game_config.get("komi")
            if not record and "rules" in request:
                game_config.update(rules=rules, komi=komi)
            try:
                app._do_new_game(move_tree=KaTrainSGF.parse_sgf(record["sgf"]) if record else None)
                if handicap:
                    app.game.root.set_property("HA", handicap)
                    app.game.root.set_property("PL", "W")
            finally:
                game_config["handicap"] = 0
                if not record and "rules" in request:
                    game_config.update(rules=old_rules, komi=old_komi)
            self.review = op == "review"
            if record:
                node = app.game.root
                for index in record["path"]:
                    node = node.children[index]
                self.legacy_analysis = record.get("legacy_analysis")
                if self.legacy_analysis is None and record.get("winrate_history"):
                    self.legacy_analysis = {"path": record["path"], "winrate_history": record["winrate_history"]}
                for item in app.game.root.nodes_in_tree:
                    for value in item.get_list_property("IZISAI", []):
                        try:
                            data = json.loads(value)
                            winrate = data["rootInfo"]["winrate"]
                            if data.get("recordOrigin") == "smartgo-desktop" and type(winrate) in (int, float) and 0 <= winrate <= 1:
                                item.smartgo_winrate = winrate
                        except (ValueError, KeyError, TypeError):
                            continue
                app.game.set_current_node(node)
                node.end_state = record["result"]
                for c, settings in record["players"].items():
                    app.update_player(c, **settings)
                self.game, self.game_id = app.game, record["id"]
                self.final_score = record.get("score")
                self.signature = None
            else:
                for c in "BW":
                    app.update_player(c, player_type=PLAYER_HUMAN if c == color else PLAYER_AI,
                                      player_subtype=(PLAYING_TEACHING if mode == "teaching" else PLAYING_NORMAL) if c == color else (AI_RANK if options and options["strength"] == "rank" else difficulty))
            # Direct assignment avoids an asynchronous mode toggle racing the next command.
            app.play_mode.mode = MODE_ANALYZE if self.review else MODE_PLAY
            app.board_link.start()
        elif op == "pass":
            if self.review or game.end_result or passed_twice(game.current_node) or not app.next_player_info.human:
                raise ControlError("Pass is only available on your turn in an unfinished game")
            game.play(Move(None, player=game.current_node.next_player))
        elif op == "undo" and not self.review and not game.end_result:
            if "to_depth" not in request:
                app._do_undo("smart")
            else:
                target = request["to_depth"]
                depth = game.current_node.depth
                if type(target) is not int or not 0 <= target < depth:
                    raise ControlError("Choose an earlier move")
                game.undo(depth - target)
        elif op == "resign":
            humans = [c for c, p in app.players_info.items() if p.human]
            if len(humans) != 1 or self.review or game.end_result:
                raise ControlError("No active human-versus-engine game")
            game.current_node.end_state = ("W" if humans[0] == "B" else "B") + "+R"
        elif op == "score":
            if not game.current_node.analysis_complete:
                raise ControlError("Analysis has not finished; scoring unavailable")
            # An estimate is shown separately; never silently record it as an agreed result.
        elif op == "finish" and not self.review:
            result = request.get("result", "")
            if "dead" in request:
                if game.current_node.end_state or not passed_twice(game.current_node) or not app.izis.ready:
                    raise ControlError("Both players must pass and the physical position must match")
                try:
                    self.final_score, result = score_position(game, request["dead"], request.get("neutral", []))
                except ValueError as exc:
                    raise ControlError(str(exc)) from None
            import re
            if not isinstance(result, str) or not re.fullmatch(r"(?:[BW]\+(?:R|[0-9]+(?:\.[0-9]+)?)|0|Void)", result):
                raise ControlError("Enter an agreed SGF result, e.g. B+3.5, W+R or 0")
            game.current_node.end_state = result
        elif op in ("previous", "next") and self.review:
            (game.undo if op == "previous" else game.redo)(1)
        elif op == "thresholds":
            values = request.get("values")
            if (not isinstance(values, list) or len(values) != len(app.config("trainer/eval_thresholds"))
                    or any(type(v) not in (int, float) or not 0 <= v <= 100 for v in values)
                    or values != sorted(values, reverse=True)):
                raise ControlError("Thresholds must be descending finite numbers between 0 and 100")
            app._config["trainer"]["eval_thresholds"] = values
            app.save_config("trainer")
        else:
            raise ControlError("Unsupported command")


def approve_pairing(code):
    try:
        return subprocess.run([sys.executable, "-m", "izis_katrain.pair"], input=code,
                              text=True, timeout=60).returncode == 0
    except subprocess.TimeoutExpired:
        return False


class PairingRequests:
    """Commit before issuing the challenge so neither peer can grind a matching code."""
    def __init__(self, identity):
        self.identity = identity
        self.lock = threading.Lock()
        self.pending = None
        self.next_attempt = 0

    def request(self, data):
        if not self.lock.acquire(False):
            raise ControlError("Busy")
        try:
            now = time.monotonic()
            if "commit" in data:
                if now < self.next_attempt or self.pending and now < self.pending[2]:
                    raise ControlError("Wait before retrying")
                if not re.fullmatch("[a-f0-9]{64}", str(data["commit"])):
                    raise ValueError()
                challenge = secrets.token_hex(32)
                self.pending = (data["commit"], challenge, now + 10)
                self.next_attempt = now + 10
                return {"challenge": challenge}
            if not self.pending or data.get("challenge") != self.pending[1]:
                raise ControlError("Expired")
            commitment, challenge, deadline = self.pending
            self.pending = None
            nonce = data.get("nonce")
            if now >= deadline or not re.fullmatch("[a-f0-9]{64}", str(nonce)):
                raise ControlError("Expired")
            transcript = "IZIS2:" + self.identity["fingerprint"] + ":" + nonce
            if not secrets.compare_digest(hashlib.sha256(transcript.encode()).hexdigest(), commitment):
                raise ControlError("Incorrect commitment")
            digest = hashlib.sha256((transcript + ":" + challenge).encode()).hexdigest()
            code = f"{int(digest[:12], 16) % 100000000:08d}"
            if not approve_pairing(code) or time.monotonic() >= now + 60:
                raise ControlError("Declined or expired")
            return {"token": self.identity["token"]}
        finally:
            self.lock.release()


class ControlServer:
    def __init__(self, app, directory, host="0.0.0.0", port=8767):
        self.app = app
        self.pairing = prepare_pairing(directory)
        self.requests = PairingRequests(self.pairing)
        self.stopped = threading.Event()
        self.slots = threading.BoundedSemaphore(8)
        owner = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *_):
                pass

            def do_POST(self):
                if not owner.slots.acquire(blocking=False):
                    self.send_error(503)
                    return
                try:
                    self.connection.settimeout(5)
                    if self.path not in ("/v1/control", "/v1/pair"):
                        self.respond(404, {"error": "Unsupported endpoint"})
                        return
                    auth = self.headers.get("Authorization", "")
                    if self.path == "/v1/control" and not secrets.compare_digest(auth.encode(), ("Bearer " + owner.pairing["token"]).encode()):
                        self.respond(401, {"error": "Authentication rejected; pair again"})
                        return
                    length = int(self.headers.get("Content-Length", "0"))
                    if not 0 < length <= 16384:
                        self.respond(400, {"error": "Invalid request size"})
                        return
                    request = json.loads(self.rfile.read(length))
                    if not isinstance(request, dict):
                        raise ValueError()
                    if self.path == "/v1/pair":
                        self.respond(200, owner.requests.request(request))
                        return
                    future = Future()
                    owner.app("touch_request", request, future, time.monotonic() + 8)
                    try:
                        result = future.result(timeout=9)
                    except TimeoutError:
                        future.cancel()
                        self.respond(503, {"error": "KaTrain is busy; refresh state before retrying"})
                        return
                    self.respond(200, result)
                except ControlError as exc:
                    self.respond(409, {"error": str(exc)})
                except (ValueError, UnicodeError):
                    self.respond(400, {"error": "Invalid request"})
                except (OSError, TimeoutError):
                    pass
                except Exception:
                    self.respond(503, {"error": "KaTrain unavailable"})
                finally:
                    owner.slots.release()

            def respond(self, code, value):
                body = json.dumps(value, allow_nan=False).encode()
                self.send_response(code)
                self.send_header("Content-Type", "application/json")
                self.send_header("Cache-Control", "no-store")
                self.send_header("Connection", "close")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        context.load_cert_chain(str(Path(directory) / "cert.pem"), str(Path(directory) / "key.pem"))
        class TLSServer(ThreadingHTTPServer):
            daemon_threads = True
            def get_request(self):
                connection, address = super().get_request()
                connection.settimeout(5)
                try:
                    return context.wrap_socket(connection, server_side=True), address
                except Exception:
                    connection.close()
                    raise
        self.http = TLSServer((host, port), Handler)
        self.thread = threading.Thread(target=self.http.serve_forever, daemon=True)
        self.thread.start()
        self.discovery = threading.Thread(target=self.discover, args=(port,), daemon=True)
        self.discovery.start()

    def discover(self, port):
        # Discovery is advisory only; the touchscreen still verifies the out-of-band TLS pin.
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            try:
                sock.bind(("", port))
                sock.settimeout(0.5)
                while not self.stopped.is_set():
                    try:
                        data, address = sock.recvfrom(128)
                    except socket.timeout:
                        continue
                    if data.startswith(b"IZIS_DISCOVER_1 ") and len(data) <= 80:
                        sock.sendto(data + b" " + str(port).encode(), address)
                    elif re.fullmatch(rb"IZIS_DISCOVER_2 [a-f0-9-]{36}", data):
                        name = re.sub(r"[^a-zA-Z0-9_.-]", "_", socket.gethostname())[:48] or "Computer"
                        sock.sendto(data + f" {port} {name} {self.pairing['fingerprint']}".encode(), address)
            except OSError:
                return

    def close(self):
        self.stopped.set()
        self.http.shutdown()
        self.http.server_close()
        self.thread.join(timeout=2)
        self.discovery.join(timeout=2)
