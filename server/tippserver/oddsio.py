"""Odds-API.io ellenőrző: megnézi, mit ad a Tippmix / TippmixPRO (piacok, szöglet, lap, G/G, gólszám).

- a kulcs (ODDSAPIIO_KEY) csak a szerveren van, a válaszba és a naplóba soha nem kerül
- kevés kérés: 1 eseménykeresés + legfeljebb MAX_ODDS_CALLS szorzólekérés, 10 perces gyorsítótár
- csak összegzést ad vissza, nem a teljes szorzólistát
"""
import threading
import time
from typing import Callable, Dict, List, Optional

import requests

BASE = "https://api.odds-api.io/v3"
DEFAULT_BOOKMAKERS = "Tippmix,TippmixPRO"
MAX_ODDS_CALLS = 4
CACHE_S = 600
MIN_GAP_S = 20


def _events_list(data) -> List[dict]:
    if isinstance(data, dict):
        data = data.get("data", [])
    return [e for e in data if isinstance(e, dict)] if isinstance(data, list) else []


def summarize_odds(data: dict) -> dict:
    """Egy meccs szorzóválaszából: irodánként a piacok nevei és a kulcspiacok jelenléte."""
    out: Dict[str, dict] = {}
    books = data.get("bookmakers") if isinstance(data, dict) else None
    if not isinstance(books, dict):
        return out
    for book, markets in books.items():
        if isinstance(markets, dict):
            markets = [markets]
        names: List[str] = []
        lines = 0
        for m in markets if isinstance(markets, list) else []:
            if not isinstance(m, dict):
                continue
            names.append(str(m.get("name", "?")))
            odds = m.get("odds")
            lines += len(odds) if isinstance(odds, list) else 0
        low = [n.lower() for n in names]
        has = lambda *w: any(any(x in n for x in w) for n in low)  # noqa: E731
        out[book] = {
            "markets": len(names),
            "lines": lines,
            "names": sorted(set(names)),
            "has_1x2": has("ml", "moneyline", "1x2", "match result", "winner"),
            "has_totals": has("total", "over"),
            "has_btts": has("both teams", "btts"),
            "has_corners": has("corner"),
            "has_cards": has("card", "booking"),
            "has_double_chance": has("double chance"),
        }
    return out


class OddsIo:
    def __init__(self, key: str, http_get: Optional[Callable] = None, clock: Callable[[], float] = time.time,
                 timeout: float = 15.0):
        self.key = key
        self._get = http_get or requests.get
        self._clock = clock
        self.timeout = timeout
        self._lock = threading.Lock()
        self._cache: Dict[str, tuple] = {}
        self._last = 0.0
        self.calls_total = 0

    @property
    def configured(self) -> bool:
        return bool(self.key)

    def _call(self, path: str, params: dict) -> dict:
        """Egy hívás; a hibaüzenetben a kulcs nem szerepel."""
        self.calls_total += 1
        try:
            r = self._get(f"{BASE}/{path}", params={**params, "apiKey": self.key}, timeout=self.timeout)
        except requests.RequestException:
            return {"ok": False, "status": 0, "error": "hálózati hiba"}
        hdr = getattr(r, "headers", {}) or {}
        info = {k: hdr.get(k) for k in ("x-ratelimit-limit", "x-ratelimit-remaining", "x-ratelimit-reset") if hdr.get(k)}
        if r.status_code != 200:
            text = (r.content or b"")[:300].decode("utf-8", "replace").replace(self.key, "***")
            return {"ok": False, "status": r.status_code, "error": text, "rate": info}
        try:
            return {"ok": True, "status": 200, "json": r.json(), "rate": info}
        except ValueError:
            return {"ok": False, "status": 200, "error": "nem JSON válasz", "rate": info}

    def check(self, query: str = "", bookmakers: str = DEFAULT_BOOKMAKERS, limit: int = 3) -> dict:
        if not self.configured:
            return {"error": "ODDSAPIIO_KEY nincs beállítva"}
        limit = max(1, min(MAX_ODDS_CALLS, limit))
        ck = f"{query.lower()}|{bookmakers}|{limit}"
        now = self._clock()
        with self._lock:
            c = self._cache.get(ck)
            if c and now - c[0] < CACHE_S:
                return {**c[1], "cached": True}
            if now - self._last < MIN_GAP_S:
                return {"error": "túl gyors ismétlés, várj 20 másodpercet"}
            self._last = now

        if query.strip():
            ev = self._call("events/search", {"query": query.strip()})
        else:
            ev = self._call("events", {"sport": "football"})
        res: dict = {"events_call": {k: ev.get(k) for k in ("ok", "status", "error", "rate") if ev.get(k) is not None}}
        if not ev["ok"]:
            return res
        events = _events_list(ev["json"])
        res["events_found"] = len(events)
        shown = []
        for e in events[:limit]:
            eid = e.get("id")
            row = {"id": eid, "home": e.get("home"), "away": e.get("away"), "date": e.get("date")}
            od = self._call("odds", {"eventId": eid, "bookmakers": bookmakers})
            if od["ok"]:
                row["bookmakers"] = summarize_odds(od["json"])
                if not row["bookmakers"]:
                    row["note"] = "az irodák egyike sem adott szorzót ehhez a meccshez"
            else:
                row["error"] = od.get("error")
                row["status"] = od.get("status")
            res["rate"] = od.get("rate") or res.get("rate")
            shown.append(row)
        res["checked"] = shown
        res["bookmakers_requested"] = bookmakers
        with self._lock:
            self._cache[ck] = (now, res)
        return res
