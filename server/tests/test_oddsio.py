import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from tippserver.oddsio import OddsIo, summarize_odds


class R:
    def __init__(self, code=200, obj=None, body=None, headers=None):
        import json
        self.status_code = code
        self.content = body if body is not None else json.dumps(obj).encode()
        self.headers = headers or {}
        self._obj = obj

    def json(self):
        import json
        return json.loads(self.content)


ODDS = {
    "id": 1, "home": "A", "away": "B",
    "bookmakers": {
        "Tippmix": [
            {"name": "ML", "odds": [{"home": "2.0", "draw": "3.0", "away": "3.5"}]},
            {"name": "Totals", "odds": [{"hdp": 2.5, "over": "1.9", "under": "1.9"}, {"hdp": 3.5}]},
            {"name": "Both Teams To Score", "odds": [{"yes": "1.8", "no": "1.9"}]},
        ],
        "TippmixPRO": [{"name": "Corners Totals", "odds": [{"hdp": 9.5}]}],
    },
}


class Clock:
    t = 1000.0

    def __call__(self):
        return self.t


class OddsIoTest(unittest.TestCase):
    def test_summary(self):
        s = summarize_odds(ODDS)
        self.assertTrue(s["Tippmix"]["has_1x2"])
        self.assertTrue(s["Tippmix"]["has_btts"])
        self.assertTrue(s["Tippmix"]["has_totals"])
        self.assertFalse(s["Tippmix"]["has_corners"])
        self.assertEqual(s["Tippmix"]["lines"], 4)
        self.assertTrue(s["TippmixPRO"]["has_corners"])
        self.assertEqual(summarize_odds({}), {})

    def test_check_flow_and_no_key_leak(self):
        calls = []

        def get(url, params=None, timeout=None):
            calls.append((url, dict(params)))
            if "events/search" in url:
                return R(obj=[{"id": 1, "home": "A", "away": "B", "date": "d"}, {"id": 2, "home": "C", "away": "D"}])
            return R(obj=ODDS, headers={"x-ratelimit-remaining": "98"})

        clk = Clock()
        o = OddsIo("SECRETKEY", http_get=get, clock=clk)
        res = o.check("A", limit=2)
        self.assertEqual(len(calls), 3)  # 1 keresés + 2 szorzólekérés
        self.assertEqual(calls[1][1]["bookmakers"], "Tippmix,TippmixPRO")
        self.assertEqual(res["events_found"], 2)
        self.assertEqual(res["checked"][0]["bookmakers"]["Tippmix"]["markets"], 3)
        self.assertEqual(res["rate"], {"x-ratelimit-remaining": "98"})
        self.assertNotIn("SECRETKEY", str(res))
        again = o.check("A", limit=2)
        self.assertTrue(again["cached"])
        self.assertEqual(len(calls), 3)

    def test_error_masks_key(self):
        def get(url, params=None, timeout=None):
            return R(401, body=b"bad key SECRETKEY")

        o = OddsIo("SECRETKEY", http_get=get, clock=Clock())
        res = o.check("x")
        self.assertFalse(res["events_call"]["ok"])
        self.assertNotIn("SECRETKEY", str(res))

    def test_not_configured_and_throttle(self):
        self.assertIn("error", OddsIo("").check("x"))
        o = OddsIo("K", http_get=lambda *a, **k: R(500, body=b"x"), clock=Clock())
        o.check("a")
        self.assertIn("error", o.check("b"))  # 20 mp-en belül


if __name__ == "__main__":
    unittest.main()
