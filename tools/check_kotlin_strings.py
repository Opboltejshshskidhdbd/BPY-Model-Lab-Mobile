#!/usr/bin/env python3
"""Catches a Kotlin string literal that has been split across two lines.

A line break inside a string literal is a syntax error, and the compiler says so in
a message that points at the wrong line. This points at the right one.

It happens when the file is written by a script: the script sees a newline where a
backslash and an n were meant, and the string is broken in half.
"""
import io
import os
import re
import sys

root = "app/src/main/java"
bad = 0
checked = 0

for base, _, files in os.walk(root):
    for name in files:
        if not name.endswith(".kt"):
            continue
        path = os.path.join(base, name)
        checked += 1
        lines = io.open(path, encoding="utf-8").read().split("\n")
        for i in range(len(lines) - 1):
            # A line whose quotes do not pair, followed by a line that closes one,
            # is a string that was broken across the newline.
            stripped = re.sub(r"\\.", "", lines[i])
            if stripped.count('"') % 2 == 1:
                nxt = lines[i + 1].strip()
                if nxt.startswith('"') or nxt.startswith(")"):
                    print("%s:%d: a string literal is split across two lines" % (path, i + 1))
                    print("    %s" % lines[i].strip()[:90])
                    print("    %s" % nxt[:60])
                    bad += 1

print("%d Kotlin files checked, %d broken string literal(s)" % (checked, bad))
sys.exit(1 if bad else 0)
