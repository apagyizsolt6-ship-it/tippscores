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


def mk(responses=None):
    calls = []

    def get(url, params=None, timeout=None):
        calls.append((url, dict(params)))
        if "events/search" in url:
            q = params["query"].lower()
            ev = [{"id": 7, "home": "AJ Auxerre", "away": "Toulouse FC", "date": "2026-12-12T20:00:00Z"},
                  {"id": 8, "home": "Nantes", "away": "Lyon", "date": "2026-12-12T20:00:00Z"}]
            return R(obj=[e for e in ev if q.split()[0] in (e["home"] + e["away"]).lower()])
        return R(obj=ODDS)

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

    def test_names(self):
        self.assertEqual(T.norm_name("AJ Auxerre"), "aj auxerre")
        self.assertGreaterEqual(T.similarity("auxerre", "aj auxerre"), 60)
        self.assertEqual(T.book_key("TippmixPRO"), "pro")

    def test_garbage(self):
        self.assertEqual(T.normalize_event_odds({})["x12"] if "x12" in T.normalize_event_odds({}) else None, None)
        self.assertEqual(T.normalize_book("nope")["totals"], {})


class ServiceTest(unittest.TestCase):
    def test_lookup_and_cache(self):
        svc, calls = mk()
        r = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse", "ts": 1797100000}])
        # a 2026-12-12T20:00Z = 1797105600; a különbség < 36 óra
        self.assertEqual(r["m1"]["status"], "ok")
        self.assertEqual(r["m1"]["event"]["id"], 7)
        self.assertEqual(r["m1"]["books"]["tippmix"]["x12"][0], 3.85)
        n = len(calls)
        self.assertEqual(n, 2)  # 1 keresés + 1 szorzólekérés
        r2 = svc.lookup([{"id": "m1", "home": "Auxerre", "away": "Toulouse"}])
        self.assertEqual(r2["m1"]["status"], "ok")
        self.assertIn("age_s", r2["m1"])
        self.assertEqual(len(calls), n)
        self.assertNotIn("SECRETKEY", str(r))
        self.assertEqual(calls[1][1]["bookmakers"], "Tippmix,TippmixPRO")

    def test_notfound_cached(self):
        svc, calls = mk()
        r = svc.lookup([{"id": "x", "home": "Zzzzz", "away": "Qqqqq"}])
        self.assertEqual(r["x"]["status"], "notfound")
        n = len(calls)
        svc.lookup([{"id": "x", "home": "Zzzzz", "away": "Qqqqq"}])
        self.assertEqual(len(calls), n)

    def test_wrong_date_rejected(self):
        svc, _ = mk()
        r = svc.lookup([{"id": "d", "home": "Auxerre", "away": "Toulouse", "ts": 1700000000}])
        self.assertEqual(r["d"]["status"], "notfound")

    def test_batch_limit_and_budget(self):
        svc, calls = mk()
        ms = [{"id": f"m{i}", "home": "Auxerre", "away": "Toulouse"} for i in range(10)]
        r = svc.lookup(ms)
        self.assertEqual(sum(1 for v in r.values() if v["status"] == "pending"), 4)
        T.HOUR_CAP = 3
        try:
            svc2, calls2 = mk()
            r2 = svc2.lookup([{"id": "a", "home": "Auxerre", "away": "Toulouse"}, {"id": "b", "home": "Nantes", "away": "Lyon"},
                              {"id": "c", "home": "Auxerre", "away": "Toulouse"}])
            self.assertLessEqual(len(calls2), 3)
            self.assertTrue(any(v["status"] in ("budget", "error") for v in r2.values()))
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


if __name__ == "__main__":
    unittest.main()
