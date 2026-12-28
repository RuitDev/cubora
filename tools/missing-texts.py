#!/usr/bin/env python3
"""What the languages in translations/ still lack. Without a language: a count for each. With one, such as "hu": the
missing lines, ready to translate and to add to translations/hu/all.yml."""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent / "translations"
LINE = re.compile(r'^\s*("(?:[^"\\]|\\.)*")\s*:\s*("(?:[^"\\]|\\.)*")\s*(#.*)?$')


def read(folder):
    out = {}
    for file in sorted(folder.glob("*.yml")):
        for line in file.read_text(encoding="utf-8").splitlines():
            found = LINE.match(line)
            if found:
                key, value = json.loads(found[1]), json.loads(found[2])
                out[key] = value or out.get(key, "")
    return out


english = [key for key in read(ROOT / "en") if key != "@language"]
if len(sys.argv) > 1:
    have = read(ROOT / sys.argv[1])
    for key in english:
        if not have.get(key):
            print(f'{json.dumps(key, ensure_ascii=False)}: ""')
else:
    for folder in sorted(one for one in ROOT.iterdir() if one.is_dir() and one.name != "en"):
        have = read(folder)
        print(f"{folder.name}: {sum(1 for key in english if not have.get(key))} of {len(english)} are missing")
