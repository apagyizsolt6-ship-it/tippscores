"""Gyorsítótáras StatPal proxy: a családi telefonok ugyanazt a választ kapják,
a szerver pedig útvonal-típusonként rövid/hosszú TTL-lel csak ritkán kérdez a StatPal-tól.

- az access_key-t a szerver adja hozzá (a telefonon nem kell kulcs a szerver felé)
- egyidejű azonos kérések összevonása (single-flight)
- hibás válasz (nem 200) nem kerül a gyorsítótárba
- upstream hiba esetén régi (lejárt) válasz is kiadható (stale-if-error)
- napi upstream-hívásszámláló (UTC nap), opcionális napi plafon
"""
import re
import threading
import time
from collections import OrderedDict
from datetime import datetime, timezone
from typing import Callable, Dict, List, Optional, Tuple

import requests

_SAFE_PATH = re.compile(r"^[A-Za-z0-9_\-./]+$")

# (minta, TTL másodperc) – az első találat nyer
_TTL_RULES: List[Tuple[re.Pattern, int]] = [
    (re.compile(r"(^|/)live(/|$)|odds/live|live-storylines|live-"), 15),
    (re.compile(r"^matches/daily"), 60),
    (re.compile(r"team-lineups|rosters"), 120),
    (re.compile(r"leagues/seasons"), 86400),
    (re.compile(r"^leagues/[^/]+/(standings|stats)"), 600),
    (re.compile(r"^leagues/[^/]+/matches"), 300),
    (re.compile(r"^(teams|players|coaches)/"), 6 * 3600),
    (re.compile(r"head-to-head"), 6 * 3600),
    (re.compile(r"predictions|weather-forecast"), 3600),
]
DEFAULT_TTL = 120


def ttl_for(path: str) -> int:
    for rx, ttl in _TTL_RULES:
        if rx.search(path):
            return ttl
    return DEFAULT_TTL


class _Entry:
    __slots__ = ("body", "ctype", "at", "ttl")

    def __init__(self, body: bytes, ctype: str, at: float, ttl: int):
        self.body, self.ctype, self.at, self.ttl = body, ctype, at, ttl


class CachedProxy:
    def __init__(
        self,
        base: str,
        key: str,
        max_bytes: int = 40 * 1024 * 1024,
        daily_limit: int = 0,
        http_get: Optional[Callable] = None,
        clock: Callable[[], float] = time.time,
        timeout: float = 15.0,
    ):
        self.base = base.rstrip("/")
        self.key = key
        self.max_bytes = max_bytes
        self.daily_limit = daily_limit
        self._get = http_get or requests.get
        self._clock = clock
        self.timeout = timeout
        self._cache: "OrderedDict[str, _Entry]" = OrderedDict()
        self._size = 0
        self._lock = threading.Lock()
        self._inflight: Dict[str, threading.Event] = {}
        self._day = ""
        self.upstream_today = 0
        self.hits = 0
        self.misses = 0

    # ---- számláló ----
    def _count_upstream(self) -> None:
        day = datetime.fromtimestamp(self._clock(), timezone.utc).strftime("%Y-%m-%d")
        with self._lock:
            if day != self._day:
                self._day, self.upstream_today = day, 0
            self.upstream_today += 1

    def _over_limit(self) -> bool:
        if not self.daily_limit:
            return False
        day = datetime.fromtimestamp(self._clock(), timezone.utc).strftime("%Y-%m-%d")
        with self._lock:
            return day == self._day and self.upstream_today >= self.daily_limit

    # ---- gyorsítótár ----
    def _put(self, k: str, e: _Entry) -> None:
        with self._lock:
            old = self._cache.pop(k, None)
            if old:
                self._size -= len(old.body)
            if len(e.body) > self.max_bytes // 4:
                return
            self._cache[k] = e
            self._size += len(e.body)
            while self._size > self.max_bytes and self._cache:
                _, ev = self._cache.popitem(last=False)
                self._size -= len(ev.body)

    def _peek(self, k: str) -> Optional[_Entry]:
        with self._lock:
            e = self._cache.get(k)
            if e:
                self._cache.move_to_end(k)
            return e

    @staticmethod
    def valid_path(path: str) -> bool:
        return bool(path) and len(path) < 200 and ".." not in path and bool(_SAFE_PATH.match(path)) and not path.startswith("/")

    def fetch(self, path: str, query: List[Tuple[str, str]]) -> Tuple[int, bytes, str, str]:
        """(státusz, törzs, content-type, X-Cache: HIT|MISS|STALE|ERROR)"""
        q = sorted((k, v) for k, v in query if k != "access_key")
        k = path + "?" + "&".join(f"{a}={b}" for a, b in q)
        ttl = ttl_for(path)
        now = self._clock()

        e = self._peek(k)
        if e and now - e.at < e.ttl:
            self.hits += 1
            return 200, e.body, e.ctype, "HIT"

        # single-flight
        with self._lock:
            ev = self._inflight.get(k)
            leader = ev is None
            if leader:
                ev = threading.Event()
                self._inflight[k] = ev
        if not leader:
            ev.wait(self.timeout + 5)
            e2 = self._peek(k)
            if e2 and self._clock() - e2.at < e2.ttl:
                self.hits += 1
                return 200, e2.body, e2.ctype, "HIT"
            return self._stale_or_error(e2 or e, 502)

        try:
            if self._over_limit():
                return self._stale_or_error(e, 429)
            self.misses += 1
            self._count_upstream()
            try:
                r = self._get(f"{self.base}/{path}", params=q + [("access_key", self.key)], timeout=self.timeout)
            except requests.RequestException:
                return self._stale_or_error(e, 502)
            ctype = r.headers.get("Content-Type", "application/json")
            if r.status_code == 200 and r.content:
                self._put(k, _Entry(r.content, ctype, self._clock(), ttl))
                return 200, r.content, ctype, "MISS"
            if r.status_code >= 500:
                return self._stale_or_error(e, r.status_code)
            # 4xx: továbbadjuk, nem gyorsítótárazzuk
            return r.status_code, r.content, ctype, "ERROR"
        finally:
            with self._lock:
                self._inflight.pop(k, None)
            ev.set()

    def _stale_or_error(self, e: Optional[_Entry], code: int) -> Tuple[int, bytes, str, str]:
        if e and self._clock() - e.at < max(e.ttl * 10, 600):
            return 200, e.body, e.ctype, "STALE"
        return code, b'{"error":"upstream"}', "application/json", "ERROR"

    def stats(self) -> dict:
        with self._lock:
            return {
                "upstream_today": self.upstream_today,
                "cache_entries": len(self._cache),
                "cache_kb": self._size // 1024,
                "hits": self.hits,
                "misses": self.misses,
            }
