#!/usr/bin/env bash
# Ubuntu 22.04+ ; leave the existing site's web server untouched.
set -euo pipefail
if (( $# > 1 )); then echo "Usage: sudo bash install.sh [prim.env]"; exit 1; fi
if (( $# == 1 )); then credentials=$(realpath -e -- "$1"); fi
cd "$(dirname "$0")"
test "$(id -u)" = 0 || { echo "Lancer avec sudo bash install.sh"; exit 1; }
python3 -c 'import sys; assert sys.version_info >= (3,10)'
target=/opt/getmehome
if [[ -e "$target" && ! -f "$target/.getmehome" ]]; then
    echo "$target déjà occupé. Installation interrompue."
    exit 1
fi
if ! id getmehome >/dev/null 2>&1; then
    useradd --system --user-group --home-dir /var/lib/getmehome --shell /usr/sbin/nologin getmehome
fi
install -d -m 755 "$target" "$target"/{public,compiler,classes,deploy}
touch "$target/.getmehome"
install -d -m 700 /etc/getmehome
install -d -o getmehome -g getmehome -m 700 /var/lib/getmehome
if (( $# == 1 )); then
    python3 -I import_config.py "$credentials"
elif [[ ! -f /etc/getmehome/prim.env ]]; then
    (umask 077; printf 'PRIM_API_KEY=\nPRIM_DAILY=950\nPRIM_SECOND=4\n' > /etc/getmehome/prim.env)
fi
install -m 644 app.py refresh.py traffic.py requirements.txt test_server.py "$target/"
install -m 644 public/*.html public/licence.pdf "$target/public/"
install -m 644 compiler/{Feed,Network,Prepare}.java "$target/compiler/"
install -m 644 deploy/*.conf "$target/deploy/"
python3 -m venv "$target/venv"
"$target/venv/bin/python" -m pip install --only-binary=:all: --require-hashes -r "$target/requirements.txt"
javac --release 17 -encoding UTF-8 -proc:none -d "$target/classes" "$target"/compiler/*.java
(cd "$target" && runuser -u getmehome -- "$target/venv/bin/python" -B -m unittest -v test_server)
install -m 644 deploy/getmehome*.service deploy/getmehome-feed.timer /etc/systemd/system/
systemctl daemon-reload
systemctl enable getmehome.service getmehome-feed.timer
systemctl restart getmehome.service getmehome-feed.timer
systemctl start getmehome-feed.service
curl -fsS http://127.0.0.1:18473/getmehome/health
echo
echo "Vérifier la configuration PRIM et intégrer le proxy HTTPS. Voir README.md."
