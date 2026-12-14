"""Tippmix / TippmixPRO szorzók az Odds-API.io-ról, a családi szerver közös gyorsítótárával.

Kevés kéréssel dolgozik (az ingyenes keret 100/óra, 500/nap):
- ESEMÉNYINDEX: `GET /events?bookmaker=Tippmix` (és TippmixPRO) – egyetlen kéréssel az összes közelgő meccs, amelyre van
  Tippmix szorzó; 3 óránként frissül
- SZORZÓK: `GET /odds/multi` – 10 meccs szorzója 1 kérésből; a kezdéshez igazított ideig gyorsítótárban
  (a távoli meccs szorzója órákig él, csak a közeli frissül sűrűbben); lejárt adat is kiszolgálódik, ha a kvóta elfogyott
- az app meccseit (csapatnevek) az indexhez párosítja, nincs külön keresés meccsenként
- kvótavédelem: óránként / naponta legfeljebb HOUR_CAP / DAY_CAP kérés; a kulcs a válaszba és a naplóba nem kerül
"""
import difflib
import json
import os
import re
import threading
from concurrent.futures import ThreadPoolExecutor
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
ODDS_TTL_S = 4 * 3600                  # ha a kezdés ideje nem ismert
NOTFOUND_TTL_S = 3 * 3600
MAX_MULTI_PER_CALL = 4
PERSIST_MIN_GAP_S = 60.0
MIN_CALL_GAP_S = 1.0                    # két szolgáltatói kérés között legalább ennyi idő (élesben)
COOLDOWN_BASE_S = 900.0                 # 429 után ennyit várunk, ismétlődésnél duplázva (max. 2 óra)
COOLDOWN_MAX_S = 7200.0
MAX_MATCHES = 60
INDEX_TTL_S = 6 * 3600
INDEX_HOURS = 72
MULTI_SIZE = 10
LOCK_WAIT_S = 8.0
INDEX_WAIT_S = 12.0
MAX_OTHER_MARKETS = 60
MAX_ROWS = 120

_META = {"hdp", "line", "total", "updatedat", "max", "limit", "id", "name", "label", "selection", "outcome",
         "score", "odd", "odds", "price", "value", "date", "status", "link", "url", "href"}
_HALF = re.compile(r"\b(ht|1h|2h|1st|2nd)\b|half")
_COMBO_LABEL = re.compile(r"^(yes|no)[/_](over|under)$")
# G/G + gólszám kombináció csak olyan piacból jöhet, amelynek neve mindkettőt tartalmazza; félidős, csapat-, szöglet-,
# lap- stb. piacból soha (ezek azonos címkéket használnak, és hamis szorzót adnának)
_COMBO_BTTS = re.compile(r"both teams|btts|\bgg\b|goal/no goal|goal goal")
_COMBO_TOTAL = re.compile(r"total|over|goals")
_COMBO_EXCLUDE = re.compile(r"team total|corner|card|booking|penalt|1x2|moneyline|match result|double|handicap|exact|odd/even|even|win to nil")


def odds_ttl(event_ts: Optional[float], now: float) -> float:
    """Meddig érvényes egy meccs szorzója: a távoli meccsé hosszabb, a közelié rövidebb (a pontosság nem kritikus)."""
    if not event_ts:
        return ODDS_TTL_S
    d = event_ts - now
    if d < 0:
        return 6 * 3600          # már elkezdődött: a szorzó úgysem számít
    if d > 24 * 3600:
        return 12 * 3600
    if d > 6 * 3600:
        return 8 * 3600
    if d > 2 * 3600:
        return 4 * 3600
    return 2 * 3600


# ---------------------------------------------------------------- név- és számkezelés
_ALIASES = {
    "women": "w", "woman": "w", "fem": "w", "feminino": "w", "femenino": "w", "ladies": "w", "femminile": "w",
    "st": "saint", "utd": "united", "intl": "international", "int": "international", "dep": "deportivo",
    "atl": "atletico", "ath": "athletic", "sp": "sporting", "nac": "nacional", "res": "reserves",
}
_STOP = {"fc", "cf", "sc", "ac", "as", "ssc", "afc", "fk", "sk", "bk", "if", "cd", "ud", "club", "de", "the",
         "la", "el", "los", "las", "del", "do", "da", "di", "and", "of", "y", "e", "du", "des", "le"}


def norm_name(s: str) -> str:
    s = unicodedata.normalize("NFKD", (s or "").lower().replace("&", " and "))
    s = "".join(c for c in s if not unicodedata.combining(c))
    s = re.sub(r"[^a-z0-9 ]", " ", s)
    toks = [_ALIASES.get(t, t) for t in s.split()]
    toks = [t for t in toks if t not in _STOP]
    return " ".join(toks)


def _tok_match(p: str, c: str) -> bool:
    if c == p or c in p or p in c:
        return True
    return len(p) >= 5 and len(c) >= 5 and p[:5] == c[:5]


def similarity(target: str, cand: str) -> int:
    if not target or not cand:
        return 0
    if target == cand:
        return 100
    if target in cand or cand in target:
        return 60
    tp = [p for p in target.split() if len(p) >= 2]
    cp = [p for p in cand.split() if len(p) >= 2]
    common = sum(1 for p in tp if any(_tok_match(p, c) for c in cp))
    score = common * 25
    ratio = difflib.SequenceMatcher(None, target, cand).ratio()
    if ratio >= 0.82:
        score = max(score, 80)
    elif ratio >= 0.7:
        score = max(score, 50)
    return score


def _tod_minutes(ts: float, tz_min: int) -> int:
    return int(((ts + tz_min * 60) % 86400) // 60)


def _tod_close(a: int, b: int, tol: int = 10) -> bool:
    d = abs(a - b) % 1440
    return min(d, 1440 - d) <= tol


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
        # Ismeretlen piacnév esetén a sor szerkezete dönt (kisebb ligáknál az iroda más elnevezést használhat)
        if not half and not combo:
            r0 = rows[0]
            if res["x12"] is None and "no bet" not in n and "double" not in n:
                h, d, a = num(r0.get("home")), num(r0.get("draw")), num(r0.get("away"))
                if h and d and a and line_of(r0) is None:
                    res["x12"] = [h, d, a]
                    continue
            if res["btts"] is None and any(t in n for t in ("both teams", "btts", "gg", "goal/no goal", "goal / no goal", "goal goal")):
                plain = [r for r in rows if line_of(r) is None and num(r.get("yes")) and num(r.get("no"))]
                if plain:
                    res["btts"] = [num(plain[0]["yes"]), num(plain[0]["no"])]
                    continue
            if any(t in n for t in ("total", "over/under", "over under", "goals")) and "team" not in n:
                got = False
                for r in rows:
                    ln, o, u = line_of(r), num(r.get("over")), num(r.get("under"))
                    if ln and o and u:
                        res["totals"].setdefault(ln, [o, u])
                        got = True
                if got:
                    continue
        # bármi más (félidő, kombinált, hendikep, ...): általános alak, de korlátozva
        combo_ok = (not half and _COMBO_BTTS.search(n) and _COMBO_TOTAL.search(n) and not _COMBO_EXCLUDE.search(n))
        for r in rows[:MAX_ROWS] if combo_ok else []:
            ln = line_of(r)
            outs = row_outcomes(r)
            for lab, o in outs.items():
                lab2 = lab.replace("_", "/")
                if _COMBO_LABEL.match(lab2) and ln:
                    # az első (főpiaci) érték marad, egy későbbi hasonló nevű piac nem írja felül
                    res["combos"].setdefault(ln, {}).setdefault(lab2, o)
        if other_count < MAX_OTHER_MARKETS or name in res["other"]:
            lst = []
            for r in rows[:MAX_ROWS]:
                outs = row_outcomes(r)
                if outs:
                    lst.append({"line": line_of(r), "o": outs})
            if lst:
                if name in res["other"]:
                    # ugyanazon a néven érkező második piac (pl. több vonal külön listában) kiegészíti az elsőt
                    res["other"][name] = (res["other"][name] + lst)[:MAX_ROWS]
                else:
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
                 timeout: float = 20.0, sync: Optional[bool] = None, persist_path: Optional[str] = None):
        self.key = key
        self._persist_path = persist_path
        self._save_lock = threading.Lock()
        self._last_save = 0.0
        self._dirty = False
        self._get = http_get or requests.get
        self._clock = clock
        self.timeout = timeout
        self._lock = threading.Lock()
        self._bg_lock = threading.Lock()
        self._bg: Optional[threading.Thread] = None
        self._sync = (http_get is not None) if sync is None else sync   # tesztben szinkron
        self._fetch_lock = threading.Lock()
        self._calls: Deque[float] = deque()
        self._index: List[dict] = []          # {id, home, away, date, ts, nh, na, league}
        self._index_at = 0.0
        self._by_pair: Dict[Tuple[str, str], dict] = {}
        self._event_odds: Dict[str, Tuple[float, Dict[str, dict]]] = {}   # esemény id -> (idő, irodák)
        self._notfound: Dict[str, float] = {}
        self.calls_total = 0
        self.last_error = ""
        self._cooldown_until = 0.0
        self._fails429 = 0
        self._pace_lock = threading.Lock()
        self._last_call_at = 0.0
        self._load()

    # ---- lemezre mentés (újraindítás után ne vesszen el a gyorsítótár és a kvótaszámláló)
    def _load(self) -> None:
        if not self._persist_path:
            return
        try:
            with open(self._persist_path, "r", encoding="utf-8") as f:
                d = json.load(f)
            now = self._clock()
            self._index = list(d.get("index", []))
            self._index_at = float(d.get("index_at", 0.0))
            self._by_pair = {(e["nh"], e["na"]): e for e in self._index}
            for eid, v in (d.get("event_odds") or {}).items():
                t, books = float(v[0]), v[1]
                if now - t < 24 * 3600:
                    self._event_odds[str(eid)] = (t, books)
            for t in d.get("calls", []):
                if now - float(t) <= 86400:
                    self._calls.append(float(t))
        except FileNotFoundError:
            pass
        except Exception:
            self._index, self._index_at, self._by_pair = [], 0.0, {}
            self._event_odds.clear()

    def _save(self, force: bool = False) -> None:
        if not self._persist_path:
            return
        now = self._clock()
        if not force and now - self._last_save < PERSIST_MIN_GAP_S:
            self._dirty = True
            return
        if not self._save_lock.acquire(blocking=False):
            return
        try:
            data = {
                "index": self._index, "index_at": self._index_at,
                "event_odds": {k: [v[0], v[1]] for k, v in list(self._event_odds.items())},
                "calls": list(self._calls),
            }
            folder = os.path.dirname(self._persist_path)
            if folder:
                os.makedirs(folder, exist_ok=True)
            tmp = self._persist_path + ".tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(data, f)
            os.replace(tmp, self._persist_path)
            self._last_save = now
            self._dirty = False
        except Exception:
            pass
        finally:
            self._save_lock.release()

    @property
    def configured(self) -> bool:
        return bool(self.key)

    # ---- a szolgáltató 429-es korlátja: ilyenkor nem ismételgetünk, hanem várunk
    def cooldown_left(self) -> float:
        return max(0.0, self._cooldown_until - self._clock())

    def _on_429(self, r) -> None:
        self._fails429 += 1
        wait = min(COOLDOWN_BASE_S * (2 ** (self._fails429 - 1)), COOLDOWN_MAX_S)
        try:
            ra = float((getattr(r, "headers", None) or {}).get("Retry-After", ""))
            if 0 < ra <= COOLDOWN_MAX_S:
                wait = max(ra, 60.0)
        except (TypeError, ValueError):
            pass
        self._cooldown_until = self._clock() + wait
        self.last_error = "HTTP 429"

    def _pace(self) -> None:
        """Élesben két kérés között legalább MIN_CALL_GAP_S telik el (a párhuzamos kérések közös ütemezéssel)."""
        if self._sync:
            return
        with self._pace_lock:
            wait = MIN_CALL_GAP_S - (time.time() - self._last_call_at)
            if wait > 0:
                time.sleep(wait)
            self._last_call_at = time.time()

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
        if self.cooldown_left() > 0:
            self.last_error = "korlát (429)"
            return None
        if not self._budget_ok():
            self.last_error = "kvóta"
            return None
        r = None
        for attempt in range(2):               # átmeneti hiba (429 / 5xx / időtúllépés): egy újrapróbálás
            with self._lock:                   # minden tényleges kérés számít a kvótába (az újrapróbálás is)
                self._calls.append(self._clock())
            self.calls_total += 1
            self._pace()
            try:
                r = self._get(f"{BASE}/{path}", params={**params, "apiKey": self.key}, timeout=self.timeout)
            except requests.RequestException:
                self.last_error = "hálózati hiba"
                r = None
            else:
                if r.status_code == 200:
                    break
                self.last_error = f"HTTP {r.status_code}"
                if r.status_code == 429:           # a szolgáltató korlátoz: nem próbálkozunk újra, várunk
                    self._on_429(r)
                    return None
                if r.status_code not in (500, 502, 503, 504):
                    return None
            if attempt == 0 and not self._sync:
                time.sleep(1.5)
        if r is None or r.status_code != 200:
            return None
        self._fails429 = 0
        try:
            return r.json()
        except ValueError:
            self.last_error = "nem JSON"
            return None

    # ---- eseményindex
    def _refresh_index(self, force: bool = False) -> bool:
        now = self._clock()
        if self._index and not force and now - self._index_at < INDEX_TTL_S:
            return True
        start = datetime.fromtimestamp(now - 3 * 3600, timezone.utc)
        end = datetime.fromtimestamp(now + INDEX_HOURS * 3600, timezone.utc)
        seen: Dict[str, dict] = {}
        ok_any = False

        def one(book: str):
            return self._call("events", {
                "sport": "football", "status": "pending", "bookmaker": book, "limit": 5000,
                "from": start.strftime("%Y-%m-%dT%H:%M:%SZ"), "to": end.strftime("%Y-%m-%dT%H:%M:%SZ"),
            })

        with ThreadPoolExecutor(max_workers=2) as ex:     # a két iroda egyszerre, nem egymás után
            datas = list(ex.map(one, ("Tippmix", "TippmixPRO")))
        for data in datas:
            if data is None:
                continue
            ok_any = True
            for e in event_list(data):
                eid = str(e["id"])
                if eid in seen:
                    continue
                lg = e.get("league")
                seen[eid] = {
                    "id": eid, "home": str(e.get("home", "")), "away": str(e.get("away", "")),
                    "date": e.get("date"), "ts": parse_date(e.get("date")),
                    "nh": norm_name(str(e.get("home", ""))), "na": norm_name(str(e.get("away", ""))),
                    "league": (lg.get("name") if isinstance(lg, dict) else lg) or "",
                }
        if not ok_any:
            return bool(self._index)          # a régi index marad
        self._index = list(seen.values())
        self._by_pair = {(e["nh"], e["na"]): e for e in self._index}
        self._index_at = now
        self._notfound.clear()
        self._event_odds = {k: v for k, v in self._event_odds.items() if k in seen}
        self._save(force=True)
        return True

    def _index_busy(self) -> bool:
        return self._bg is not None and self._bg.is_alive()

    def _bg_refresh(self) -> None:
        with self._bg_lock:
            if self._index_busy():
                return
            self._bg = threading.Thread(target=self._refresh_index, kwargs={"force": True}, daemon=True)
            self._bg.start()

    def warm(self) -> None:
        """Induláskor háttérszálon betölti az eseménylistát, hogy az első kérésnek ne kelljen rá várnia."""
        if self.configured and not self._index:
            self._bg_refresh()

    def _ensure_index(self) -> bool:
        """Van használható index? Régi indexszel is dolgozunk, a frissítés a háttérben megy."""
        now = self._clock()
        if self._index:
            if now - self._index_at >= INDEX_TTL_S:
                if self._sync:
                    return self._refresh_index()
                self._bg_refresh()
            return True
        if self._sync:
            return self._refresh_index()
        self._bg_refresh()
        t = self._bg
        if t is not None:
            t.join(timeout=INDEX_WAIT_S)
        return bool(self._index)

    def match_event(self, home: str, away: str, ts: Optional[float],
                    tod: Optional[int] = None, tz: int = 0) -> Optional[dict]:
        """tod: a kezdés napon belüli ideje percben (az app helyi ideje), tz: az app időzónája percben (UTC-hez képest)."""
        th, ta = norm_name(home), norm_name(away)
        e = self._by_pair.get((th, ta))
        if e and (not ts or not e["ts"] or abs(e["ts"] - ts) <= 36 * 3600):
            return e
        best, best_score = None, 0
        for e in self._index:
            if ts and e["ts"] and abs(e["ts"] - ts) > 36 * 3600:
                continue
            sh, sa = similarity(th, e["nh"]), similarity(ta, e["na"])
            swapped = False
            if sh < 25 or sa < 25:
                # felcserélt hazai / vendég
                sh2, sa2 = similarity(th, e["na"]), similarity(ta, e["nh"])
                if sh2 >= 25 and sa2 >= 25:
                    sh, sa, swapped = sh2, sa2, True
                else:
                    continue
            base = sh + sa
            time_ok = tod is not None and e["ts"] and _tod_close(_tod_minutes(e["ts"], tz), tod)
            # egyezés: erős névegyezés, vagy ugyanaz a kezdési idő + jó névegyezés (egy közös általános szó kevés)
            if not (base >= 120 or (time_ok and base >= 85)):
                continue
            score = base + (60 if time_ok else 0) - (10 if swapped else 0)
            if score > best_score:
                best, best_score = e, score
        return best

    # ---- szorzók (10 meccs / kérés)
    def _fetch_multi(self, ids: List[str]) -> None:
        data = self._call("odds/multi", {"eventIds": ",".join(ids), "bookmakers": BOOKMAKERS})
        if data is None:
            return
        now = self._clock()
        arr = data.get("data", []) if isinstance(data, dict) else data
        got = set()
        for ev in arr if isinstance(arr, list) else []:
            if not isinstance(ev, dict) or ev.get("id") is None:
                continue
            eid = str(ev["id"])
            self._event_odds[eid] = (now, normalize_event_odds(ev))
            got.add(eid)
        for eid in ids:                       # ami nem jött vissza, az üres találat
            if eid not in got:
                self._event_odds[eid] = (now, {})

    def lookup(self, matches: List[dict]) -> dict:
        """matches: [{id, home, away, ts?}] -> {id: eredmény}."""
        now = self._clock()
        results: Dict[str, dict] = {}
        todo: List[Tuple[str, dict]] = []
        valid = []
        hm: Dict[str, object] = {}
        tzs: Dict[str, int] = {}
        for m in matches[:MAX_MATCHES]:
            mid = str(m.get("id", "")).strip()
            home, away = str(m.get("home", "")).strip(), str(m.get("away", "")).strip()
            if mid and home and away:
                valid.append((mid, home, away, m.get("ts")))
                hm[mid] = m.get("hhmm")
                try:
                    tzs[mid] = int(m.get("tz", 0) or 0)
                except (TypeError, ValueError):
                    tzs[mid] = 0
        if not valid:
            return results
        if not self._ensure_index():
            left = int(self.cooldown_left() // 60) + 1
            if self.cooldown_left() > 0:
                return {mid: {"status": "budget",
                              "reason": f"a szolgáltató ideiglenesen korlátoz (429), kb. {left} perc múlva újra"}
                        for mid, *_ in valid}
            return {mid: {"status": "pending" if self._index_busy() else "error",
                          "reason": "a szerver még tölti az eseménylistát" if self._index_busy()
                          else (self.last_error or "eseménylista sikertelen")}
                    for mid, *_ in valid}
        if not self._fetch_lock.acquire(timeout=LOCK_WAIT_S):     # másik kérés tölt: ne várjunk a végtelenségig
            for mid, home, away, ts in valid:
                ev = self.match_event(home, away, float(ts) if ts else None)
                c = self._event_odds.get(ev["id"]) if ev else None
                results[mid] = ({"status": "ok" if c[1] else "empty", "event": {"id": ev["id"], "home": ev["home"],
                                "away": ev["away"], "date": ev["date"], "league": ev["league"]}, "books": c[1],
                                "age_s": int(now - c[0])} if c else {"status": "pending"})
            return results
        pending_ids: List[str] = []
        try:
            mapping: Dict[str, dict] = {}
            for mid, home, away, ts in valid:
                nf = self._notfound.get(mid)
                if nf and now - nf < NOTFOUND_TTL_S:
                    results[mid] = {"status": "notfound"}
                    continue
                try:
                    tsf = float(ts) if ts else None
                except (TypeError, ValueError):
                    tsf = None
                tod = None
                try:
                    hhmm = str(hm.get(mid, "") or "")
                    if re.match(r"^\d{1,2}:\d{2}$", hhmm):
                        tod = int(hhmm.split(":")[0]) * 60 + int(hhmm.split(":")[1])
                except Exception:
                    tod = None
                ev = self.match_event(home, away, tsf, tod, tzs.get(mid, 0))
                if not ev:
                    self._notfound[mid] = now
                    results[mid] = {"status": "notfound"}
                    continue
                mapping[mid] = ev
                c = self._event_odds.get(ev["id"])
                if not c or now - c[0] >= odds_ttl(ev.get("ts"), now):
                    if ev["id"] not in pending_ids:
                        pending_ids.append(ev["id"])
            # a legközelebb kezdődők kerülnek előre (ha több a lejárt, mint amennyit egy kérésben lekérünk)
            ts_of = {ev["id"]: (ev.get("ts") or 1e18) for ev in mapping.values()}
            pending_ids.sort(key=lambda i: ts_of.get(i, 1e18))
            # a kérést 10-esre töltjük fel más, hamarosan kezdődő, lejárt/hiányzó meccsekkel (ugyanannyi kvótáért több meccs)
            if pending_ids and len(pending_ids) % MULTI_SIZE:
                need = MULTI_SIZE - len(pending_ids) % MULTI_SIZE
                have = set(pending_ids)
                extras = [e for e in self._index
                          if e["id"] not in have and e.get("ts") and now - 3600 <= e["ts"] <= now + 36 * 3600
                          and (e["id"] not in self._event_odds
                               or now - self._event_odds[e["id"]][0] >= odds_ttl(e["ts"], now))]
                extras.sort(key=lambda e: e["ts"])
                pending_ids.extend(e["id"] for e in extras[:need])
            chunks = [pending_ids[i:i + MULTI_SIZE] for i in range(0, len(pending_ids), MULTI_SIZE)][:MAX_MULTI_PER_CALL]
            chunks = chunks if self._budget_ok() else []
            if len(chunks) == 1:
                self._fetch_multi(chunks[0])
            elif chunks:
                with ThreadPoolExecutor(max_workers=2) as ex:     # a 10-es csomagok párhuzamosan (óvatosan, a szolgáltató korlátoz)
                    list(ex.map(self._fetch_multi, chunks))
            for mid, ev in mapping.items():
                c = self._event_odds.get(ev["id"])
                if not c:
                    results[mid] = {"status": "budget" if (not self._budget_ok() or self.cooldown_left() > 0) else "pending",
                                    "reason": self.last_error or ""}
                    continue
                books = c[1]
                stale = now - c[0] >= odds_ttl(ev.get("ts"), now)     # lejárt, de jobb a régi adat, mint a hibaüzenet
                results[mid] = {
                    "stale": stale,
                    "status": "ok" if books else "empty",
                    "event": {"id": ev["id"], "home": ev["home"], "away": ev["away"], "date": ev["date"],
                              "league": ev["league"]},
                    "books": books,
                    "age_s": int(now - c[0]),
                }
        finally:
            self._fetch_lock.release()
        if self._dirty or pending_ids:
            self._save()
        return results

    def stats(self) -> dict:
        return {"configured": self.configured, "calls_total": self.calls_total, "budget": self.budget(),
                "index_events": len(self._index), "index_age_s": int(self._clock() - self._index_at) if self._index else None,
                "cached_events": len(self._event_odds), "last_error": self.last_error,
                "cooldown_s": int(self.cooldown_left()), "rate_limited": self._fails429}
