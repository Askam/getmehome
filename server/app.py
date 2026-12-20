"""GetMeHome. Serve under /getmehome/ via the supplied reverse proxy."""
import collections
import contextlib
import hashlib
import hmac
import ipaddress
import json
import os
from pathlib import Path
import re
import sqlite3
import threading
import time
from urllib import request, parse, error
from http import HTTPStatus

ROOT = Path(__file__).resolve().parent
DATA = Path(os.environ.get("METRO_DATA", "/var/lib/getmehome"))
PUBLIC = ROOT / "public"
KEY = os.environ.get("PRIM_API_KEY", "").strip()
DAILY = int(os.environ.get("PRIM_DAILY", "950"))
SECOND = int(os.environ.get("PRIM_SECOND", "4"))
if not (1 <= DAILY <= 1000000 and 1 <= SECOND <= 100):
    raise ValueError("Check PRIM limits")
PREFIX = "/getmehome/"
lock = threading.Lock()
stripes = [threading.Lock() for _ in range(97)]
salt = os.urandom(32)
clients = collections.OrderedDict()
cache = {}
paused = 0.0


def allowed(ip):
    # No cleartext IP storage. Remove inactive buckets as traffic arrives.
    try:
        addr = ipaddress.ip_address(ip)
    except ValueError:
        return False
    token = hmac.digest(salt, addr.packed[:8], "sha256")
    with lock:
        now = time.monotonic()
        while clients and next(iter(clients.values()))[0] <= now-60:
            clients.popitem(last=False)
        if token not in clients and len(clients) >= 10000:
            return False
        start, count = clients.get(token, (now, 0))
        clients[token] = start, count+1
        return count < 30


def reserve():
    # A reservation counts even when IDFM fails. No station or IP in this DB.
    with contextlib.closing(sqlite3.connect(DATA / "quota.db", timeout=2)) as db, db:
        db.execute("BEGIN IMMEDIATE")
        db.execute("CREATE TABLE IF NOT EXISTS calls (at REAL NOT NULL)")
        db.execute("CREATE INDEX IF NOT EXISTS by_time ON calls(at)")
        now = time.time()
        db.execute("DELETE FROM calls WHERE at <= ?", (now-86400,))
        for start, maximum in [(now-1, SECOND), (now-86400, DAILY)]:
            if db.execute("SELECT COUNT(*) FROM calls WHERE at>?", (start,)).fetchone()[0] >= maximum:
                return False
        db.execute("INSERT INTO calls VALUES (?)", (now,))
        return True


class NoRedirect(request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


METRO = frozenset(["C0%d" % n for n in range(1371, 1385)] + ["C01386", "C01387"])


def clean(payload, lines=METRO):
    """Keep the fields the app uses, for the lines of the published network."""
    sd = payload["Siri"]["ServiceDelivery"]
    deliveries = sd["StopMonitoringDelivery"]
    result = []
    if not isinstance(deliveries, list) or not deliveries:
        raise ValueError("No delivery")
    for item in deliveries:
        if item.get("Status") is False or item.get("ErrorCondition"):
            raise ValueError("Upstream error")
        visits = []
        for v in item.get("MonitoredStopVisit", []):
            j = v.get("MonitoredVehicleJourney", {})
            ref = j.get("LineRef", {})
            ref = ref.get("value", "") if isinstance(ref, dict) else ref
            code = re.search(r"(?:^|:)(C[0-9]{5}):?$", ref) if isinstance(ref, str) else None
            if not code or code.group(1) not in lines:
                continue
            call = j.get("MonitoredCall", {})
            journey = {k:j[k] for k in ("LineRef","DestinationName","DirectionName","Monitored","Cancellation") if k in j}
            journey["MonitoredCall"] = {k:call[k] for k in (
                "ArrivalStatus","DepartureStatus","Cancellation","AimedDepartureTime",
                "ExpectedDepartureTime","ExpectedArrivalTime","AimedArrivalTime") if k in call}
            visit = {"MonitoredVehicleJourney":journey}
            if v.get("RecordedAtTime"):
                visit["RecordedAtTime"] = v["RecordedAtTime"]
            visits.append(visit)
        result.append({"ResponseTimestamp":item.get("ResponseTimestamp") or sd.get("ResponseTimestamp"),
                       "MonitoredStopVisit":visits})
    return {"Siri":{"ServiceDelivery":{"StopMonitoringDelivery":result}}}


def fetch(station, lines=METRO):
    qs = parse.urlencode({"MonitoringRef":"STIF:StopArea:SP:"+station+":"})
    url = "https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring?" + qs
    req = request.Request(url, headers={"apikey":KEY, "Accept":"application/json"})
    with request.build_opener(NoRedirect).open(req, timeout=8) as response:
        raw = response.read(6000001)
        if response.status != 200 or len(raw)>6000000:
            raise ValueError("Invalid response")
        return clean(json.loads(raw), lines)


def visits(station, lines=METRO):
    global paused
    if not KEY:
        return 503, {"error":"not_configured"}
    with stripes[int(station) % len(stripes)]:
        now = time.monotonic()
        with lock:
            for k in list(cache):
                if cache[k][0] <= now:
                    del cache[k]
            if station in cache:
                return cache[station][1:]
            if now < paused:
                return 429, {"error":"temporarily_limited"}
        if not reserve():
            return 429, {"error":"temporarily_limited"}
        try:
            body = fetch(station, lines)
            status = 200
        except error.HTTPError as ex:
            if ex.code in (401,403,429):
                with lock:
                    paused = time.monotonic()+60
            status = 429 if ex.code==429 else 503
            body = {"error":"provider_unavailable"}
        except Exception:
            status, body = 503, {"error":"provider_unavailable"}
        with lock:
            cache[station] = (now+(55 if status==200 else 12), status, body)
        return status, body


def application(env, start_response):
    def send(code, body, mime="application/json", headers=()):
        if not isinstance(body,bytes):
            body=json.dumps(body, separators=(",",":")).encode()
        h=[("Content-Type",mime),("Cache-Control","no-store"),("X-Content-Type-Options","nosniff"),
           ("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'"),
           ("Referrer-Policy","no-referrer"), *headers]
        if code!=304:
            h.append(("Content-Length",str(len(body))))
        if code==429:
            h.append(("Retry-After","60"))
        start_response(str(code)+" "+HTTPStatus(code).phrase, h)
        return [body if env["REQUEST_METHOD"]!="HEAD" else b""]
    path=env.get("PATH_INFO","")
    if env.get("REQUEST_METHOD") not in ("GET","HEAD"):
        return send(405,{},headers=[("Allow","GET, HEAD")])
    if not path.startswith(PREFIX) or env.get("QUERY_STRING"):
        return send(404,{})
    route=path[len(PREFIX):]
    try:
        if route in ("privacy","terms","sources",""):
            return send(200,(PUBLIC/((route or "sources")+".html")).read_bytes(),"text/html; charset=utf-8")
        if route=="licence.pdf":
            return send(200,(PUBLIC/"licence.pdf").read_bytes(),"application/pdf")
        if route in ("Feed.java","Prepare.java","Network.java"):
            return send(200,(ROOT/"compiler"/route).read_bytes(),"text/plain; charset=utf-8")
        if route=="health":
            return send(200,{"service":"getmehome","feed":(DATA/"current.json").exists(),"configured":bool(KEY)})
        match=re.fullmatch(r"v1/stops/([0-9]{1,10})",route)
        if not match and route not in ("v1/feed","v1/metro.gz","v2/feed","v2/network.gz"):
            return send(404,{})
        if not allowed(env.get("HTTP_X_REAL_IP") or env["REMOTE_ADDR"]):
            return send(429,{"error":"slow_down"})
        state=json.loads((DATA/"current.json").read_text())
        if match:
            station=match.group(1)
            if station not in state["stations"]:
                return send(404,{})
            if env["REQUEST_METHOD"]=="HEAD":
                return send(405,{},headers=[("Allow","GET")])
            return send(*visits(station,frozenset(state.get("lines",()))|METRO))
        # v1: metro only, for Android 1.3.0. v2: with RER, Transilien, tram and Noctilien.
        feed=state["v2"] if route.startswith("v2/") else state
        if route.endswith("/feed"):
            return send(200,{k:feed[k] for k in ("stamp","bytes","sha256")})
        digest=feed["sha256"]
        if not re.fullmatch("[0-9a-f]{64}",digest):
            raise ValueError("Bad digest")
        etag='"'+digest+'"'
        if env.get("HTTP_IF_NONE_MATCH")==etag:
            return send(304,b"",headers=[("ETag",etag)])
        return send(200,(DATA/(digest+".gz")).read_bytes(),"application/gzip",[("ETag",etag)])
    except Exception:
        return send(503,{"error":"service_unavailable"})

