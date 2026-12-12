"""Eseményfelismerés: egy meccs előző és mostani állapotából értesítések.
Ugyanazt a logikát követi, mint az app GoalChecker osztálya (gól, visszavonás, piros lap, kezdés, félidő, vége),
és ugyanazokat az értesítés-azonosítókat használja, így az app és a szerver értesítése egymást váltja (nem duplázódik).
"""
from typing import Any, Dict, List, Optional, Tuple

FINISHED = {"FT", "AET", "PEN", "AP", "FINISHED"}
HALF_TIME = {"HT", "HALF TIME", "HALFTIME", "PAUSE", "PAUSED"}


def java_hash(s: str) -> int:
    """A Java/Kotlin String.hashCode() 32 bites mintája (előjel nélkül)."""
    h = 0
    for ch in s:
        h = (31 * h + ord(ch)) & 0xFFFFFFFF
    return h


def notif_base(match_id: str) -> int:
    return java_hash(match_id) & 0x3FFFFFFF


def is_cancel_text(text: str) -> bool:
    t = text.lower()
    return (
        "cancel" in t or "disallow" in t or "annul" in t or "no goal" in t or "overturn" in t
        or ("var" in t and ("goal" in t or "revoked" in t))
    )


def _reds(m: Dict[str, Any]) -> List[Tuple[int, str, str]]:
    res = []
    for e in m["events"]:
        if "red" not in e["type"]:
            continue
        team = m["home_name"] if e["team"] == "home" else m["away_name"]
        minute = e["minute"] or 0
        player = e["player"] or "Játékos"
        res.append((minute, team, f"{player} {minute}'"))
    return sorted(res, key=lambda x: x[0])


def _cancel_events(m: Dict[str, Any]) -> int:
    return sum(1 for e in m["events"] if is_cancel_text(e["text"]))


def _last_goal(m: Dict[str, Any], home: bool) -> Optional[Tuple[str, int]]:
    side = "home" if home else "away"
    best: Optional[Tuple[str, int]] = None
    for e in m["events"]:
        t = e["type"]
        if ("goal" not in t and "pen" not in t) or "miss" in t:
            continue
        if e["team"] != side or not e["player"]:
            continue
        minute = e["minute"] or 0
        if best is None or minute >= best[1]:
            best = (e["player"], minute)
    return best


def notice(kind: str, ntype: str, title: str, body: str, match_id: str, notif_id: int, force: bool = False) -> Dict[str, Any]:
    return {
        "kind": kind,          # GOAL / RED / INFO  (az app hangprofiljai)
        "type": ntype,         # goal / cancel / red / kickoff / ht / ft
        "title": title,
        "body": body,
        "match_id": match_id,
        "notif_id": notif_id,
        "force": force,
    }


def evaluate(prev: Optional[Dict[str, Any]], m: Dict[str, Any]) -> Tuple[Dict[str, Any], List[Dict[str, Any]]]:
    """(új állapot, értesítések). Első találkozásnál (prev=None) csak a kezdést jelezheti."""
    status = m["status"]
    hg, ag = m["hg"], m["ag"]
    finished = status in FINISHED
    half_time = status in HALF_TIME
    base = notif_base(m["id"])
    h, a = m["home_name"], m["away_name"]
    score = f"{h} {hg if hg is not None else 0} - {ag if ag is not None else 0} {a}"
    reds = _reds(m)
    cancels = _cancel_events(m)
    prev_varc = prev.get("varc", -1) if prev else -1
    # a VAR-visszavonás számláló csak nőhet (a feed ingadozása ne jelezzen újra)
    new_state = {"status": status, "hg": hg, "ag": ag, "reds": len(reds), "varc": max(cancels, prev_varc)}
    out: List[Dict[str, Any]] = []

    if prev is None:
        minute = int("".join(c for c in status if c.isdigit())) if any(c.isdigit() for c in status) else None
        if not finished and not half_time and (minute is None or minute <= 15):
            out.append(notice("INFO", "kickoff", f"▶️ Kezdődik: {h} – {a}", score, m["id"], base + 1))
        return new_state, out

    if half_time and prev["status"] != status:
        out.append(notice("INFO", "ht", f"⏸ Félidő: {h} – {a}", score, m["id"], base + 2))
    if finished and prev["status"] not in FINISHED:
        out.append(notice("INFO", "ft", f"🏁 Vége: {h} – {a}", score, m["id"], base + 3))

    ph, pa = prev.get("hg"), prev.get("ag")
    home_goal = ph is not None and hg is not None and hg > ph
    away_goal = pa is not None and ag is not None and ag > pa
    if home_goal or away_goal:
        scorer = h if home_goal else a
        parts = _last_goal(m, home_goal)
        info = f"\n⚽ {parts[0]} {parts[1]}'" if parts else ""
        out.append(notice("GOAL", "goal", f"⚽ Gól! {scorer}", score + info, m["id"], java_hash(m["id"]) & 0x7FFFFFFF))

    home_cancel = ph is not None and hg is not None and hg < ph
    away_cancel = pa is not None and ag is not None and ag < pa
    confirmed_cancel = False
    if home_cancel or away_cancel:
        # A csökkenést csak akkor hisszük el, ha a következő körben is ugyanaz az állás (a feed néha ingadozik);
        # addig a régi állás marad az alap, így az ingadozás nem ad sem „gólt”, sem „visszavonást”.
        now_pair = [hg, ag]
        if prev.get("pend") == now_pair:
            confirmed_cancel = True
        else:
            new_state["pend"] = now_pair
            if home_cancel:
                new_state["hg"] = ph
            if away_cancel:
                new_state["ag"] = pa
            home_cancel = away_cancel = False
    if home_cancel or away_cancel:
        who = h if home_cancel else a
        out.append(notice("GOAL", "cancel", f"❌ Gól visszavonva! {who}", score, m["id"], base + 6, force=True))
    elif prev.get("varc", -1) >= 0 and cancels > prev["varc"] and not new_state.get("pend"):
        out.append(notice("GOAL", "cancel", "❌ Gól visszavonva! (VAR)", score, m["id"], base + 6, force=True))

    if prev.get("reds", -1) >= 0 and len(reds) > prev["reds"]:
        last = reds[-1]
        out.append(notice("RED", "red", f"🟥 Piros lap! {last[1]}", f"{score}\n🟥 {last[2]}", m["id"], base + 5))

    return new_state, out
