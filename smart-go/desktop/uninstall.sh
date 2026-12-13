#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [[ -d runtime ]]; then
    exec 9>runtime/smart-go.lock
    flock -n 9 || { echo 'Close IZIS Open Companion first'; exit 1; }
fi
exec python3 manage.py uninstall "$@"
