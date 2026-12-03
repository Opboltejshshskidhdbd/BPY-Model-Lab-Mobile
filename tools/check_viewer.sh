#!/usr/bin/env bash
# Checks the viewport's own script.
#
# The viewport is a page of JavaScript in a WebView. When it has a mistake in it, the
# page does not show an error: it simply never draws, and the screen stays black. A
# syntax check catches that before the build does, in a second, instead of after a
# download of a hundred and sixty megabytes and a rebuild on the phone.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 - <<'PY'
import io, os, re, sys
src = io.open('app/src/main/assets/viewer.html', encoding='utf-8').read()
m = re.search(r'<script>\n(.*?)\n  </script>', src, re.S)
if not m:
    print("no inline script found in the viewer")
    sys.exit(1)
os.makedirs('.work', exist_ok=True)
io.open('.work/viewer-inline.js', 'w', encoding='utf-8').write(m.group(1))
PY
node --check .work/viewer-inline.js
echo "viewer script: syntax OK"
