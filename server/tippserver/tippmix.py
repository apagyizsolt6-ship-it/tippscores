"""Tippmix / TippmixPRO szorzók az Odds-API.io-ról, a családi szerver közös gyorsítótárával.

- az app meccseket küld (azonosító + csapatnevek + kezdési idő), a szerver megkeresi az Odds-API.io eseményt,
  letölti a két iroda szorzóit, normalizálja, és sokáig tárolja: a telefonok ugyanazt a választ kapják
- kvótavédelem: óránként és naponta legfeljebb HOUR_CAP / DAY_CAP kérés megy ki (az ingyenes keret 100/óra, 500/nap)
- egy hívásban legfeljebb MAX_NEW_PER_CALL új meccs töltődik le, a többi „pending" (az app később újrapróbálja)
- a kulcs a válaszba és a naplóba nem kerül
"""
import re
import threading
import time
import unicodedata
from collections import deque
from datetime import datetime, timezone
from typing import Callable, Deque, Dict, List, Optional, Tuple

import requests

BASE = "https://api.odds-api.io/v3"
BOOKMAKERS = "Tippmix,TippmixPRO"
HOUR_CAP = 85
DAY_CAP = 450
ODDS_TTL_S = 3 * 3600
SEARCH_TTL_S = 6 * 3600
NOTFOUND_TTL_S = 2 * 3600
MAX_NEW_PER_CALL = 6
MAX_MATCHES = 60
MAX_OTHER_MARKETS = 60
MAX_ROWS = 24

_META = {"hdp", "line", "total", "updatedat", "max", "limit", "id", "name", "label", "selection", "outcome",
         "score", "odd", "odds", "price", "value", "date", "status", "link", "url", "href"}
_HALF = re.compile(r"\b(ht|1h|2h|1st|2nd)\b|half")
_COMBO_LABEL = re.compile(r"^(yes|no)[/_](over|under)$")


# ---------------------------------------------------------------- név- és számkezelés
def norm_name(s: str) -> str:
    s = unicodedata.normalize("NFKD", (s or "").lower())
    s = "".join(c for c in s if not unicodedata.combining(c))
    s = re.sub(r"[^a-z0-9 ]", " ", s)
    s = re.sub(r"\b(fc|cf|sc|ac|as|ssc|afc|fk|sk|bk|if|cd|ud|club|de|the)\b", " ", s)
    return re.sub(r"\s+", " ", s).strip()


def similarity(target: str, cand: str) -> int:
    if not target or not cand:
        return 0
    if target == cand:
        return 100
    if target in cand or cand in target:
        return 60
    tp = [p for p in target.split() if len(p) >= 3]
    cp = [p for p in cand.split() if len(p) >= 3]
    common = sum(1 for p in tp if any(c == p or c in p or p in c for c in cp))
    return common * 25


def num(v) -> Optional[float]:
    try:
        x = float(str(v).replace(",", "."))
    except (TypeError, ValueError):
        return None
    return round(x, 3) if x > 1.0 else None


def line_of(row: dict) -> Optional[str]:
    for k in ("hdp", "line", "total"):
        if k in row:
            try:
                return ("%g" % float(row[k]))
            except (TypeError, ValueError):
                return None
    return None


def parse_date(s) -> Optional[float]:
    if not s:
        return None
    try:
        return datetime.fromisoformat(str(s).replace("Z", "+00:00")).timestamp()
    except ValueError:
        return None


# ---------------------------------------------------------------- normalizálás
def _label_key(s: str) -> str:
    return re.sub(r"\s+", "", str(s).lower())


def row_outcomes(row: dict) -> Dict[str, float]:
    """Egy sor kimenetelei: 'címke -> szorzó' (számmező-kulcsok, vagy címke + odd párok)."""
    out: Dict[str, float] = {}
    for k, v in row.items():
        if k.lower() in _META:
            continue
        o = num(v)
        if o:
            out[_label_key(k)] = o
    label = next((str(row[k]) for k in ("name", "label", "selection", "outcome", "score") if row.get(k) not in (None, "")), "")
    price = next((num(row[k]) for k in ("odd", "odds", "price", "value") if k in row and num(row[k])), None)
    if label and price:
        out[_label_key(label)] = price
    return out


def normalize_book(markets) -> dict:
    """Egy iroda piacaiból tömör, könnyen kereshető szerkezet."""
    if isinstance(markets, dict):
        markets = [markets]
    res: dict = {"x12": None, "dnb": None, "btts": None, "totals": {}, "combos": {}, "other": {}, "names": []}
    other_count = 0
    for m in markets if isinstance(markets, list) else []:
        if not isinstance(m, dict):
            continue
        name = str(m.get("name", "")).strip()
        n = name.lower()
        rows = [r for r in (m.get("odds") or []) if isinstance(r, dict)]
        if not name or not rows:
            continue
        res["names"].append(name)
        half = bool(_HALF.search(n))
        combo = "&" in n or " and " in n
        if not half and not combo:
            r0 = rows[0]
            if n in ("ml", "moneyline", "1x2", "match result", "match winner"):
                h, d, a = num(r0.get("home")), num(r0.get("draw")), num(r0.get("away"))
                if h and d and a:
                    res["x12"] = [h, d, a]
                    continue
            if n in ("draw no bet", "dnb"):
                h, a = num(r0.get("home")), num(r0.get("away"))
                if h and a:
                    res["dnb"] = [h, a]
                    continue
            if n in ("totals", "total", "over/under", "goals over/under", "goal line"):
                for r in rows:
                    ln, o, u = line_of(r), num(r.get("over")), num(r.get("under"))
                    if ln and o and u:
                        res["totals"][ln] = [o, u]
                continue
            if n in ("both teams to score", "btts"):
                plain = [r for r in rows if line_of(r) is None and num(r.get("yes")) and num(r.get("no"))]
                if plain:
                    res["btts"] = [num(plain[0]["yes"]), num(plain[0]["no"])]
                    continue
        # bármi más (félidő, kombinált, hendikep, ...): általános alak, de korlátozva
        for r in rows[:MAX_ROWS]:
            ln = line_of(r)
            outs = row_outcomes(r)
            for lab, o in outs.items():
                lab2 = lab.replace("_", "/")
                if _COMBO_LABEL.match(lab2) and ln:
                    res["combos"].setdefault(ln, {})[lab2] = o
        if other_count < MAX_OTHER_MARKETS:
            lst = []
            for r in rows[:MAX_ROWS]:
                outs = row_outcomes(r)
                if outs:
                    lst.append({"line": line_of(r), "o": outs})
            if lst:
                res["other"][name] = lst
                other_count += 1
    return res


def book_key(name: str) -> str:
    k = re.sub(r"[^a-z0-9]", "", str(name).lower())
    return "pro" if k == "tippmixpro" else ("tippmix" if k == "tippmix" else k)


def normalize_event_odds(data: dict) -> Dict[str, dict]:
    books = data.get("bookmakers") if isinstance(data, dict) else None
    out: Dict[str, dict] = {}
    if isinstance(books, dict):
        for name, markets in books.items():
            out[book_key(name)] = normalize_book(markets)
    return out


def event_list(data) -> List[dict]:
    if isinstance(data, dict):
        data = data.get("data", [])
    return [e for e in data if isinstance(e, dict) and e.get("id")] if isinstance(data, list) else []


# ---------------------------------------------------------------- szolgáltatás
class TippmixService:
    def __init__(self, key: str, http_get: Optional[Callable] = None, clock: Callable[[], float] = time.time,
                 timeout: float = 15.0):
        self.key = key
        self._get = http_get or requests.get
        self._clock = clock
        self.timeout = timeout
        self._lock = threading.Lock()
        self._fetch_lock = threading.Lock()
        self._calls: Deque[float] = deque()
        self._search: Dict[str, Tuple[float, List[dict]]] = {}
        self._odds: Dict[str, Tuple[float, dict]] = {}       # match id -> (idő, eredmény)
        self._notfound: Dict[str, float] = {}
        self.calls_total = 0
        self.last_error = ""

    @property
    def configured(self) -> bool:
        return bool(self.key)

    # ---- kvóta
    def _budget_ok(self) -> bool:
        now = self._clock()
        with self._lock:
            while self._calls and now - self._calls[0] > 86400:
                self._calls.popleft()
            hour = sum(1 for t in self._calls if now - t <= 3600)
            return hour < HOUR_CAP and len(self._calls) < DAY_CAP

    def budget(self) -> dict:
        now = self._clock()
        with self._lock:
            hour = sum(1 for t in self._calls if now - t <= 3600)
            day = sum(1 for t in self._calls if now - t <= 86400)
        return {"hour": hour, "hour_cap": HOUR_CAP, "day": day, "day_cap": DAY_CAP}

    def _call(self, path: str, params: dict) -> Optional[object]:
        """JSON vagy None; a kulcs hibaüzenetbe nem kerül."""
        if not self._budget_ok():
            self.last_error = "kvóta"
            return None
        with self._lock:
            self._calls.append(self._clock())
        self.calls_total += 1
        try:
            r = self._get(f"{BASE}/{path}", params={**params, "apiKey": self.key}, timeout=self.timeout)
        except requests.RequestException:
            self.last_error = "hálózati hiba"
            return None
        if r.status_code != 200:
            self.last_error = f"HTTP {r.status_code}"
            return None
        try:
            return r.json()
        except ValueError:
            self.last_error = "nem JSON"
            return None

    # ---- keresés
    def _search_events(self, query: str) -> Optional[List[dict]]:
        q = query.strip()
        if len(q) < 3:
            return []
        now = self._clock()
        c = self._search.get(q.lower())
        if c and now - c[0] < SEARCH_TTL_S:
            return c[1]
        data = self._call("events/search", {"query": q})
        if data is None:
            return None
        ev = event_list(data)
        self._search[q.lower()] = (now, ev)
        return ev

    def find_event(self, home: str, away: str, ts: Optional[float]) -> Optional[dict]:
        """None = hiba/kvóta (újrapróbálható), {} = nincs ilyen meccs."""
        th, ta = norm_name(home), norm_name(away)
        best, best_score, failed = None, 0, False
        for q in (home, away):
            ev = self._search_events(q)
            if ev is None:
                failed = True
                continue
            for e in ev:
                ch, ca = norm_name(str(e.get("home", ""))), norm_name(str(e.get("away", "")))
                score = similarity(th, ch) + similarity(ta, ca)
                if ch == th:
                    score += 100
                if ca == ta:
                    score += 100
                d = parse_date(e.get("date"))
                if ts and d and abs(d - ts) > 36 * 3600:
                    continue
                if score > best_score:
                    best, best_score = e, score
            if best and best_score >= 200:
                break
        if best and best_score >= 150:
            return best
        return None if failed else {}

    # ---- egy meccs
    def _fetch_one(self, mid: str, home: str, away: str, ts: Optional[float]) -> dict:
        ev = self.find_event(home, away, ts)
        if ev is None:
            return {"status": "error", "reason": self.last_error or "keresés sikertelen"}
        if not ev:
            self._notfound[mid] = self._clock()
            return {"status": "notfound"}
        data = self._call("odds", {"eventId": ev["id"], "bookmakers": BOOKMAKERS})
        if data is None:
            return {"status": "error", "reason": self.last_error or "szorzólekérés sikertelen"}
        books = normalize_event_odds(data if isinstance(data, dict) else {})
        res = {
            "status": "ok" if books else "empty",
            "event": {"id": ev.get("id"), "home": ev.get("home"), "away": ev.get("away"), "date": ev.get("date")},
            "books": books,
        }
        self._odds[mid] = (self._clock(), res)
        return res

    def lookup(self, matches: List[dict]) -> dict:
        """matches: [{id, home, away, ts?}] -> {id: eredmény}; csak a hiányzókat tölti le (korlátozva)."""
        now = self._clock()
        results: Dict[str, dict] = {}
        todo: List[dict] = []
        for m in matches[:MAX_MATCHES]:
            mid = str(m.get("id", "")).strip()
            home, away = str(m.get("home", "")).strip(), str(m.get("away", "")).strip()
            if not mid or not home or not away:
                continue
            c = self._odds.get(mid)
            if c and now - c[0] < ODDS_TTL_S:
                results[mid] = {**c[1], "age_s": int(now - c[0])}
                continue
            nf = self._notfound.get(mid)
            if nf and now - nf < NOTFOUND_TTL_S:
                results[mid] = {"status": "notfound"}
                continue
            todo.append({"id": mid, "home": home, "away": away, "ts": m.get("ts")})
        if todo:
            with self._fetch_lock:
                done = 0
                for m in todo:
                    if done >= MAX_NEW_PER_CALL:
                        results[m["id"]] = {"status": "pending"}
                        continue
                    if not self._budget_ok():
                        results[m["id"]] = {"status": "budget"}
                        continue
                    try:
                        ts = float(m["ts"]) if m.get("ts") else None
                    except (TypeError, ValueError):
                        ts = None
                    results[m["id"]] = self._fetch_one(m["id"], m["home"], m["away"], ts)
                    done += 1
        return results

    def stats(self) -> dict:
        return {"configured": self.configured, "calls_total": self.calls_total, "budget": self.budget(),
                "cached_matches": len(self._odds), "last_error": self.last_error}
