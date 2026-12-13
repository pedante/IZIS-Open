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
read -rp '1. English    2. 简体中文 > ' language
if [[ $language == 2 ]]; then
    echo '请用软件管理器安装 Python 3.13、venv 和 Tk 或 uv，再重新运行安装程序。'
else
    echo 'Install Python 3.13 with venv and Tk or uv from your software manager, then try again.'
fi
exit 1
