"""Move validation and agreed scoring for games played through IZIS Open Go."""
from decimal import Decimal
from weakref import WeakKeyDictionary

from katrain.core.game import Game, IllegalMoveException


def passed_twice(node):
    return bool(node.parent and node.is_pass and node.parent.is_pass)


class SmartGame(Game):
    @property
    def end_result(self):
        # IZIS Open Go confirms a result after scoring; an engine estimate is not a final score.
        return self.current_node.end_state

    def _validate_move_and_update_chains(self, move, ignore_ko):
        rules = self.rules
        if ignore_ko or move.is_pass or rules not in ("chinese", "chinese-ogs", "japanese"):
            return super()._validate_move_and_update_chains(move, ignore_ko)

        history = getattr(self, "_position_history", None)
        if history is None:
            history = self._position_history = WeakKeyDictionary()
        node = self.current_node
        history[node] = frozenset(self.stones)
        ancestry = node.nodes_from_root if rules != "japanese" else [node.parent] if node.parent else []
        missing = [ancestor for ancestor in ancestry if ancestor not in history]
        if missing:
            # Rebuild ancestors only when opening a record or choosing another line.
            try:
                for ancestor in missing:
                    self.set_current_node(ancestor)
                    history[ancestor] = frozenset(self.stones)
            finally:
                self.set_current_node(node)
        super()._validate_move_and_update_chains(move, True)
        if frozenset(self.stones) in (history[ancestor] for ancestor in ancestry):
            raise IllegalMoveException("Ko" if rules == "japanese" else "Superko: this position has already occurred")


def score_position(game, dead, neutral):
    size = game.board_size[0]
    points = {(x, y) for x in range(size) for y in range(size)}
    stones = {s.coords: s.player for s in game.stones}

    def read_points(raw):
        if not isinstance(raw, list) or len(raw) > size * size:
            raise ValueError("Invalid scoring points")
        if any(not isinstance(p, list) or len(p) != 2 or any(type(i) is not int for i in p) for p in raw):
            raise ValueError("Invalid scoring point")
        result = set(map(tuple, raw))
        if not result <= points:
            raise ValueError("Scoring point outside the board")
        return result

    def neighbors(p):
        x, y = p
        return {(x-1, y), (x+1, y), (x, y-1), (x, y+1)} & points

    def group(board, start):
        seen = {start}
        todo = [start]
        while todo:
            for p in neighbors(todo.pop()) - seen:
                if board.get(p) == board.get(start):
                    seen.add(p)
                    todo.append(p)
        return seen

    dead = read_points(dead)
    neutral = read_points(neutral)
    if not all(p in stones and group(stones, p) <= dead for p in dead):
        raise ValueError("Mark complete dead groups")
    position = {p: color for p, color in stones.items() if p not in dead}
    if neutral & position.keys():
        raise ValueError("Mark empty regions as neutral")
    territory = dict(B=0, W=0)
    remaining = points - position.keys()
    while remaining:
        region = group(position, next(iter(remaining)))
        remaining -= region
        owners = {position[q] for p in region for q in neighbors(p) if q in position}
        if len(owners) == 1 and not region & neutral:
            territory[owners.pop()] += len(region)

    rules = game.rules
    if rules not in ("chinese", "chinese-ogs", "japanese"):
        raise ValueError("This saved ruleset uses the agreed result entry")
    chinese = rules != "japanese"
    captured = game.prisoner_count
    score = {"rules": "Chinese" if chinese else "Japanese"}
    totals = {}
    for color, opponent, label in (("B", "W", "black"), ("W", "B", "white")):
        living = sum(stone == color for stone in position.values())
        removed = sum(stones[p] == opponent for p in dead)
        komi = game.komi if color == "W" else 0
        score[label] = dict(stones=living, territory=territory[color], captured=captured[opponent], dead=removed, komi=komi)
        totals[color] = territory[color] + (living if chinese else captured[opponent] + removed) + Decimal(str(komi))
    lead = totals["B"] - totals["W"]
    if not lead:
        return score, "0"
    value = format(abs(lead).normalize(), "f")
    return score, ("B+" if lead > 0 else "W+") + value
