import logging
import threading
import time
from typing import Any, Dict, List, Optional

from .detector import evaluate
from .fcm import INVALID, OK, Sender
from .provider import LiveProvider
from .store import Store

log = logging.getLogger("tippserver.worker")


def device_follows_match(dev: Dict[str, Any], m: Dict[str, Any]) -> bool:
    return (
        m["id"] in dev["match"]
        or (m["league_id"] and m["league_id"] in dev["league"])
        or m["home_name"].strip().lower() in dev["team"]
        or m["away_name"].strip().lower() in dev["team"]
    )


class Worker:
    def __init__(self, store: Store, provider: LiveProvider, sender: Sender, poll_s: int = 20, idle_s: int = 120):
        self.store, self.provider, self.sender = store, provider, sender
        self.poll_s, self.idle_s = poll_s, idle_s
        self.stop = threading.Event()
        self.last_cycle: Optional[float] = None
        self.last_ok: Optional[bool] = None
        self.sent_total = 0

    def cycle(self) -> int:
        """Egy lekérdezési kör. Visszaadja a követett élő meccsek számát."""
        devices = self.store.devices()
        if not devices:
            return 0
        live = self.provider.fetch_live()
        followed = 0
        for m in live:
            targets = [d for d in devices if device_follows_match(d, m)]
            if not targets:
                continue
            followed += 1
            prev = self.store.get_state(m["id"])
            new_state, notices = evaluate(prev, m)
            self.store.put_state(m["id"], new_state)
            for n in notices:
                for d in targets:
                    if not d["prefs"].get(n["type"], True):
                        continue
                    data = {
                        "kind": n["kind"], "type": n["type"], "title": n["title"], "body": n["body"],
                        "match_id": n["match_id"], "notif_id": str(n["notif_id"]), "force": "1" if n["force"] else "0",
                        "source": "server",
                    }
                    res = self.sender.send(d["token"], data)
                    if res == OK:
                        self.sent_total += 1
                    elif res == INVALID:
                        log.info("Érvénytelen token, eszköz törölve")
                        self.store.remove_device(d["token"])
        self.store.purge_old_state()
        return followed

    def run_forever(self) -> None:
        while not self.stop.is_set():
            wait = self.idle_s
            try:
                followed = self.cycle()
                self.last_ok = True
                wait = self.poll_s if followed else self.idle_s
            except Exception as e:  # a hálózati/formátum hiba nem állíthatja le a ciklust
                self.last_ok = False
                log.warning("Lekérdezési kör sikertelen: %s", e)
                wait = max(self.poll_s, 30)
            self.last_cycle = time.time()
            self.stop.wait(wait)

    def start(self) -> threading.Thread:
        t = threading.Thread(target=self.run_forever, name="tipp-worker", daemon=True)
        t.start()
        return t
