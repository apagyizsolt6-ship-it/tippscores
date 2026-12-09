import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

import requests

from tippserver.api import create_app
from tippserver.config import Config
from tippserver.fcm import DryRunSender
from tippserver.provider import LiveProvider
from tippserver.proxy import CachedProxy, ttl_for


class R:
    def __init__(self, code=200, body=b'{"a":1}'):
        self.status_code, self.content = code, body
        self.headers = {"Content-Type": "application/json"}


class Clock:
    def __init__(self):
        self.t = 1_000_000.0

    def __call__(self):
        return self.t


class Up:
    def __init__(self, *responses):
        self.responses = list(responses)
        self.calls = []

    def __call__(self, url, params=None, timeout=None):
        self.calls.append((url, dict(params or [])))
        r = self.responses.pop(0) if len(self.responses) > 1 else self.responses[0]
        if isinstance(r, Exception):
            raise r
        return r


class ProxyTest(unittest.TestCase):
    def mk(self, *resp, **kw):
        up, clk = Up(*resp), Clock()
        return CachedProxy("http://x/api", "KEY", http_get=up, clock=clk, **kw), up, clk

    def test_ttl_table(self):
        self.assertEqual(ttl_for("matches/live"), 15)
        self.assertEqual(ttl_for("matches/live/123/stats"), 15)
        self.assertEqual(ttl_for("odds/live"), 15)
        self.assertEqual(ttl_for("leagues/seasons"), 86400)
        self.assertEqual(ttl_for("teams/55"), 6 * 3600)
        self.assertEqual(ttl_for("leagues/9/standings"), 600)

    def test_hit_and_expiry_and_key_injection(self):
        p, up, clk = self.mk(R())
        self.assertEqual(p.fetch("matches/live", [("access_key", "PHONE")])[3], "MISS")
        self.assertEqual(up.calls[0][1], {"access_key": "KEY"})
        self.assertEqual(p.fetch("matches/live", [])[3], "HIT")
        clk.t += 16
        self.assertEqual(p.fetch("matches/live", [])[3], "MISS")
        self.assertEqual(len(up.calls), 2)
        self.assertEqual(p.stats()["upstream_today"], 2)

    def test_query_order_irrelevant(self):
        p, up, _ = self.mk(R())
        p.fetch("matches/daily", [("a", "1"), ("b", "2")])
        self.assertEqual(p.fetch("matches/daily", [("b", "2"), ("a", "1")])[3], "HIT")

    def test_errors_not_cached(self):
        p, up, _ = self.mk(R(404, b"nf"), R())
        self.assertEqual(p.fetch("teams/1", [])[0], 404)
        self.assertEqual(p.fetch("teams/1", [])[3], "MISS")

    def test_stale_if_error(self):
        p, up, clk = self.mk(R(), requests.ConnectionError("x"))
        p.fetch("matches/live", [])
        clk.t += 60
        code, body, _, st = p.fetch("matches/live", [])
        self.assertEqual((code, st), (200, "STALE"))

    def test_error_without_cache_is_502(self):
        p, _, _ = self.mk(requests.ConnectionError("x"))
        self.assertEqual(p.fetch("matches/live", [])[0], 502)

    def test_daily_limit(self):
        p, up, _ = self.mk(R(), daily_limit=1)
        p.fetch("teams/1", [])
        self.assertEqual(p.fetch("teams/2", [])[0], 429)
        self.assertEqual(len(up.calls), 1)

    def test_memory_cap(self):
        p, _, _ = self.mk(R(body=b"x" * 400), max_bytes=1000)
        for i in range(10):
            p.fetch(f"teams/{i}", [])
        self.assertLessEqual(p.stats()["cache_kb"] * 1024, 1000)

    def test_path_validation(self):
        for bad in ["", "../x", "/etc", "a b", "a?b", "http://x"]:
            self.assertFalse(CachedProxy.valid_path(bad), bad)
        self.assertTrue(CachedProxy.valid_path("leagues/1204/matches"))


class NoProv(LiveProvider):
    def fetch_live(self):
        return []


class RouteTest(unittest.TestCase):
    def test_route_auth_and_health(self):
        d = tempfile.mkdtemp()
        cfg = Config(statpal_key="K", family_code="fam", db_path=os.path.join(d, "t.db"), run_worker=False)
        app = create_app(cfg, NoProv(), DryRunSender())
        up = Up(R())
        app.config["proxy"]._get = up
        c = app.test_client()
        self.assertEqual(c.get("/statpal/matches/live").status_code, 401)
        r = c.get("/statpal/matches/live?access_key=zzz", headers={"X-Family-Code": "fam"})
        self.assertEqual((r.status_code, r.headers["X-Cache"]), (200, "MISS"))
        r = c.get("/statpal/matches/live", headers={"X-Family-Code": "fam"})
        self.assertEqual(r.headers["X-Cache"], "HIT")
        self.assertEqual(c.get("/statpal/a..b/x", headers={"X-Family-Code": "fam"}).status_code, 400)
        self.assertEqual(c.get("/health").get_json()["proxy"]["upstream_today"], 1)
        self.assertEqual(up.calls[0][1], {"access_key": "K"})


if __name__ == "__main__":
    unittest.main()
