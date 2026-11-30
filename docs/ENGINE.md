# The bundled Blender engine

BPy Model Lab does not compile Blender itself. It downloads a prebuilt native
bundle and packages it into the APK.

## Where the bundle comes from

`.github/workflows/build-apk.yml`, step **"Download Blender Native Bundle"**:

```
ENGINE_REPO: Opboltejshshskidhdbd/blender
ENGINE_TAG:  engine-2
curl -fL -o engine-bundle.zip \
  "https://github.com/$ENGINE_REPO/releases/download/$ENGINE_TAG/engine-bundle.zip"
```

That release asset is a headless Android build (`blender -b`) of Blender 5.3 for
`arm64-v8a`. It contains `libblender.so`, `libpython3.13.so`, the Python standard
library compiled for Android, and the `bpy`/`bmesh`/`mathutils` modules.

## Where the engine's source is

The bundle is built from the user's fork, which derives from the community port:

- `https://github.com/Opboltejshshskidhdbd/blender` — the fork the `engine-2` tag is built from
- `https://github.com/simfeo/blender` (branch: `android`) — the community Android port it derives from

Both are public, which is what satisfies the GPL's corresponding-source obligation
for the bundled native libraries (see `NOTICE` at the repository root).

## How the app talks to it

`app/src/main/assets/engine_wrapper.py` is run as:

```
blender -b --python engine_wrapper.py
```

inside a separate `:engine` process (`org.blender.blender.EngineActivity`). The
wrapper reads `job.json`, runs the user's script with the helper prelude, exports
`model.glb`, and always writes `result.json` last. The app polls for that file.

## Licence

Blender is GPL-3.0-or-later, so this port is too, and so is any app that ships its
libraries. BPy Model Lab is therefore distributed under GPL-3.0 — see `LICENSE`
and `NOTICE`.
