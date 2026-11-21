"""Install the released KataGo Human SL network once per desktop checkout."""

import hashlib
from pathlib import Path
import shutil
import tempfile
from urllib.request import urlopen

NAME = "b18c384nbt-humanv0.bin.gz"
URL = "https://github.com/lightvector/KataGo/releases/download/v1.15.0/" + NAME
SHA256 = "637746e44f0efe00ad1245a50aa9bbf0716efe364c43965ead97bd6835d84ab5"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def install(directory):
    model = Path(directory) / NAME
    try:
        if model.is_file() and digest(model) == SHA256:
            return model
        print("Installing the ranked-opponent model (99 MB, first launch only)…", flush=True)
        model.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=model.parent) as temp:
            download = Path(temp) / NAME
            with urlopen(URL, timeout=60) as response, download.open("wb") as out:
                shutil.copyfileobj(response, out, length=1024 * 1024)
            if digest(download) != SHA256:
                raise ValueError("official model checksum did not match")
            download.replace(model)
        return model
    except (OSError, ValueError) as error:
        raise ValueError(f"Could not install the ranked-opponent model: {error}. Check your internet connection and available disk space, then restart the companion.") from None
