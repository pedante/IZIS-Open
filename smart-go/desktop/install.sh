#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
for tool in git openssl curl flock; do command -v "$tool" >/dev/null || { echo "Install $tool first"; exit 1; }; done
mkdir -p runtime
exec 9>runtime/smart-go.lock
flock -n 9 || { echo 'Close the running IZIS Open Companion and retry'; exit 1; }
if [[ ! -e .venv ]]; then
    if command -v python3.13 >/dev/null; then python3.13 -m venv .venv
    elif command -v uv >/dev/null; then uv venv --seed --python 3.13 .venv
    else echo 'Install Python 3.13 with venv or uv'; exit 1; fi
    set -- --new-env "$@"
fi
exec .venv/bin/python manage.py install "$@"
