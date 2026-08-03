#!/usr/bin/env python3
"""Catches three-argument assertEquals calls whose delta is not a Double or Float.

JUnit only provides the delta form for Double and Float. Kotlin will not widen a Long or Int to
reach it, so the call fails with an opaque "none of the following candidates is applicable" that
names six overloads and does not mention the actual problem. This finds them in a second instead.

Usage:  python3 tools/check_asserts.py
Exit:   0 when clean, 1 when something needs fixing.
"""

from __future__ import annotations

import glob
import re
import sys


def split_args(call: str) -> list[str]:
    args, depth, buf = [], 0, ""
    for ch in call:
        if ch in "([":
            depth += 1
        elif ch in ")]":
            if depth == 0:
                break
            depth -= 1
        if ch == "," and depth == 0:
            args.append(buf.strip())
            buf = ""
        else:
            buf += ch
    if buf.strip():
        args.append(buf.strip())
    return args


def is_floating(expr: str) -> bool:
    """True only when the expression is unambiguously Double or Float.

    An explicit Long conversion wins over a decimal point: `1_000_000.0.toLong()` reads as floating
    to a naive check but is a Long, which is exactly the case that slipped through before.
    """
    if re.search(r"\.toLong\(\)|\.toInt\(\)|\bL\b|\d_?L\b", expr):
        return False
    return bool(re.search(r"\.toDouble\(\)|\.toFloat\(\)|\d+\.\d|\d+f\b|\bf\b", expr))


problems = 0
for path in sorted(glob.glob("app/src/test/**/*.kt", recursive=True)):
    src = open(path, encoding="utf-8").read().replace("\r\n", "\n")
    for number, line in enumerate(src.split("\n"), 1):
        stripped = line.strip()
        if not stripped.startswith("assertEquals("):
            continue
        args = split_args(stripped[len("assertEquals("):])
        if len(args) != 3 or args[0].startswith('"'):
            continue
        if not is_floating(args[2]):
            print(f"  {path.split('picsift/')[-1]}:{number}")
            print(f"      delta {args[2]!r} is not Double or Float — no JUnit overload matches")
            problems += 1

print()
print("assertEquals deltas are all Double or Float." if not problems
      else f"{problems} assertion(s) will not compile.")
sys.exit(1 if problems else 0)
