#!/usr/bin/env python3
"""The gist of an Android ANR trace (/data/anr/anr_*): why, and the first lines of each process's main thread."""
import re
import sys

try:
    text = open(sys.argv[1], errors="replace").read()
except OSError as error:
    print(f"  (no trace: {error})")
    sys.exit(0)

limit = int(sys.argv[2]) if len(sys.argv) > 2 else 16
subject = re.search(r"^Subject: (.*)$", text, re.M)
print(f"  why: {subject.group(1).strip() if subject else 'not in the trace'}")
for block in re.split(r"^----- pid ", text, flags=re.M)[1:3]:
    cmd = re.search(r"^Cmd line: (.*)$", block, re.M)
    print(f"  process {cmd.group(1).strip() if cmd else '?'}, its main thread:")
    main = re.search(r'^"main" .*?(?=^\s*$)', block, re.M | re.S)
    for line in (main.group(0).splitlines()[:limit] if main else ["(no main thread in the trace)"]):
        print(f"    {line.strip()[:150]}")
