import hmac
import logging
import time
from typing import Optional

from flask import Flask, Response, jsonify, request

from .config import Config
from .fcm import DryRunSender, FcmSender, Sender
from .oddsio import OddsIo
from .proxy import CachedProxy
from .provider import LiveProvider, StatpalProvider
from .store import Store
from .worker import Worker

log = logging.getLogger("tippserver.api")


def create_app(
    config: Optional[Config] = None,
    provider: Optional[LiveProvider] = None,
    sender: Optional[Sender] = None,
) -> Flask:
    cfg = config or Config.from_env()
    store = Store(cfg.db_path)
    if sender is None:
        sender = FcmSender.from_config(cfg.fcm_service_account_file, cfg.fcm_service_account_json) or DryRunSender()
        if isinstance(sender, DryRunSender):
            log.warning("Nincs FCM szolgáltatásfiók: push helyett csak naplózás (DRY-RUN)")
    if provider is None:
        provider = StatpalProvider(cfg.statpal_base, cfg.statpal_key)
    worker = Worker(store, provider, sender, cfg.poll_seconds, cfg.idle_poll_seconds)
    if cfg.run_worker:
        worker.start()

    proxy = CachedProxy(
        cfg.statpal_base, cfg.statpal_key, max_bytes=cfg.proxy_cache_mb * 1024 * 1024,
        daily_limit=cfg.proxy_daily_limit,
    )

    oddsio = OddsIo(cfg.oddsio_key)

    app = Flask(__name__)
    app.config["proxy"] = proxy
    app.config["worker"] = worker
    app.config["store"] = store

    def authorized() -> bool:
        code = request.headers.get("X-Family-Code", "")
        return bool(cfg.family_code) and hmac.compare_digest(code.encode(), cfg.family_code.encode())

    def deny():
        return jsonify({"error": "unauthorized"}), 401

    @app.get("/health")
    def health():
        return jsonify(
            {
                "ok": True,
                "devices": len(store.devices()),
                "last_cycle_age_s": None if worker.last_cycle is None else int(time.time() - worker.last_cycle),
                "last_fetch_ok": worker.last_ok,
                "pushes_sent": worker.sent_total,
                "proxy": proxy.stats(),
                "push_mode": "dry-run" if isinstance(sender, DryRunSender) else "fcm",
            }
        )

    @app.get("/statpal/<path:sub>")
    def statpal_proxy(sub):
        if not authorized():
            return deny()
        if not cfg.proxy_enabled:
            return jsonify({"error": "proxy disabled"}), 503
        if not CachedProxy.valid_path(sub):
            return jsonify({"error": "bad path"}), 400
        code, body, ctype, state = proxy.fetch(sub, list(request.args.items(multi=True)))
        resp = Response(body, status=code, content_type=ctype)
        resp.headers["X-Cache"] = state
        return resp

    @app.get("/v1/oddsio/check")
    def oddsio_check():
        """Ellenőrző: mit ad az Odds-API.io a Tippmix/TippmixPRO irodákról (?q=csapatnév&n=3)."""
        if not authorized():
            return deny()
        q = request.args.get("q", "")[:60]
        try:
            n = int(request.args.get("n", "3"))
        except ValueError:
            n = 3
        books = request.args.get("bookmakers", "Tippmix,TippmixPRO")[:80]
        return jsonify(oddsio.check(q, books, n))

    @app.post("/v1/register")
    def register():
        if not authorized():
            return deny()
        j = request.get_json(silent=True) or {}
        token = str(j.get("token", "")).strip()
        if not token:
            return jsonify({"error": "token required"}), 400
        store.upsert_device(token, j.get("prefs") if isinstance(j.get("prefs"), dict) else None)
        return jsonify({"ok": True})

    @app.post("/v1/follow")
    def follow():
        if not authorized():
            return deny()
        j = request.get_json(silent=True) or {}
        token = str(j.get("token", "")).strip()
        if not token:
            return jsonify({"error": "token required"}), 400

        def lst(k):
            v = j.get(k)
            return [str(x) for x in v] if isinstance(v, list) else []

        store.upsert_device(token, j.get("prefs") if isinstance(j.get("prefs"), dict) else None)
        store.set_follows(token, lst("matches"), lst("teams"), lst("leagues"))
        return jsonify({"ok": True})

    @app.post("/v1/unregister")
    def unregister():
        if not authorized():
            return deny()
        token = str((request.get_json(silent=True) or {}).get("token", "")).strip()
        if token:
            store.remove_device(token)
        return jsonify({"ok": True})

    @app.post("/v1/test-push")
    def test_push():
        if not authorized():
            return deny()
        token = str((request.get_json(silent=True) or {}).get("token", "")).strip()
        if not token:
            return jsonify({"error": "token required"}), 400
        res = sender.send(
            token,
            {"kind": "INFO", "type": "test", "title": "✅ Szerver teszt", "body": "A szerver értesítése működik.",
             "match_id": "test", "notif_id": "1", "force": "1", "source": "server"},
        )
        return jsonify({"result": res})

    return app
