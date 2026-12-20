"""Install the private file without sourcing shell code or printing credentials."""
import os
import re
import sys
import tempfile
from pathlib import Path


def configure(source, directory):
    values = {}
    rules = {"PRIM_API_KEY": r"[A-Za-z0-9._~-]{16,512}",
             "PRIM_DATASET_TOKEN": r"[A-Za-z0-9._~-]{16,512}",
             "PRIM_DAILY": r"[1-9][0-9]{0,6}", "PRIM_SECOND": r"[1-9][0-9]{0,2}"}
    for line in source.read_text(encoding="utf-8-sig").splitlines():
        if not line.strip():
            continue
        name, sep, value = line.partition("=")
        if not sep or name in values or name not in rules or not re.fullmatch(rules[name], value):
            raise SystemExit("Configuration invalide")
        values[name] = value
    if values.keys() != rules.keys() or int(values["PRIM_DAILY"]) > 1000000 or int(values["PRIM_SECOND"]) > 100:
        raise SystemExit("Champs ou limites invalides")
    directory.mkdir(mode=0o700,parents=True,exist_ok=True)
    for name, fields in [("dataset.env",["PRIM_DATASET_TOKEN"]),
                         ("prim.env",["PRIM_API_KEY","PRIM_DAILY","PRIM_SECOND"])]:
        with tempfile.NamedTemporaryFile(mode="w",dir=directory,delete=False) as tmp:
            for field in fields:
                tmp.write(field + "=" + values[field] + "\n")
        os.replace(tmp.name, directory / name)


if __name__ == "__main__":
    if os.geteuid() != 0 or len(sys.argv) != 2:
        raise SystemExit("sudo python3 -I import_config.py /chemin/prim.env")
    configure(Path(sys.argv[1]), Path("/etc/getmehome"))
    print("Configuration importée. Aucun jeton affiché.")
