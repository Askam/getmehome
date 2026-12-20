"""Official IDFM disruptions (PRIM "disruptions_bulk"), reduced to the published network.

One upstream call serves every user: the relay refreshes a shared copy at most
every REFRESH seconds. The app compares each disruption with its own journey.
"""
import calendar
import datetime
import html
import re

SOURCE = "https://prim.iledefrance-mobilites.fr/marketplace/disruptions_bulk/disruptions/v2"
REFRESH = 120      # seconds between upstream calls: 720 calls a day at most
STALE = 900        # older than this, the copy is served as "stale"
EXPIRED = 3600     # older than this, nothing is served
PAST = 3600        # keep periods that ended less than an hour ago
AHEAD = 36 * 3600  # and those starting within 36 hours
SEVERITY = {"BLOQUANTE": "blocking", "PERTURBEE": "disrupted", "INFORMATION": "information"}
CAUSE = {"TRAVAUX": "works", "PERTURBATION": "incident", "INFORMATION": "information"}


def _last_sunday(year, month):
    day = calendar.monthrange(year, month)[1]
    return day - (calendar.weekday(year, month, day) + 1) % 7


def paris(text):
    """Epoch milliseconds of an IDFM local time such as 20270115T230000."""
    m = re.fullmatch(r"(\d{4})(\d\d)(\d\d)T(\d\d)(\d\d)(\d\d)", text or "")
    if not m:
        raise ValueError("Bad date")
    y, mo, d, h, mi, s = map(int, m.groups())
    local = datetime.datetime(y, mo, d, h, mi, s)
    # European rule: summer time from the last Sunday of March, 02:00 local,
    # to the last Sunday of October, 03:00 local.
    start = datetime.datetime(y, 3, _last_sunday(y, 3), 2)
    end = datetime.datetime(y, 10, _last_sunday(y, 10), 3)
    offset = 2 if start <= local < end else 1
    return (calendar.timegm(local.timetuple()) - offset * 3600) * 1000


def iso(text):
    """Epoch milliseconds of an ISO UTC time such as 2026-12-20T20:44:08.408Z."""
    m = re.fullmatch(r"(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d):(\d\d)(?:\.\d+)?Z", text or "")
    if not m:
        return 0
    return calendar.timegm(tuple(map(int, m.groups())) + (0, 0, 0)) * 1000


def plain(text, limit):
    text = re.sub(r"<br\s*/?>|</p>", "\n", text or "", flags=re.I)
    text = html.unescape(re.sub(r"<[^>]*>", "", text))
    text = re.sub(r"[ \t\r\f\v]+", " ", text)
    text = re.sub(r"\s*\n\s*", "\n", text).strip()
    return text if len(text) <= limit else text[:limit-1].rstrip() + "…"


def code(ref):
    m = re.fullmatch(r"line:IDFM:(C[0-9]{5})", ref or "")
    return m.group(1) if m else None


def station(ref, stops, stations):
    """Our station number for a stop_area, a quay or a monomodal stop place."""
    m = re.fullmatch(r"(stop_area|stop_point):IDFM:(.+)", ref or "")
    if not m:
        return None
    key = m.group(2)
    if m.group(1) == "stop_area":
        return key if key in stations else None
    return stops.get(key)


def convert(payload, lines, stops, stations, now):
    """Keep what the app needs, for our lines, on periods around now (ms)."""
    if not isinstance(payload.get("disruptions"), list) or not isinstance(payload.get("lines"), list):
        raise ValueError("Unexpected disruptions payload")
    impacts = {}
    for line in payload["lines"]:
        c = code(line.get("id"))
        if c not in lines:
            continue
        for obj in line.get("impactedObjects") or []:
            kind = obj.get("type")
            for ident in obj.get("disruptionIds") or []:
                entry = impacts.setdefault(ident, {}).setdefault(c, {"all": False, "stations": set()})
                if kind in ("line", "network"):
                    entry["all"] = True
                elif kind in ("stop_point", "stop_area"):
                    s = station(obj.get("id"), stops, stations)
                    if s:
                        entry["stations"].add(s)
                    else:
                        entry["unknown"] = True
    result = []
    seen = set()
    for d in payload["disruptions"]:
        ident = d.get("id")
        if not isinstance(ident, str) or ident in seen or ident not in impacts:
            continue
        seen.add(ident)
        periods = []
        for p in d.get("applicationPeriods") or []:
            try:
                begin, end = paris(p.get("begin")), paris(p.get("end"))
            except (ValueError, AttributeError):
                continue
            if end >= now - PAST * 1000 and begin <= now + AHEAD * 1000 and end > begin:
                periods.append([begin, end])
        if not periods:
            continue
        sections = []
        for s in d.get("impactedSections") or []:
            c = code(s.get("lineId"))
            a = station((s.get("from") or {}).get("id"), stops, stations)
            b = station((s.get("to") or {}).get("id"), stops, stations)
            if c in impacts[ident] and a and b:
                sections.append({"line": c, "from": a, "to": b})
        scope = []
        for c, e in sorted(impacts[ident].items()):
            if e["all"]:
                scope.append({"line": c})
                continue
            item = {"line": c, "stations": sorted(e["stations"])}
            if e.get("unknown"):
                # Somewhere on the line, place unknown: worth a warning, never a block.
                item["partial"] = True
            scope.append(item)
        try:
            updated = paris(d.get("lastUpdate"))
        except ValueError:
            updated = 0
        result.append({
            "id": ident,
            "severity": SEVERITY.get(d.get("severity"), "information"),
            "cause": CAUSE.get(d.get("cause"), "information"),
            "title": plain(d.get("title"), 200),
            "summary": plain(d.get("shortMessage"), 120),
            "text": plain(d.get("message"), 900),
            "updatedAt": updated,
            "periods": sorted(periods)[:40],
            "impacts": scope,
            "sections": sections[:20],
        })
    order = {"blocking": 0, "disrupted": 1, "information": 2}
    result.sort(key=lambda x: (order[x["severity"]], x["periods"][0][0], x["id"]))
    return {"sourceUpdatedAt": iso(payload.get("lastUpdatedDate")), "disruptions": result}
