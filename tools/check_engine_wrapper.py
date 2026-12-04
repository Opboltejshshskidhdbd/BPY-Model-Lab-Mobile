#!/usr/bin/env python3
"""Checks the engine wrapper, and the helper library inside it.

The wrapper holds the helper library as a string of Python. That string is not code as
far as the compiler is concerned, so a mistake in it is not found until the phone runs
it — and then the whole engine stops, with nothing to say why.

So the string is taken out and compiled on its own, here.
"""
import io
import sys

PATH = "app/src/main/assets/engine_wrapper.py"
MARKER = "PRELUDE_SRC = r'''"

source = io.open(PATH, encoding="utf-8").read()

# The wrapper itself.
try:
    compile(source, "engine_wrapper.py", "exec")
except SyntaxError as error:
    print("%s:%s: %s" % (PATH, error.lineno, error.msg))
    print("    %s" % (error.text or "").strip())
    sys.exit(1)
print("engine wrapper: syntax OK")

# The helper library inside it.
start = source.find(MARKER)
if start < 0:
    print("the helper library was not found in the wrapper")
    sys.exit(1)
start += len(MARKER)
end = source.find("'''", start)
if end < 0:
    print("the helper library is not closed")
    sys.exit(1)
library = source[start:end]
try:
    compile(library, "bpy_prelude.py", "exec")
except SyntaxError as error:
    print("the helper library has a mistake at line %s: %s" % (error.lineno, error.msg))
    print("    %s" % (error.text or "").strip())
    sys.exit(1)
print("helper library: syntax OK")
