import hmac
import logging
import time
from typing import Optional

from flask import Flask, Response, jsonify, request

from .config import Config
from .fcm import DryRunSender, FcmSender, Sender
from .oddsio import OddsIo
from .proxy import CachedProxy
from .tippmix import TippmixService
from .provider import LiveProvider, StatpalProvider
from .store import Store
from .worker import Worker

log = logging.getLogger("tippserver.api")


_ODDSIO_PAGE = """<!doctype html><html lang="hu"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Tippmix ellenőrző</title>
<style>body{font-family:sans-serif;margin:16px;max-width:720px}input,button{font-size:16px;padding:8px;margin:4px 0;width:100%;box-sizing:border-box}
pre{white-space:pre-wrap;word-break:break-word;background:#f2f2f2;padding:8px;font-size:13px}</style></head><body>
<h3>Tippmix / TippmixPRO ellenőrző</h3>
<input id="c" type="password" placeholder="Családi kód" autocomplete="off">
<input id="q" placeholder="Csapatnév (pl. Arsenal), üresen is lehet">
<input id="n" type="number" min="1" max="4" value="3">
<button id="b">Ellenőrzés</button><pre id="o"></pre>
<script>
document.getElementById('b').onclick=async()=>{
 const o=document.getElementById('o');o.textContent='Várj...';
 try{const r=await fetch('/v1/oddsio/check?q='+encodeURIComponent(document.getElementById('q').value)+'&n='+document.getElementById('n').value,
  {headers:{'X-Family-Code':document.getElementById('c').value}});
  o.textContent=r.status+'\n'+JSON.stringify(await r.json(),null,1);}catch(e){o.textContent='Hiba: '+e;}};
</script></body></html>"""


def create_app(
    config: Optional[Config] = None,
    provider: Optional[LiveProvider] = None,
    sender: Optional[Sender] = None,
    tippmix_service: Optional[TippmixService] = None,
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
    import os as _os
    _cache_file = _os.path.join(_os.path.dirname(cfg.db_path) or ".", "tippmix_cache.json") if cfg.oddsio_key else None
    tippmix = tippmix_service or TippmixService(cfg.oddsio_key, persist_path=_cache_file)
    if tippmix_service is None:
        tippmix.warm()      # induláskor háttérben betölti a Tippmix eseménylistát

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
                "tippmix": tippmix.stats(),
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

    @app.get("/oddsio")
    def oddsio_page():
        # a lap maga nem tartalmaz adatot: a családi kódot a böngésző küldi a hívásban
        return Response(_ODDSIO_PAGE, content_type="text/html; charset=utf-8")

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

    @app.post("/v1/tippmix")
    def tippmix_odds():
        """Tippmix / TippmixPRO szorzók meccsenként: {"matches":[{"id","home","away","ts"}]}."""
        if not authorized():
            return deny()
        if not tippmix.configured:
            return jsonify({"error": "ODDSAPIIO_KEY nincs beállítva"}), 503
        j = request.get_json(silent=True) or {}
        ms = j.get("matches")
        if not isinstance(ms, list):
            return jsonify({"error": "matches required"}), 400
        res = tippmix.lookup([m for m in ms if isinstance(m, dict)])
        return jsonify({"results": res, "budget": tippmix.budget()})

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
