"""Push küldés a Firebase Cloud Messaging HTTP v1 API-n. Csak adat-üzenetet küld (data-only, magas prioritás),
az értesítést az app maga rajzolja ki, így megmaradnak a hangprofilok és a csatornák."""
import json
import logging
import time
from typing import Any, Dict, List, Optional

import jwt
import requests

log = logging.getLogger("tippserver.fcm")

OK, INVALID, ERROR = "ok", "invalid", "error"


class Sender:
    def send(self, token: str, data: Dict[str, str]) -> str:  # pragma: no cover - interface
        raise NotImplementedError


class DryRunSender(Sender):
    """Nincs Firebase-kulcs: csak naplóz (és tesztben gyűjt)."""

    def __init__(self) -> None:
        self.sent: List[Dict[str, Any]] = []

    def send(self, token: str, data: Dict[str, str]) -> str:
        self.sent.append({"token": token, "data": data})
        log.info("DRY-RUN push: %s", data.get("title"))
        return OK


class FcmSender(Sender):
    SCOPE = "https://www.googleapis.com/auth/firebase.messaging"

    def __init__(self, service_account: Dict[str, Any], session: Optional[requests.Session] = None):
        self.sa = service_account
        self.project = service_account["project_id"]
        self.http = session or requests.Session()
        self._token: Optional[str] = None
        self._exp = 0.0

    @staticmethod
    def from_config(file_path: str, json_text: str) -> Optional["FcmSender"]:
        raw = json_text.strip()
        if not raw and file_path:
            with open(file_path, "r", encoding="utf-8") as f:
                raw = f.read()
        if not raw:
            return None
        return FcmSender(json.loads(raw))

    def _access_token(self) -> str:
        now = time.time()
        if self._token and now < self._exp - 60:
            return self._token
        uri = self.sa.get("token_uri", "https://oauth2.googleapis.com/token")
        assertion = jwt.encode(
            {"iss": self.sa["client_email"], "scope": self.SCOPE, "aud": uri, "iat": int(now), "exp": int(now) + 3600},
            self.sa["private_key"],
            algorithm="RS256",
        )
        r = self.http.post(
            uri,
            data={"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion},
            timeout=15,
        )
        r.raise_for_status()
        j = r.json()
        self._token = j["access_token"]
        self._exp = now + int(j.get("expires_in", 3600))
        return self._token

    def send(self, token: str, data: Dict[str, str]) -> str:
        body = {
            "message": {
                "token": token,
                "data": {k: str(v) for k, v in data.items()},
                "android": {"priority": "HIGH", "ttl": "600s"},
            }
        }
        try:
            r = self.http.post(
                f"https://fcm.googleapis.com/v1/projects/{self.project}/messages:send",
                headers={"Authorization": f"Bearer {self._access_token()}"},
                json=body,
                timeout=15,
            )
        except requests.RequestException as e:
            log.warning("FCM hálózati hiba: %s", e)
            return ERROR
        if r.status_code == 200:
            return OK
        text = r.text
        if r.status_code == 404 or "UNREGISTERED" in text or "INVALID_ARGUMENT" in text:
            return INVALID
        log.warning("FCM hiba %s: %s", r.status_code, text[:300])
        return ERROR
