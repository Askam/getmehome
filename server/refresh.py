"""One-shot update. Only this process fetches the regional schedule."""
import email.utils
import fcntl
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time
import urllib.request
from urllib.error import HTTPError

ROOT = Path(__file__).resolve().parent
DATA = Path(os.environ.get("METRO_DATA", "/var/lib/getmehome"))
SOURCE = "https://eu.ftp.opendatasoft.com/stif/GTFS/IDFM-gtfs.zip"


def prepare(archive, stamp, state):
    target = DATA / "metro.pending"
    result = subprocess.run(
        ["java", "-Xmx384m", "-cp", str(ROOT / "classes"), "Prepare",
         str(archive), str(target), str(stamp)],
        capture_output=True, timeout=900, check=True, text=True)
    ids = sorted(set(result.stdout.splitlines()))
    if len(ids) < 300 or not all(i.isdecimal() for i in ids):
        raise ValueError("Invalid metro stations")
    sha = hashlib.sha256(target.read_bytes()).hexdigest()
    filename = sha + ".gz"
    os.replace(target, DATA / filename)
    info = {"stamp": stamp, "sha256": sha, "stations": ids, "bytes": (DATA / filename).stat().st_size}
    tmp = DATA / "current.tmp"
    tmp.write_text(json.dumps(info))
    os.replace(tmp, DATA / "current.json")
    for f in DATA.glob("*.gz"):
        if f.name not in (filename, state.get("sha256", "") + ".gz") and time.time()-f.stat().st_mtime > 86400:
            f.unlink()
    print("Published", len(ids), "stations", stamp, sha)


def refresh():
    DATA.mkdir(exist_ok=True, parents=True)
    with (DATA / "refresh.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        manifest = DATA / "current.json"
        state = json.loads(manifest.read_text()) if manifest.exists() else {}
        if state and not (DATA / (state["sha256"] + ".gz")).is_file():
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
