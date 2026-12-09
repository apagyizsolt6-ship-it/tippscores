import json
import sqlite3
import threading
import time
from typing import Any, Dict, List, Optional

DEFAULT_PREFS = {"goal": True, "cancel": True, "red": True, "ht": True, "ft": True, "kickoff": False}


class Store:
    def __init__(self, path: str):
        self.lock = threading.Lock()
        self.db = sqlite3.connect(path, check_same_thread=False)
        with self.lock:
            self.db.executescript(
                """
                CREATE TABLE IF NOT EXISTS devices(
                    token TEXT PRIMARY KEY, prefs TEXT NOT NULL, created INTEGER, seen INTEGER);
                CREATE TABLE IF NOT EXISTS follows(
                    token TEXT NOT NULL, kind TEXT NOT NULL, value TEXT NOT NULL,
                    PRIMARY KEY(token, kind, value));
                CREATE TABLE IF NOT EXISTS match_state(
                    match_id TEXT PRIMARY KEY, state TEXT NOT NULL, updated INTEGER);
                """
            )
            self.db.commit()

    # --- eszközök ---
    def upsert_device(self, token: str, prefs: Optional[Dict[str, Any]] = None) -> None:
        now = int(time.time())
        with self.lock:
            row = self.db.execute("SELECT prefs FROM devices WHERE token=?", (token,)).fetchone()
            merged = dict(DEFAULT_PREFS)
            if row:
                merged.update(json.loads(row[0]))
            if prefs:
                merged.update({k: bool(v) for k, v in prefs.items() if k in DEFAULT_PREFS})
            self.db.execute(
                "INSERT INTO devices(token,prefs,created,seen) VALUES(?,?,?,?) "
                "ON CONFLICT(token) DO UPDATE SET prefs=excluded.prefs, seen=excluded.seen",
                (token, json.dumps(merged), now, now),
            )
            self.db.commit()

    def remove_device(self, token: str) -> None:
        with self.lock:
            self.db.execute("DELETE FROM devices WHERE token=?", (token,))
            self.db.execute("DELETE FROM follows WHERE token=?", (token,))
            self.db.commit()

    def set_follows(self, token: str, matches: List[str], teams: List[str], leagues: List[str]) -> None:
        rows = (
            [(token, "match", str(x)) for x in matches[:500]]
            + [(token, "team", str(x).strip().lower()) for x in teams[:500]]
            + [(token, "league", str(x)) for x in leagues[:500]]
        )
        with self.lock:
            self.db.execute("DELETE FROM follows WHERE token=?", (token,))
            self.db.executemany("INSERT OR IGNORE INTO follows(token,kind,value) VALUES(?,?,?)", rows)
            self.db.execute("UPDATE devices SET seen=? WHERE token=?", (int(time.time()), token))
            self.db.commit()

    def devices(self) -> List[Dict[str, Any]]:
        """Minden eszköz a követéseivel és beállításaival."""
        with self.lock:
            devs = {
                t: {"token": t, "prefs": json.loads(p), "match": set(), "team": set(), "league": set()}
                for t, p in self.db.execute("SELECT token, prefs FROM devices")
            }
            for t, k, v in self.db.execute("SELECT token, kind, value FROM follows"):
                if t in devs:
                    devs[t][k].add(v)
        return list(devs.values())

    # --- meccsállapot ---
    def get_state(self, match_id: str) -> Optional[Dict[str, Any]]:
        with self.lock:
            row = self.db.execute("SELECT state FROM match_state WHERE match_id=?", (match_id,)).fetchone()
        return json.loads(row[0]) if row else None

    def put_state(self, match_id: str, state: Dict[str, Any]) -> None:
        with self.lock:
            self.db.execute(
                "INSERT INTO match_state(match_id,state,updated) VALUES(?,?,?) "
                "ON CONFLICT(match_id) DO UPDATE SET state=excluded.state, updated=excluded.updated",
                (match_id, json.dumps(state), int(time.time())),
            )
            self.db.commit()

    def purge_old_state(self, max_age_s: int = 86400) -> None:
        with self.lock:
            self.db.execute("DELETE FROM match_state WHERE updated < ?", (int(time.time()) - max_age_s,))
            self.db.commit()
