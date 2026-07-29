#!/usr/bin/env python3
"""Fast well-formedness check for every XML resource in the project.

Why this exists: a malformed resource fails ~2 minutes into a Gradle run, and with no
local Android SDK each CI round-trip is expensive. This catches the same class of error in
about a second, and can be run anywhere Python exists.

It also checks one rule that trips people up and that a plain parser reports obscurely:
XML forbids a double hyphen anywhere inside a comment. Writing "--" as an em dash in a
comment is valid Kotlin and invalid XML, and aapt's error message does not make the cause
obvious.

Usage:  python3 tools/check_xml.py
Exit:   0 if everything is well formed, 1 otherwise.
"""

from __future__ import annotations

import glob
import io
import re
import sys
import xml.dom.minidom

ROOTS = ("app/src/**/*.xml",)
COMMENT = re.compile(r"<!--(.*?)-->", re.S)


def check(path: str) -> list[str]:
    problems: list[str] = []
    try:
        source = io.open(path, encoding="utf-8").read()
    except OSError as exc:
        return [f"unreadable: {exc}"]

    for body in COMMENT.findall(source):
        if "--" in body:
            snippet = " ".join(body.split())[:70]
            problems.append(
                f'double hyphen inside a comment (illegal in XML): "...{snippet}..."'
            )

    try:
        xml.dom.minidom.parseString(source)
    except Exception as exc:  # noqa: BLE001 - any parse failure is a failure
        problems.append(f"not well formed: {exc}")

    return problems


def main() -> int:
    paths = sorted({p for root in ROOTS for p in glob.glob(root, recursive=True)})
    if not paths:
        print("no XML files found - is this being run from the repository root?")
        return 1

    failures = 0
    for path in paths:
        problems = check(path)
        if problems:
            failures += 1
            print(f"FAIL  {path}")
            for problem in problems:
                print(f"      {problem}")
        else:
            print(f"ok    {path}")

    print()
    if failures:
        print(f"{failures} of {len(paths)} XML files are broken.")
        return 1
    print(f"All {len(paths)} XML files are well formed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
