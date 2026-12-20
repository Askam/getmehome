"""One-shot update. Only this process fetches the regional schedule."""
import email.utils
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
import urllib.request
import zipfile
import csv
import io
from urllib.error import HTTPError

ROOT = Path(__file__).resolve().parent
DATA = Path(os.environ.get("METRO_DATA", "/var/lib/getmehome"))
SOURCE = "https://eu.ftp.opendatasoft.com/stif/GTFS/IDFM-gtfs.zip"


def compile_feed(archive, stamp, full):
    """Return (sha256, size, station numbers, line codes) of a validated file."""
    target = DATA / ("network.pending" if full else "metro.pending")
    result = subprocess.run(
        ["java", "-Xmx384m", "-cp", str(ROOT / "classes"), "Prepare",
         str(archive), str(target), str(stamp)] + (["full"] if full else []),
        capture_output=True, timeout=900, check=True, text=True)
    out = set(result.stdout.splitlines())
    lines = sorted(x[2:] for x in out if x.startswith("L:"))
    ids = sorted(x for x in out if not x.startswith("L:"))
    if len(ids) < (1000 if full else 300) or not all(i.isdecimal() for i in ids):
        raise ValueError("Invalid stations")
    if full and (len(lines) < 60 or not all(re.fullmatch(r"C[0-9]{5}", x) for x in lines)):
        raise ValueError("Invalid lines")
    sha = hashlib.sha256(target.read_bytes()).hexdigest()
    os.replace(target, DATA / (sha + ".gz"))
    return sha, (DATA / (sha + ".gz")).stat().st_size, ids, lines


def write_stops(archive, stations):
    """Quays and stop places of our stations, to place official disruptions."""
    known = set(stations)
    result = {}
    with zipfile.ZipFile(archive) as z, z.open("stops.txt") as f:
        for row in csv.DictReader(io.TextIOWrapper(f, encoding="utf-8-sig")):
            stop, parent = row.get("stop_id", ""), row.get("parent_station", "")
            if not stop.startswith("IDFM:") or not parent.startswith("IDFM:"):
                continue
            number = parent[5:]
            if number in known:
                result[stop[5:]] = number
    if len(result) < len(known):
        raise ValueError("Too few stops")
    tmp = DATA / "stops.tmp"
    tmp.write_text(json.dumps(result, separators=(",", ":"), sort_keys=True))
    os.replace(tmp, DATA / "stops.json")
    return len(result)


def prepare(archive, stamp, state):
    # v1: metro only, for Android 1.3.0. v2: metro, RER, Transilien, tram, Noctilien.
    sha, size, ids, _ = compile_feed(archive, stamp, False)
    sha2, size2, ids2, lines = compile_feed(archive, stamp, True)
    info = {"stamp": stamp, "sha256": sha, "bytes": size,
            "v2": {"stamp": stamp, "sha256": sha2, "bytes": size2},
            "stations": sorted(set(ids) | set(ids2)), "lines": lines}
    quays = write_stops(archive, info["stations"])
    tmp = DATA / "current.tmp"
    tmp.write_text(json.dumps(info))
    os.replace(tmp, DATA / "current.json")
    keep = {sha + ".gz", sha2 + ".gz", state.get("sha256", "") + ".gz",
            state.get("v2", {}).get("sha256", "") + ".gz"}
    for f in DATA.glob("*.gz"):
        if f.name not in keep and time.time()-f.stat().st_mtime > 86400:
            f.unlink()
    print("Published", len(ids), "metro and", len(ids2), "network stations,", len(lines), "lines,", quays, "stops", stamp, sha, sha2)


def refresh():
    DATA.mkdir(exist_ok=True, parents=True)
    with (DATA / "refresh.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        manifest = DATA / "current.json"
        state = json.loads(manifest.read_text()) if manifest.exists() else {}
        if state and (not (DATA / "stops.json").is_file() or not all(
                (DATA / (x["sha256"] + ".gz")).is_file() for x in (state, state.get("v2", {"sha256": ""})))):
            state = {}
        req = urllib.request.Request(SOURCE)
        if state:
            req.add_header("If-Modified-Since", email.utils.formatdate(state["stamp"]/1000, usegmt=True))
        try:
            resp = urllib.request.urlopen(req, timeout=90)
        except HTTPError as e:
            if e.code == 304 and state:
                return
            raise
        with resp, tempfile.TemporaryDirectory(dir=DATA) as d:
            if resp.status != 200 or resp.url != SOURCE:
                raise ValueError("Unexpected GTFS response")
            stamp = int(email.utils.parsedate_to_datetime(resp.headers["Last-Modified"]).timestamp()) * 1000
            if stamp > time.time()*1000 + 300000:
                raise ValueError("Invalid GTFS date")
            if stamp <= state.get("stamp", 0):
                return
            archive = Path(d) / "idfm.zip"
            with archive.open("wb") as out:
                while chunk := resp.read(262144):
                    if out.tell()+len(chunk) > 500000000:
                        raise ValueError("GTFS archive too large")
                    out.write(chunk)
            prepare(archive, stamp, state)


if __name__ == "__main__":
    refresh()
