#!/usr/bin/env bash
# Rebuilds the viewport's Three.js bundle.
#
# The viewport is loaded from the app's own storage, and a browser will not fetch an
# ES module from there. So Three.js and the two addons are bundled into one ordinary
# script, which the page loads the way it always did.
#
# Run this after changing the Three.js version or the addons.
set -euo pipefail
cd "$(dirname "$0")/../app/src/main/assets"

mkdir -p addons/controls addons/loaders addons/utils
VERSION="0.187.0"
BASE="https://unpkg.com/three@${VERSION}"

curl -sL -o three.module.js "${BASE}/build/three.module.js"
curl -sL -o three.core.js   "${BASE}/build/three.core.js"
curl -sL -o addons/controls/OrbitControls.js "${BASE}/examples/jsm/controls/OrbitControls.js"
curl -sL -o addons/loaders/GLTFLoader.js    "${BASE}/examples/jsm/loaders/GLTFLoader.js"
curl -sL -o addons/utils/BufferGeometryUtils.js "${BASE}/examples/jsm/utils/BufferGeometryUtils.js"
curl -sL -o addons/utils/SkeletonUtils.js       "${BASE}/examples/jsm/utils/SkeletonUtils.js"

cat > three-entry.js <<'ENTRY'
import * as THREE from './three.module.js';
import { OrbitControls } from './addons/controls/OrbitControls.js';
import { GLTFLoader } from './addons/loaders/GLTFLoader.js';

// Both ways of reaching them, because the addons are not part of Three.js itself and
// a call to THREE.OrbitControls would otherwise fail with "is not a constructor".
// The assignments go through the global object: an imported namespace cannot be
// assigned to directly.
window.THREE = THREE;
window.OrbitControls = OrbitControls;
window.GLTFLoader = GLTFLoader;
window.THREE.OrbitControls = OrbitControls;
window.THREE.GLTFLoader = GLTFLoader;
ENTRY

npx --yes esbuild@0.25.0 three-entry.js --bundle --format=iife \
  --outfile=three-bundle.js --legal-comments=none --alias:three=./three.module.js

rm -rf three-entry.js three.module.js three.core.js addons
echo "three-bundle.js rebuilt ($(wc -c < three-bundle.js) bytes)"
