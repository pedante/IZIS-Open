"""Check the two Android string catalogs without an SDK or third-party packages."""
from collections import Counter
from pathlib import Path
import re
from xml.etree import ElementTree

ROOT = Path(__file__).parent / "app/src/main/res"
FORMAT = re.compile(r"%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z%])")


def signature(value):
    implicit = 0
    fields = Counter()
    for match in FORMAT.finditer(value):
        index, kind = match.groups()
        if not index and kind not in ("%", "n"):
            implicit += 1
        fields[(int(index or implicit) if kind not in ("%", "n") else 0, kind)] += 1
    return fields


def catalog(folder):
    result = {}
    for entry in ElementTree.parse(ROOT / folder / "strings.xml").findall("string"):
        key = entry.attrib["name"]
        if key in result:
            raise ValueError(f"{folder} duplicates {key}")
        result[key] = signature("".join(entry.itertext()))
    return result


if __name__ == "__main__":
    assert signature("%1$s %2$+.1f%%") == signature("%2$+.1f%% %1$s")
    assert signature("%1$s %2$d") != signature("%1$s %1$d")
    assert signature("%s") != signature("%d")
    en, zh = catalog("values"), catalog("values-b+zh+Hans")
    missing = en.keys() ^ zh.keys()
    incorrect = {key for key in en.keys() & zh.keys() if en[key] != zh[key]}
    if missing or incorrect:
        raise SystemExit(f"Unpaired keys {sorted(missing)}\nFormat mismatch {sorted(incorrect)}")
    print(f"{len(en)} matching English and Simplified Chinese string resources")
