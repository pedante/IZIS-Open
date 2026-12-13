#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
[[ -x .venv/bin/python ]] || { echo 'Run ./install.sh first'; exit 1; }
if [[ ${1:-} != --pair ]]; then
    [[ -n ${DISPLAY:-}${WAYLAND_DISPLAY:-} ]] || { echo 'Start from a graphical desktop session'; exit 1; }
    exec 9>runtime/smart-go.lock
    flock -n 9 || { echo 'IZIS Open Companion already running'; exit 1; }
fi
profile=${IZIS_RUNTIME:-runtime/local-9}
if [[ ! -e $profile && -f runtime/session/config.json ]]; then profile=runtime/session; fi
size=$(.venv/bin/python -c 'import json,sys,pathlib
p=pathlib.Path(sys.argv[1])/"config.json"
print(json.loads(p.read_text())["game"]["size"] if p.exists() else 9)' "$profile")
exec .venv/bin/python -m izis_katrain.launch --runtime "$profile" --size "$size" --control-port 8767 --on-demand "$@"
