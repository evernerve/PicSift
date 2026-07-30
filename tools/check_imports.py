"""Unused-import audit that is not fooled by CRLF line endings.

The shell version compared a symbol that still carried a trailing carriage return, so on any
CRLF file every single import looked unused. That is a false NEGATIVE for real problems and a
false alarm everywhere else -- worse than no check at all, because it was being trusted.
"""
import glob, re, sys

# Operators brought in for `by` delegation are never named in the body.
INVISIBLE = {"getValue", "setValue", "provideDelegate"}

problems = 0
for path in sorted(glob.glob("app/src/**/*.kt", recursive=True)):
    src = open(path, encoding="utf-8").read().replace("\r\n", "\n").replace("\r", "\n")
    lines = src.split("\n")
    body = "\n".join(l for l in lines if not l.startswith("import "))

    for line in lines:
        if not line.startswith("import "):
            continue
        spec = line[len("import "):].strip()
        # `import a.b.C as D` is used under the alias, not the original name.
        sym = spec.split(" as ")[-1].strip() if " as " in spec else spec.split(".")[-1]
        if sym in INVISIBLE or sym == "*":
            continue
        if not re.search(rf"\b{re.escape(sym)}\b", body):
            print(f"  UNUSED  {path.split('picsift/')[-1]}: {spec}")
            problems += 1

print()
print(f"{len(glob.glob('app/src/**/*.kt', recursive=True))} files checked, {problems} unused import(s).")
sys.exit(0)
