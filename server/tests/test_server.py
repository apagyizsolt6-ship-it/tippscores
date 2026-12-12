import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from tippserver.api import create_app
from tippserver.config import Config
from tippserver.detector import evaluate, java_hash, notif_base
from tippserver.fcm import DryRunSender, INVALID
from tippserver.provider import LiveProvider, parse_live_feed
from tippserver.store import Store
from tippserver.worker import Worker


def feed(status="35'", hg="0", ag="0", events=None, as_list=False):
    match = {
        "main_id": "555", "status": status,
        "home": {"id": "1", "name": "Alfa FC", "goals": hg},
        "away": {"id": "2", "name": "Beta SC", "goals": ag},
    }
    if events is not None:
        match["events"] = {"event": events}
    league = {"id": "9", "name": "Liga", "match": [match] if as_list else match}
    return {"live_matches": {"updated": "x", "league": [league] if as_list else league}}


def first(payload):
    return parse_live_feed(payload)[0]


class ParseTest(unittest.TestCase):
    def test_object_and_array_forms(self):
        a = first(feed(as_list=False))
        b = first(feed(as_list=True))
        self.assertEqual(a, b)
        self.assertEqual(a["id"], "555")
        self.assertEqual((a["hg"], a["ag"]), (0, 0))

    def test_single_event_object(self):
        m = first(feed(events={"id": "1", "type": "goal", "team": "home", "minute": "12", "player": "Kiss"}))
        self.assertEqual(m["events"][0]["minute"], 12)

    def test_garbage(self):
        self.assertEqual(parse_live_feed({}), [])
        self.assertEqual(parse_live_feed({"live_matches": {"league": "x"}}), [])


class DetectorTest(unittest.TestCase):
    def test_java_hash(self):
        self.assertEqual(java_hash("a"), 97)
        self.assertEqual(java_hash("hello"), 99162322)  # Java: "hello".hashCode()
        self.assertEqual(notif_base("hello"), 99162322 & 0x3FFFFFFF)

    def test_first_sight_silent_midgame(self):
        st, n = evaluate(None, first(feed(status="63'", hg="1")))
        self.assertEqual(n, [])
        self.assertEqual(st["hg"], 1)

    def test_kickoff_on_first_sight(self):
        _, n = evaluate(None, first(feed(status="3'")))
        self.assertEqual([x["type"] for x in n], ["kickoff"])

    def test_goal_with_scorer(self):
        st, _ = evaluate(None, first(feed()))
        ev = [{"id": "e1", "type": "goal", "team": "away", "minute": "36", "player": "Nagy"}]
        st2, n = evaluate(st, first(feed(status="36'", ag="1", events=ev)))
        self.assertEqual(len(n), 1)
        self.assertEqual(n[0]["type"], "goal")
        self.assertIn("Beta SC", n[0]["title"])
        self.assertIn("Nagy 36'", n[0]["body"])
        self.assertEqual(n[0]["notif_id"], java_hash("555") & 0x7FFFFFFF)
        # ugyanaz az állás újra: nincs duplázás
        _, n2 = evaluate(st2, first(feed(status="37'", ag="1", events=ev)))
        self.assertEqual(n2, [])

    def test_cancelled_by_score_drop(self):
        st, _ = evaluate(None, first(feed(status="50'", hg="1")))
        st, n0 = evaluate(st, first(feed(status="52'", hg="0")))
        self.assertEqual(n0, [])                      # az első csökkenést még nem hisszük el
        _, n = evaluate(st, first(feed(status="53'", hg="0")))
        self.assertEqual([x["type"] for x in n], ["cancel"])
        self.assertTrue(n[0]["force"])

    def test_cancelled_by_var_event(self):
        st, _ = evaluate(None, first(feed(status="50'", hg="1")))
        ev = [{"id": "v1", "type": "var", "result": "goal cancelled", "team": "home", "minute": "51"}]
        # a "result" mező a text-be kerül
        payload = feed(status="52'", hg="1", events=ev)
        payload["live_matches"]["league"]["match"]["events"]["event"][0]["result"] = "goal cancelled"
        _, n = evaluate(st, first(payload))
        self.assertEqual([x["type"] for x in n], ["cancel"])

    def test_red_card(self):
        st, _ = evaluate(None, first(feed(status="40'")))
        ev = [{"id": "r1", "type": "redcard", "team": "home", "minute": "41", "player": "Tóth"}]
        _, n = evaluate(st, first(feed(status="41'", events=ev)))
        self.assertEqual([x["type"] for x in n], ["red"])
        self.assertIn("Tóth 41'", n[0]["body"])

    def test_ht_and_ft(self):
        st, _ = evaluate(None, first(feed(status="44'")))
        st, n = evaluate(st, first(feed(status="HT")))
        self.assertEqual([x["type"] for x in n], ["ht"])
        st, n = evaluate(st, first(feed(status="FT")))
        self.assertEqual([x["type"] for x in n], ["ft"])
        _, n = evaluate(st, first(feed(status="FT")))
        self.assertEqual(n, [])


class FakeProvider(LiveProvider):
    def __init__(self):
        self.payload = feed()
        self.fail = False

    def fetch_live(self):
        if self.fail:
            raise RuntimeError("boom")
        return parse_live_feed(self.payload)


class WorkerTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp()
        self.store = Store(os.path.join(self.tmp, "t.db"))
        self.provider = FakeProvider()
        self.sender = DryRunSender()
        self.worker = Worker(self.store, self.provider, self.sender)

    def test_no_devices_no_fetch(self):
        self.provider.fail = True  # ha hívná, elszállna
        self.assertEqual(self.worker.cycle(), 0)

    def test_goal_push_only_to_followers_with_prefs(self):
        self.store.upsert_device("A")
        self.store.set_follows("A", ["555"], [], [])
        self.store.upsert_device("B")
        self.store.set_follows("B", [], ["beta sc"], [])
        self.store.upsert_device("C")
        self.store.set_follows("C", ["999"], [], [])
        self.store.upsert_device("D", {"goal": False})
        self.store.set_follows("D", [], [], ["9"])
        self.assertEqual(self.worker.cycle(), 1)       # első találkozás: csak állapot mentés
        self.assertEqual(self.sender.sent, [])
        self.provider.payload = feed(status="36'", ag="1", events=[
            {"id": "e1", "type": "goal", "team": "away", "minute": "36", "player": "Nagy"}])
        self.worker.cycle()
        tokens = sorted(x["token"] for x in self.sender.sent)
        self.assertEqual(tokens, ["A", "B"])            # C nem követi, D kikapcsolta a gólt
        self.assertEqual(self.sender.sent[0]["data"]["kind"], "GOAL")

    def test_state_survives_restart(self):
        self.store.upsert_device("A")
        self.store.set_follows("A", ["555"], [], [])
        self.worker.cycle()
        worker2 = Worker(self.store, self.provider, self.sender)
        self.provider.payload = feed(status="36'", hg="1")
        worker2.cycle()
        self.assertEqual(len(self.sender.sent), 1)

    def test_invalid_token_removed(self):
        class Bad(DryRunSender):
            def send(self, token, data):
                return INVALID
        self.store.upsert_device("A")
        self.store.set_follows("A", ["555"], [], [])
        w = Worker(self.store, self.provider, Bad())
        w.cycle()
        self.provider.payload = feed(status="36'", hg="1")
        w.cycle()
        self.assertEqual(self.store.devices(), [])


class ApiTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.mkdtemp()
        cfg = Config(family_code="titok", db_path=os.path.join(tmp, "a.db"), run_worker=False)
        self.sender = DryRunSender()
        self.app = create_app(cfg, provider=FakeProvider(), sender=self.sender)
        self.c = self.app.test_client()
        self.h = {"X-Family-Code": "titok"}

    def test_auth(self):
        self.assertEqual(self.c.post("/v1/register", json={"token": "t"}).status_code, 401)
        self.assertEqual(self.c.post("/v1/register", json={"token": "t"}, headers={"X-Family-Code": "rossz"}).status_code, 401)
        self.assertEqual(self.c.post("/v1/register", json={"token": "t"}, headers=self.h).status_code, 200)

    def test_follow_and_health(self):
        r = self.c.post("/v1/follow", headers=self.h, json={
            "token": "t", "matches": ["1", 2], "teams": ["Alfa FC"], "leagues": ["9"], "prefs": {"kickoff": True, "x": 1}})
        self.assertEqual(r.status_code, 200)
        dev = self.app.config["store"].devices()[0]
        self.assertEqual(dev["match"], {"1", "2"})
        self.assertEqual(dev["team"], {"alfa fc"})
        self.assertTrue(dev["prefs"]["kickoff"])
        self.assertNotIn("x", dev["prefs"])
        h = self.c.get("/health").get_json()
        self.assertEqual(h["devices"], 1)
        self.assertEqual(h["push_mode"], "dry-run")

    def test_empty_family_code_denies_all(self):
        cfg = Config(family_code="", db_path=os.path.join(tempfile.mkdtemp(), "b.db"), run_worker=False)
        c = create_app(cfg, provider=FakeProvider(), sender=DryRunSender()).test_client()
        self.assertEqual(c.post("/v1/register", json={"token": "t"}, headers={"X-Family-Code": ""}).status_code, 401)

    def test_test_push_and_unregister(self):
        r = self.c.post("/v1/test-push", headers=self.h, json={"token": "t"})
        self.assertEqual(r.get_json()["result"], "ok")
        self.assertEqual(self.sender.sent[0]["data"]["type"], "test")
        self.c.post("/v1/register", headers=self.h, json={"token": "t"})
        self.c.post("/v1/unregister", headers=self.h, json={"token": "t"})
        self.assertEqual(self.app.config["store"].devices(), [])

class FlapTest(unittest.TestCase):
    def _m(self, hg, ag, status="33'"):
        return {"id": "m1", "status": status, "home_name": "A", "away_name": "B", "hg": hg, "ag": ag, "events": []}

    def test_single_dip_does_not_notify(self):
        st, _ = evaluate(None, self._m(0, 0))
        st, n1 = evaluate(st, self._m(0, 1))          # gól
        self.assertEqual([x["type"] for x in n1], ["goal"])
        st, n2 = evaluate(st, self._m(0, 0))          # ingadozás: még nem hisszük el
        self.assertEqual(n2, [])
        st, n3 = evaluate(st, self._m(0, 1))          # visszaáll: se gól, se visszavonás
        self.assertEqual(n3, [])

    def test_confirmed_cancel_notifies_once(self):
        st, _ = evaluate(None, self._m(0, 0))
        st, _ = evaluate(st, self._m(0, 1))
        st, n2 = evaluate(st, self._m(0, 0))
        self.assertEqual(n2, [])
        st, n3 = evaluate(st, self._m(0, 0))
        self.assertEqual([x["type"] for x in n3], ["cancel"])
        st, n4 = evaluate(st, self._m(0, 0))
        self.assertEqual(n4, [])

    def test_alternating_feed_is_silent(self):
        st, _ = evaluate(None, self._m(0, 0))
        st, _ = evaluate(st, self._m(0, 1))
        for i in range(6):
            st, n = evaluate(st, self._m(0, 0 if i % 2 == 0 else 1))
            self.assertEqual(n, [])

    def test_duplicate_blocks_prefer_live(self):
        def blk(goals):
            return {"league": {"id": "1", "name": "L", "match": {"main_id": "m1", "status": "33", "home": {"name": "A", "goals": "0"}, "away": {"name": "B", "goals": goals}}}}
        payload = {"matches_old": blk("0"), "live_matches": blk("1")}
        res = parse_live_feed(payload)
        self.assertEqual(len(res), 1)
        self.assertEqual(res[0]["ag"], 1)


if __name__ == "__main__":
    unittest.main()


class FcmTest(unittest.TestCase):
    def test_token_and_send(self):
        from cryptography.hazmat.primitives import serialization
        from cryptography.hazmat.primitives.asymmetric import rsa
        from tippserver.fcm import FcmSender, OK

        key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        pem = key.private_bytes(
            serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()
        ).decode()
        calls = []

        class Resp:
            def __init__(self, code, js=None, text=""):
                self.status_code, self._js, self.text = code, js or {}, text

            def json(self):
                return self._js

            def raise_for_status(self):
                pass

        class Sess:
            def post(self, url, **kw):
                calls.append((url, kw))
                if "oauth2" in url:
                    return Resp(200, {"access_token": "AT", "expires_in": 3600})
                return Resp(200)

        s = FcmSender({"project_id": "proj", "client_email": "x@y", "private_key": pem}, session=Sess())
        self.assertEqual(s.send("tok", {"title": "t", "n": 1}), OK)
        self.assertEqual(s.send("tok", {"title": "t"}), OK)
        self.assertEqual(sum(1 for u, _ in calls if "oauth2" in u), 1)  # a token gyorsítótárazott
        url, kw = calls[1]
        self.assertTrue(url.endswith("/projects/proj/messages:send"))
        self.assertEqual(kw["json"]["message"]["android"]["priority"], "HIGH")
        self.assertEqual(kw["json"]["message"]["data"]["n"], "1")
