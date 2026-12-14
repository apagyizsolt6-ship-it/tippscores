import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

import requests

from tippserver.api import create_app
from tippserver.config import Config
from tippserver.fcm import DryRunSender
from tippserver.provider import LiveProvider
from tippserver import tippmix as T


class R:
    def __init__(self, code=200, obj=None):
        self.status_code = code
        self._obj = obj
        self.content = b"x"
        self.headers = {}

    def json(self):
        if self._obj is None:
            raise ValueError
        return self._obj


ODDS = {
    "id": 7, "home": "Auxerre", "away": "Toulouse",
    "bookmakers": {
        "Tippmix": [
            {"name": "ML", "odds": [{"home": "3.85", "draw": "3.50", "away": "1.71"}]},
            {"name": "Draw No Bet", "odds": [{"home": "2.72", "away": "1.35"}]},
            {"name": "Totals", "odds": [{"hdp": 2.5, "over": "1.9", "under": "1.95"}, {"hdp": 3.5, "over": "3.1", "under": "1.3"}]},
            {"name": "Both Teams To Score", "odds": [{"yes": "1.65", "no": "1.99"}]},
            {"name": "BTTS & Totals", "odds": [
                {"hdp": 2.5, "name": "Yes / Over", "odd": "1.92"},
                {"hdp": 2.5, "name": "No / Under", "odd": "2.32"},
                {"hdp": 3.5, "yes_over": "3.10", "no_under": "2.18"},
            ]},
            {"name": "Totals HT", "odds": [{"hdp": 0.5, "over": "1.4", "under": "2.7"}]},
        ],
        "TippmixPRO": [{"name": "Moneyline", "odds": [{"home": "4.15", "draw": "3.7", "away": "1.88"}]}],
    },
}


class NoProv(LiveProvider):
    def fetch_live(self):
        return []


class Clock:
    t = 10_000.0

    def __call__(self):
        return self.t


EVENTS = [
    {"id": 7, "home": "AJ Auxerre", "away": "Toulouse FC", "date": "2026-12-12T20:00:00Z", "league": {"name": "Ligue 1"}},
    {"id": 8, "home": "Nantes", "away": "Lyon", "date": "2026-12-12T20:00:00Z", "league": {"name": "Ligue 1"}},
    {"id": 9, "home": "Inter Milan", "away": "AC Milan", "date": "2026-12-13T19:45:00Z", "league": {"name": "Serie A"}},
]


def mk():
    calls = []

    def get(url, params=None, timeout=None):
        calls.append((url, dict(params)))
        if url.endswith("/events"):
            return R(obj=EVENTS if params.get("bookmaker") == "Tippmix" else EVENTS[:1])
        ids = params["eventIds"].split(",")
        return R(obj=[{**ODDS, "id": int(i)} for i in ids if i != "9"])   # a 9-es nem jön vissza

    return T.TippmixService("SECRETKEY", http_get=get, clock=Clock()), calls


class NormalizeTest(unittest.TestCase):
    def test_book(self):
        b = T.normalize_event_odds(ODDS)
        tm, pro = b["tippmix"], b["pro"]
        self.assertEqual(tm["x12"], [3.85, 3.5, 1.71])
        self.assertEqual(pro["x12"], [4.15, 3.7, 1.88])
        self.assertEqual(tm["dnb"], [2.72, 1.35])
        self.assertEqual(tm["totals"]["2.5"], [1.9, 1.95])
        self.assertEqual(tm["btts"], [1.65, 1.99])
        self.assertEqual(tm["combos"]["2.5"], {"yes/over": 1.92, "no/under": 2.32})
        self.assertEqual(tm["combos"]["3.5"], {"yes/over": 3.1, "no/under": 2.18})
        self.assertNotIn("0.5", tm["totals"])           # félidős vonal nem kerül a fő gólszámba
        self.assertIn("Totals HT", tm["other"])

    def test_combo_only_from_btts_total_market(self):
        odds = {"id": 1, "bookmakers": {"Tippmix": [
            {"name": "1st Half BTTS & Totals", "odds": [{"hdp": 3.5, "yes_over": "20.00", "no_under": "1.01"}]},
            {"name": "Team Total & BTTS", "odds": [{"hdp": 3.5, "yes_over": "15.00"}]},
            {"name": "Corners & BTTS", "odds": [{"hdp": 3.5, "yes_over": "12.00"}]},
            {"name": "BTTS & Totals", "odds": [{"hdp": 3.5, "yes_over": "5.50", "no_under": "1.60"}]},
            {"name": "BTTS & Total Goals", "odds": [{"hdp": 3.5, "yes_over": "9.99"}]},
        ]}}
        b = T.normalize_event_odds(odds)["tippmix"]
        self.assertEqual(b["combos"]["3.5"]["yes/over"], 5.5)      # a főpiac értéke marad
        self.assertEqual(b["combos"]["3.5"]["no/under"], 1.6)

    def test_names(self):
        self.assertEqual(T.norm_name("AJ Auxerre"), "aj auxerre")
        self.assertGreaterEqual(T.similarity("auxerre", "aj auxerre"), 60)
        self.assertEqual(T.book_key("TippmixPRO"), "pro")

    def test_garbage(self):
        self.assertEqual(T.normalize_event_odds({})["x12"] if "x12" in T.normalize_event_odds({}) else None, None)
        self.assertEqual(T.normalize_book("nope")["totals"], {})


class ServiceTest(unittest.TestCase):
    def test_async_index_and_stale_served(self):
        svc, calls = mk()
        svc._sync = False                      # éles mód: háttérszálas indexfrissítés
        r = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        self.assertEqual(r["m1"]["status"], "ok")
        # lejárt index: azonnal a régivel válaszol, a frissítés a háttérben megy
        svc._clock.t += T.INDEX_TTL_S + 10 if hasattr(svc._clock, "t") else 0
        r2 = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        self.assertIn(r2["m1"]["status"], ("ok", "pending"))

    def test_lookup_and_cache(self):
        svc, calls = mk()
        r = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse", "ts": 1797100000}])
        self.assertEqual(r["m1"]["status"], "ok")
        self.assertEqual(r["m1"]["event"]["id"], "7")
        self.assertEqual(r["m1"]["event"]["league"], "Ligue 1")
        self.assertEqual(r["m1"]["books"]["tippmix"]["x12"][0], 3.85)
        # 2 eseménylista (Tippmix, PRO) + 1 csomagos szorzólekérés
        self.assertEqual(len(calls), 3)
        self.assertEqual(calls[0][1]["bookmaker"], "Tippmix")
        self.assertEqual(calls[1][1]["bookmaker"], "TippmixPRO")
        self.assertEqual(calls[2][1]["bookmakers"], "Tippmix,TippmixPRO")
        n = len(calls)
        r2 = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        self.assertEqual(r2["m1"]["status"], "ok")
        self.assertEqual(len(calls), n)
        self.assertNotIn("SECRETKEY", str(r))

    def test_many_matches_one_multi_call(self):
        svc, calls = mk()
        r = svc.lookup([
            {"id": "a", "home": "Auxerre", "away": "Toulouse"},
            {"id": "b", "home": "Nantes", "away": "Lyon"},
            {"id": "c", "home": "Inter", "away": "Milan"},      # az esemény megvan, de szorzó nem jött
            {"id": "d", "home": "Zzzzz", "away": "Qqqqq"},
        ])
        multi = [c for c in calls if c[0].endswith("odds/multi")]
        self.assertEqual(len(multi), 1)
        self.assertEqual(sorted(multi[0][1]["eventIds"].split(",")), ["7", "8", "9"])
        self.assertEqual(r["a"]["status"], "ok")
        self.assertEqual(r["b"]["status"], "ok")
        self.assertEqual(r["c"]["status"], "empty")
        self.assertEqual(r["d"]["status"], "notfound")

    def test_ttl_tiers(self):
        now = 1000.0
        self.assertEqual(T.odds_ttl(now + 30 * 3600, now), 12 * 3600)
        self.assertEqual(T.odds_ttl(now + 10 * 3600, now), 8 * 3600)
        self.assertEqual(T.odds_ttl(now + 3 * 3600, now), 4 * 3600)
        self.assertEqual(T.odds_ttl(now + 1800, now), 2 * 3600)
        self.assertEqual(T.odds_ttl(None, now), T.ODDS_TTL_S)

    def test_stale_served_without_budget(self):
        svc, calls = mk()
        r = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        self.assertEqual(r["m1"]["status"], "ok")
        self.assertFalse(r["m1"]["stale"])
        svc._clock.t += 13 * 3600
        T.HOUR_CAP = 0
        try:
            r2 = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        finally:
            T.HOUR_CAP = 85
        self.assertEqual(r2["m1"]["status"], "ok")
        self.assertTrue(r2["m1"]["stale"])

    def test_chunk_topped_up_with_soon_events(self):
        svc, calls = mk()
        svc._clock.t = T.parse_date("2026-12-12T19:00:00Z")
        svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        multi = [c for c in calls if c[0].endswith("odds/multi")]
        self.assertEqual(len(multi), 1)
        self.assertEqual(sorted(multi[0][1]["eventIds"].split(",")), ["7", "8", "9"])

    def test_persistence_roundtrip(self):
        import tempfile
        path = os.path.join(tempfile.mkdtemp(), "c.json")
        calls = []

        def get(url, params=None, timeout=None):
            calls.append(url)
            if url.endswith("/events"):
                return R(obj=EVENTS if params.get("bookmaker") == "Tippmix" else EVENTS[:1])
            return R(obj=[{**ODDS, "id": int(i)} for i in params["eventIds"].split(",")])

        clock = Clock()
        a = T.TippmixService("K", http_get=get, clock=clock, persist_path=path)
        a.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        a._save(force=True)
        n = len(calls)
        b = T.TippmixService("K", http_get=get, clock=clock, persist_path=path)
        r = b.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        self.assertEqual(r["m1"]["status"], "ok")
        self.assertEqual(len(calls), n)               # újraindítás után sem kér újra
        self.assertGreaterEqual(b.budget()["day"], 1)  # a kvótaszámláló is megmaradt

    def test_429_cooldown_stops_hammering(self):
        calls = []

        def get(url, params=None, timeout=None):
            calls.append(url)
            return R(429)

        clock = Clock()
        svc = T.TippmixService("K", http_get=get, clock=clock)
        r = svc.lookup([{"id": "m", "home": "Auxerre", "away": "Toulouse"}])
        self.assertIn(r["m"]["status"], ("budget", "error"))
        n = len(calls)
        self.assertLessEqual(n, 2)                       # nincs újrapróbálás 429-nél
        for _ in range(5):
            r = svc.lookup([{"id": "m", "home": "Auxerre", "away": "Toulouse"}])
        self.assertEqual(len(calls), n)                  # a várakozás alatt nincs új kérés
        self.assertEqual(r["m"]["status"], "budget")
        self.assertGreater(svc.stats()["cooldown_s"], 0)
        clock.t += T.COOLDOWN_BASE_S + 5
        svc.lookup([{"id": "m", "home": "Auxerre", "away": "Toulouse"}])
        self.assertGreater(len(calls), n)                # letelt: újra próbálkozik

    def test_wrong_date_rejected(self):
        svc, _ = mk()
        r = svc.lookup([{"id": "d", "home": "Auxerre", "away": "Toulouse", "ts": 1700000000}])
        self.assertEqual(r["d"]["status"], "notfound")

    def test_fuzzy_names(self):
        svc, _ = mk()
        r = svc.lookup([{"id": "i", "home": "Inter", "away": "AC Milan"}])
        self.assertEqual(r["i"]["event"]["id"], "9")

    def test_multi_call_limit_and_budget(self):
        svc, calls = mk()
        T.MAX_MULTI_PER_CALL = 1
        try:
            svc.lookup([{"id": "a", "home": "Auxerre", "away": "Toulouse"}])
        finally:
            T.MAX_MULTI_PER_CALL = 6
        T.HOUR_CAP = 2
        try:
            svc2, calls2 = mk()
            r2 = svc2.lookup([{"id": "a", "home": "Auxerre", "away": "Toulouse"}])
            self.assertLessEqual(len(calls2), 2)
            self.assertIn(r2["a"]["status"], ("budget", "pending", "error"))
        finally:
            T.HOUR_CAP = 85

    def test_error_masks_key(self):
        def get(url, params=None, timeout=None):
            raise requests.ConnectionError("https://x?apiKey=SECRETKEY")
        svc = T.TippmixService("SECRETKEY", http_get=get, clock=Clock())
        r = svc.lookup([{"id": "e", "home": "Auxerre", "away": "Toulouse"}])
        self.assertEqual(r["e"]["status"], "error")
        self.assertNotIn("SECRETKEY", str(r))


class ApiTest(unittest.TestCase):
    def app(self, key="K"):
        import tempfile
        svc, _ = mk()
        svc.key = key
        cfg = Config(family_code="fam", db_path=os.path.join(tempfile.mkdtemp(), "d.db"), run_worker=False, oddsio_key=key)
        return create_app(cfg, provider=NoProv(), sender=DryRunSender(), tippmix_service=svc).test_client()

    def test_endpoint(self):
        c = self.app()
        self.assertEqual(c.post("/v1/tippmix", json={"matches": []}).status_code, 401)
        h = {"X-Family-Code": "fam"}
        self.assertEqual(c.post("/v1/tippmix", json={}, headers=h).status_code, 400)
        r = c.post("/v1/tippmix", json={"matches": [{"id": "1", "home": "Auxerre", "away": "Toulouse"}]}, headers=h)
        self.assertEqual(r.status_code, 200)
        self.assertEqual(r.json["results"]["1"]["status"], "ok")
        self.assertIn("budget", r.json)
        self.assertIn("tippmix", c.get("/health").json)

    def test_unconfigured(self):
        c = self.app(key="")
        r = c.post("/v1/tippmix", json={"matches": []}, headers={"X-Family-Code": "fam"})
        self.assertEqual(r.status_code, 503)


class UnknownNamesTest(unittest.TestCase):
    def test_structure_based_markets(self):
        book = T.normalize_book([
            {"name": "Full Time Result", "odds": [{"home": "2.15", "draw": "3.5", "away": "2.64"}]},
            {"name": "Goal / No Goal", "odds": [{"yes": "1.8", "no": "1.9"}]},
            {"name": "Total Goals", "odds": [{"hdp": 2.5, "over": "1.85", "under": "1.95"}]},
            {"name": "Double Chance", "odds": [{"home": "1.2", "draw": "1.3", "away": "1.4"}]},
        ])
        self.assertEqual(book["x12"], [2.15, 3.5, 2.64])
        self.assertEqual(book["btts"], [1.8, 1.9])
        self.assertEqual(book["totals"]["2.5"], [1.85, 1.95])

    def test_known_names_unchanged(self):
        book = T.normalize_book([
            {"name": "ML", "odds": [{"home": "1.5", "draw": "4", "away": "6"}]},
            {"name": "Draw No Bet", "odds": [{"home": "1.2", "away": "4.5"}]},
        ])
        self.assertEqual(book["x12"], [1.5, 4.0, 6.0])
        self.assertEqual(book["dnb"], [1.2, 4.5])

class FuzzyMatchTest(unittest.TestCase):
    def _svc(self, events):
        svc = T.TippmixService("k", http_get=lambda *a, **k: None)
        svc._index = [dict(e, nh=T.norm_name(e["home"]), na=T.norm_name(e["away"])) for e in events]
        svc._by_pair = {(e["nh"], e["na"]): e for e in svc._index}
        return svc

    def test_short_vs_long_names_with_time(self):
        # 2026-12-12 00:00 UTC = 01:00 helyi (UTC+1)
        ts = 1796169600.0
        svc = self._svc([
            {"id": "1", "home": "La Horquetta Rangers FC", "away": "Eagles Cunupia FC", "ts": ts},
            {"id": "2", "home": "Other Team", "away": "Another Team", "ts": ts},
        ])
        e = svc.match_event("La Horquetta", "Eagles FC", None, tod=60, tz=60)
        self.assertEqual(e["id"], "1")

    def test_women_and_saint_aliases(self):
        svc = self._svc([{"id": "9", "home": "Grenada U20 Women", "away": "St. Vincent and the Grenadines U20 Women", "ts": 1796169600.0}])
        e = svc.match_event("Grenada U20 W", "Saint Vincent and the Grenadines U20 W", None, tod=60, tz=60)
        self.assertIsNotNone(e)

    def test_swapped_sides(self):
        svc = self._svc([{"id": "5", "home": "Estrella", "away": "Deportivo Nacional", "ts": 1796169600.0}])
        e = svc.match_event("Deportivo Nacional", "Estrella", None, tod=60, tz=60)
        self.assertIsNotNone(e)

    def test_no_false_match_different_teams(self):
        svc = self._svc([{"id": "7", "home": "Real Madrid", "away": "Real Betis", "ts": 1796169600.0}])
        self.assertIsNone(svc.match_event("Real Oruro", "Real Potosi", None, tod=60, tz=60))


if __name__ == "__main__":
    unittest.main()


def test_other_market_keeps_many_rows_and_merges_duplicates():
    from tippserver import tippmix as tm
    rows = [{"hdp": 0.5 + i, "home/over": 2.0 + i, "draw/over": 3.0} for i in range(30)]
    book = tm.normalize_book([{"name": "Result & Totals", "odds": rows[:15]},
                              {"name": "Result & Totals", "odds": rows[15:]}])
    lst = book["other"]["Result & Totals"]
    assert len(lst) == 30
    assert lst[-1]["o"]["home/over"] == 31.0
