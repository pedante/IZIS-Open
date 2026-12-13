#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
umask 077
for python in python3.13 python3; do
    if "$python" -c 'import sys; sys.exit(sys.version_info < (3, 9))' 2>/dev/null; then
        exec "$python" -X utf8 guided.py
    fi
done
if command -v uv >/dev/null; then
    exec uv run --no-project --python 3.13 guided.py
fi
echo 'Install Python 3.13 with venv or uv from your software manager, then try again.'
exit 1
