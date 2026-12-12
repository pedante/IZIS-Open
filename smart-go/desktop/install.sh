#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
[[ $(uname -sm) == 'Linux x86_64' ]] || { echo 'Requires Linux x86-64'; exit 1; }
for tool in git openssl curl sha256sum flock; do command -v "$tool" >/dev/null || { echo "Install $tool first"; exit 1; }; done
mkdir -p runtime vendor
revision=f4981cf905cece90085ce4e3967415d0c16d525f
if [[ ! -d vendor/katrain ]]; then
    git init vendor/katrain
    git -C vendor/katrain fetch --depth=1 https://github.com/sanderland/katrain.git "$revision"
    git -C vendor/katrain checkout --detach "$revision"
fi
[[ $(git -C vendor/katrain rev-parse HEAD) == "$revision" ]] || { echo "Existing KaTrain differs. Use a separate checkout with $revision"; exit 1; }
[[ -s vendor/katrain/katrain/models/b10c384h6nbttflrs.bin.gz ]] || { echo 'Missing KaTrain standard model'; exit 1; }
if [[ ! -d .venv ]]; then
    if command -v python3.13 >/dev/null; then python3.13 -m venv .venv
    elif command -v uv >/dev/null; then uv venv --seed --python 3.13 .venv
    else echo 'Install Python 3.13 with venv or uv'; exit 1; fi
fi
.venv/bin/python -m pip install -r requirements.txt
if [[ ! -x runtime/katago/squashfs-root/AppRun ]]; then
    echo 'Downloading official KataGo 1.18.1 CPU build from GitHub. KaTrain includes the standard network.'
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    curl -fL https://github.com/lightvector/KataGo/releases/download/v1.18.1/katago-v1.18.1-eigen-linux-x64.zip -o "$tmp/katago.zip"
    echo "993b642601e806037003d11e43775e7b4fc65281aed9b9469b7122f18fc16811  $tmp/katago.zip" | sha256sum -c -
    .venv/bin/python -m zipfile -e "$tmp/katago.zip" "$tmp"
    (cd "$tmp" && chmod +x katago && ./katago --appimage-extract >/dev/null)
    mkdir -p runtime/katago
    [[ ! -e runtime/katago/squashfs-root ]] || { echo 'Existing KataGo directory incomplete. Check permissions.'; exit 1; }
    mv "$tmp/squashfs-root" runtime/katago/
fi
runtime/katago/squashfs-root/AppRun version
if [[ ${1:-} == --autostart ]]; then
    autostart=${XDG_CONFIG_HOME:-$HOME/.config}/autostart
    mkdir -p "$autostart"
    printf '[Desktop Entry]\nType=Application\nName=Smart Go\nExec="%s/run.sh"\n' "$PWD" >"$autostart/smart-go.desktop"
fi
echo 'Ready. Start with ./run.sh'
