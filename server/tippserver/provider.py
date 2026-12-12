"""Adatforrás-réteg. A szerver többi része csak a normalizált Match szótárt ismeri,
így a szolgáltató (StatPal, később más) egyetlen osztály cseréjével váltható.

Normalizált meccs:
  {id, league_id, league_name, status, home_name, away_name, home_id, away_id, hg, ag, events:[...]}
Esemény: {id, type, team ("home"/"away"), minute, player, text}
"""
from abc import ABC, abstractmethod
from typing import Any, Dict, List, Optional

import requests


class LiveProvider(ABC):
    @abstractmethod
    def fetch_live(self) -> List[Dict[str, Any]]:
        """Az összes jelenleg élő meccs normalizált listája. Hiba esetén kivételt dob."""


def _as_list(x: Any) -> List[Any]:
    if x is None:
        return []
    if isinstance(x, list):
        return [i for i in x if isinstance(i, dict)]
    if isinstance(x, dict):
        return [x]
    return []


def _int(x: Any) -> Optional[int]:
    try:
        return int(str(x).strip())
    except (TypeError, ValueError):
        return None


def _s(x: Any) -> str:
    return "" if x is None else str(x).strip()


def parse_live_feed(payload: Dict[str, Any]) -> List[Dict[str, Any]]:
    """A StatPal matches/live válaszának normalizálása (objektum-vagy-tömb mezők kezelésével)."""
    out: List[Dict[str, Any]] = []
    if not isinstance(payload, dict):
        return out
    best: Dict[str, Any] = {}
    order: List[str] = []
    for key, block in payload.items():
        if not (key == "live_matches" or key.startswith("matches_")) or not isinstance(block, dict):
            continue
        for league in _as_list(block.get("league")):
            for m in _as_list(league.get("match")):
                home = m.get("home") if isinstance(m.get("home"), dict) else {}
                away = m.get("away") if isinstance(m.get("away"), dict) else {}
                events_block = m.get("events")
                raw_events = _as_list(events_block.get("event")) if isinstance(events_block, dict) else []
                events = [
                    {
                        "id": _s(e.get("id")),
                        "type": _s(e.get("type")).lower(),
                        "team": _s(e.get("team")).lower(),
                        "minute": _int(e.get("minute")),
                        "player": _s(e.get("player")),
                        "text": " ".join(
                            _s(e.get(k)) for k in ("type", "result", "comment", "detail", "description")
                        ).lower(),
                    }
                    for e in raw_events
                ]
                mid = _s(m.get("main_id"))
                if not mid:
                    continue
                entry = (
                    {
                        "id": mid,
                        "league_id": _s(league.get("id")),
                        "league_name": _s(league.get("name")),
                        "status": _s(m.get("status")).upper(),
                        "home_name": _s(home.get("name")),
                        "away_name": _s(away.get("name")),
                        "home_id": _s(home.get("id")),
                        "away_id": _s(away.get("id")),
                        "hg": _int(home.get("goals")),
                        "ag": _int(away.get("goals")),
                        "events": events,
                    }
                )
                rank = (1 if key == "live_matches" else 0, (_int(home.get("goals")) or 0) + (_int(away.get("goals")) or 0), len(events))
                if mid not in best:
                    order.append(mid)
                    best[mid] = (rank, entry)
                elif rank > best[mid][0]:
                    best[mid] = (rank, entry)
    # ugyanaz a meccs több blokkban is szerepelhet (eltérő, elavult állással): egyet tartunk meg, a „live” blokkot előnyben
    return [best[mid][1] for mid in order]


class StatpalProvider(LiveProvider):
    def __init__(self, base_url: str, key: str, session: Optional[requests.Session] = None, timeout: float = 15.0):
        self.base = base_url.rstrip("/")
        self.key = key
        self.http = session or requests.Session()
        self.timeout = timeout

    def fetch_live(self) -> List[Dict[str, Any]]:
        r = self.http.get(f"{self.base}/matches/live", params={"access_key": self.key}, timeout=self.timeout)
        r.raise_for_status()
        return parse_live_feed(r.json())
