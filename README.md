# BPy Model Lab

### Real Blender 5.3, running headless on your Android phone.

> Write or generate Blender Python. Run it on the actual Blender engine — inside the app, on your phone, with no server, no account, and no monthly bill. Export GLB and take it with you.

```
Android app · arm64 · no server · no cost · GPL open source
```

---

## Table of contents

- [Why this exists](#why-this-exists)
- [What it does](#what-it-does)
- [Two engines, one app](#two-engines-one-app)
- [The AI pipeline](#the-ai-pipeline)
- [Procedural PBR textures](#procedural-pbr-textures)
- [Photo → 3D, on device](#photo--3d-on-device)
- [Design system](#design-system)
- [Architecture](#architecture)
- [Tech stack](#tech-stack)
- [Build it yourself](#build-it-yourself)
- [Requirements & honest limitations](#requirements--honest-limitations)
- [Project layout](#project-layout)
- [Roadmap](#roadmap)
- [License](#license)

---

## Why this exists

BPy Model Lab started as a browser workbench: paste a Blender Python script, run it in headless Blender on a server, get a GLB back with a 3D preview. Useful — if you had a server.

Two things made that unshippable:

1. **It cost money to run.** A public server that executes arbitrary Python is a liability and a bill.
2. **PC users already have Blender.** Nobody installs a weaker Blender on their laptop.

So the target became phones. Which raised the hard question: **does Blender even run on Android?**

The answer turned out to be yes — with a catch. There is a community port of Blender 5.3 for Android ([`simfeo/blender`](https://github.com/simfeo/blender)), and its scripting engine worked beautifully: `bpy` imported, scripts ran, FBX and GLB exported and opened cleanly.

But the full Blender **GUI** fell apart on one test device — a Mali GPU without good Vulkan support. Half the UI visible, half invisible, geometry rendering as stray lines.

That failure was the key insight:

> **The problem was never the scripting engine. The problem was Blender's window.**

So this app takes the two halves apart:

| | What it uses | Why |
|---|---|---|
| **Blender** | Headless, background mode, no window, no GPU | It is the only real `bpy` on Android |
| **Everything else** | Native Compose UI + a Three.js WebView | WebGL works on the devices where Blender's Vulkan path does not |

Blender runs in a separate `:engine` process, writes a `result.json`, and is killed. The app never shows a Blender window — it shows its own.

The result: **the scripting works on phones that Blender's own GUI cannot render on.** No server, so the hosting bill is ₹0, and the app can stay free and open source forever.

---

## What it does

- **Write Blender Python on a phone.** A real editor with syntax highlighting, undo/redo, a snippet toolbar, and a line-numbered gutter.
- **Generate it with AI.** Describe a model in words; get a complete, runnable Blender script, executed and rendered.
- **See the result immediately.** A live 3D viewport with orbit controls, wireframe, auto-rotate, camera presets, and a Roblox-scale reference figure.
- **Turn a photo into a 3D model.** On-device TripoSR inference — no upload, no cloud.
- **Export and share.** GLB, OBJ, or the Python source itself, through the Android share sheet.
- **Save your work.** A local script library with favourites and per-script vertex/face counts.
- **Know what you are looking at.** The top bar always states whether the model came from real Blender 5.3 or the Kotlin preview engine.

### The six verified examples

The template gallery ships six complete, tested Blender scripts — the same corpus the AI learns from:

| Script | What it is | Category |
|---|---|---|
| **Galaxy Axe** | a two-handed axe cut from a spiral galaxy | *Weapons* |
| **Godslayer Sword** | a legendary greatsword on a display plinth | *Weapons* |
| **Skeleton Dragon** | a skeletal dragon over volcanic terrain | *Creatures* |
| **Sky Serpent** | a long serpentine dragon coiled through the air | *Creatures* |
| **World Tree** | a colossal tree with recursive branching | *Nature* |
| **Sky Temple** | a floating temple above the clouds | *Architecture* |

Tap one and it runs. They are the app's proof of what it is for.

---

## Two engines, one app

### The native engine — real Blender 5.3

The community Android Blender port is a **C++ codebase of roughly 88 MB of source**. You cannot copy that into an APK. It has to be **compiled** into `.so` libraries.

So the engine is built in CI, from a fork, with the NDK, and published as a release asset. The app downloads that bundle and packages it as `jniLibs` plus a `data/` folder.

At runtime the app starts `org.blender.blender.EngineActivity` in a **separate `:engine` process**, pointed at a `job.json`. The engine:

1. loads `engine_wrapper.py` and a preloaded helper library,
2. runs the user's script **statement by statement**, so one failing line does not kill the model,
3. post-processes the scene — materials, UVs, normals,
4. exports a GLB with generated textures embedded,
5. writes `result.json` **last**, which the app polls for,
6. exits — the process is killed after every run.

A desktop compatibility layer sits on top: Cycles requests are mapped to EEVEE, blend-relative paths are redirected, viewport setup is skipped, and `bpy.context.screen` access is neutralised.

### The preview engine — pure Kotlin

When the native bundle is missing (or a run fails), a Kotlin interpreter takes over. It parses a subset of Python — assignments, expressions, arithmetic, function calls, control flow — and builds meshes directly. It is an **approximation**, and the UI says so: the engine badge flips from `REAL 5.3` to `PREVIEW`.

---

## The AI pipeline

Getting an LLM to write working Blender Python is harder than it sounds. The first version of this app produced code that was **entirely on one line, incomplete, with fake reasoning logs**. The pipeline was rebuilt around a set of hard-won rules.

### The flow

```
User prompt
    ↓
Prompt enhancement ──── short prompts expanded into a design brief
    ↓
PASS 1 · PLAN ──────── a JSON design: palette, anchors, groups, assembly rules
    ↓
PASS 2 · SCRIPT ────── complete Blender Python from that plan
    ↓
Continuation ────────── if the output was cut off, ask for the rest (up to 3×)
    ↓
Re-format ──────────── if line breaks were lost, ask for a clean reformat
    ↓
Execute ────────────── Blender runs it
    ↓
Repair loop ────────── feed Blender's own errors back to the model, retry (up to 2×)
    ↓
Keep the best version
```

### The pieces that make it work

**A preloaded helper library.** Before the user's script runs, the engine injects 21 helpers — `cube`, `cylinder`, `cone`, `uv_sphere`, `torus`, `beam`, `limb`, `ring`, `loft`, `section`, `sweep`, `prism`, `parametric_profile`, `catmull`, `mirror_x`, `subsurf`, `bevel`, `jitter`, `make_mat`, `make_pbr`. The model does not rewrite them. Scripts stay short, examples actually run, and the same helper names appear in the prompt, the reference, and the engine.

**A knowledge system.** The model is told *how things are built*, not just what the API is. One core page applies to every subject; up to two subject pages are selected by keywords:

- **Humanoid** — real proportions measured from sculpted references: an adult muscular man is 7.5–8 heads tall, shoulders at 0.82 of height, waist at 0.60, knee at 0.27, thigh width 0.08. Plus a stylised chibi set.
- **Serpentine** — a dragon's body is about 0.04 of its length through the middle, the neck narrows to 0.026, the tail tapers to a point at 0.004, legs sit at 23–28% and 72–77% of the length.
- **Hard-surface** — car bodies are lofts of rounded-box sections; wheels are cylinders on the Y axis; real sizes in metres.
- **Nature** — trunks and branches are swept along curved paths with shrinking radii; rocks are jittered icospheres.
- **Architecture** — towers are lathes, roofs are prisms, floors stack on exact heights.

**A sanitizer.** Whatever comes back is cleaned before it reaches Blender: Markdown fences stripped, `<think>` blocks removed, prose dropped, literal `\n` sequences turned back into real newlines, and cut-off output detected so it can be continued instead of executed.

**Honest streaming.** The reasoning shown in the app is the provider's real reasoning — Gemini thought summaries, Anthropic thinking deltas, OpenAI reasoning content. Nothing is faked. When a provider has no reasoning channel, the app shows a truthful status line (`Planning… 4200 chars, 12s`) rather than pretending.

**A repair loop.** When Blender reports failures, the errors are condensed to the `user_script.py` line plus the final exception, sent back to the model, and the fixed script is run again. The version with the fewest errors and the most geometry wins — and a failed run never destroys the model that was already on screen.

### Providers

| Provider | Key needed | Notes |
|---|:-:|---|
| **Auto-Detect** | — | First configured provider, else Gemini via Firebase |
| **Gemini (Firebase)** | — | Uses the app's own project |
| **Gemini (Direct)** | ✓ | |
| **OpenAI** | ✓ | |
| **Anthropic** | ✓ | |
| **FreeLLMAPI** | — | For a self-hosted model |
| **Custom OpenAI-compatible** | — | Any local or proxied endpoint |
| **Offline templates** | — | **Free, no key, no internet.** Procedural scripts from built-in templates |

---

## Procedural PBR textures

Realism on a phone does not come from more polygons. It comes from **texture maps** — and bundling those would make the APK enormous.

So the textures are **generated at runtime, inside Blender, with numpy**, and embedded into the exported GLB. Nothing is bundled. The APK grows by zero bytes.

`make_pbr(name, kind, color, ...)` builds a height field from fractal noise and derives three maps from it:

| Map | What it carries |
|---|---|
| **Albedo** | the colour pattern — and only when a second colour is given |
| **Normal** | surface relief, computed from the height gradient |
| **Roughness** | micro-variation in how the surface scatters light |

Thirteen material kinds are available:

`leather` · `brushed` · `hammered` · `damascus` · `scales` · `wood` · `stone` · `weave` · `carbon` · `tread` · `panels` · `flake` · `bumps`

```python
carbon = make_pbr("Carbon", "carbon", (0.10, 0.10, 0.12), (0.05, 0.05, 0.06),
                   metallic=0.8, roughness=0.2, rough_var=0.15,
                   normal_strength=1.5, tiles=(2, 2), seed=1)
```

`loft()` generates UVs as it skins a solid, so textures land correctly on curved bodies, blades, and grips. The AI knows about `make_pbr` and will apply textured materials to the important surfaces on its own.

---

## Photo → 3D, on device

TripoSR runs locally through ONNX Runtime:

1. an image encoder and triplane transformer turn a photo into a triplane representation,
2. a NeRF decoder is queried on a density grid,
3. **surface nets** mesh the grid into a watertight triangle surface,
4. a second decoder pass colours the vertices,
5. the mesh is written straight to a GLB with smooth normals.

The model is downloaded once from Hugging Face — roughly **1.6 GB for the compact export** — into the app's own storage. It is never uploaded, and the photo never leaves the phone.

### Before you download: the app checks your phone

The model manager reads the device's RAM, free storage, ABI, and core count, then rates every model variant:

| Fit | Meaning |
|---|---|
| **Good** | should run well |
| **Possible** | use Fast or Balanced quality; close other apps |
| **Risky** | may run out of memory |
| **Won't run** | needs a different device |

There is also a **real benchmark**: a matrix-multiply CPU test reporting actual GFLOPS, plus a probe of how much native memory the app can currently allocate. Numbers on a spec sheet are not numbers on your phone.

Two model variants are offered — a compact export and a larger one — and four quality presets (96², 128², 192², 256²). The recommended one is marked, and the others are still yours to choose.

---

## Design system

**The Dark Atelier** — a workbench, not a showcase. One warm accent in a warm charcoal room, with a single cool hue reserved for machine state.

```
Obsidian Ground  #100D0A   the room
Panel Charcoal   #1D1813   sheets, toolbars, panels
Panel Raised     #2E241B   selected controls
Hairline Umber   #4A3E32   every 1dp border
Editor Ink       #090807   the code plane, recessed below the ground

Bone             #F6F1E9   primary text
Ash              #B3A695   secondary text
Graphite         #9E9180   muted text

Blender Ember    #F57921   the one acting colour
Ink on Pigment   #140C06   the foreground on every saturated fill
```

Two rules run through the whole app:

**Ink on pigment.** Every saturated fill carries a near-black warm foreground, never white. A filled button reads as pigment stamped with ink. It is also the accessibility floor: white on Blender Ember measured **2.75:1** and failed; ink on Ember measures **7.04:1** and passes with room to spare.

**Ember means active.** The camera row, the viewport toggles, the library cards, the template tab, and the AI panel's high-thinking switch all use the same signal. There is no second way to say "on".

Type has two voices and no third. **Space Grotesk** carries everything the app says to you. **Roboto Mono** carries everything a machine produced — code, logs, counts, timings, statuses. Inside the editor, Python is coloured by token kind: keywords in ember, strings in signal cyan, numbers in sage green, builtins in indigo, comments in graphite *and italic*, so colour is never the only signal.

Full specifications live in [`DESIGN.md`](DESIGN.md), with product truth in [`PRODUCT.md`](PRODUCT.md).

---

## Architecture

```
┌──────────────────────────────────────────────────────────────┐
│  Android app (Kotlin · Jetpack Compose)                       │
│                                                              │
│  ┌────────────┐  ┌───────────────┐  ┌─────────────────────┐  │
│  │  UI layer  │  │  ViewModel    │  │  Room database      │  │
│  │  screens/  │→ │  StateFlows   │→ │  script library     │  │
│  │  viewer/   │  │  undo/redo    │  │  favourites, counts │  │
│  └─────┬──────┘  └───────┬───────┘  └─────────────────────┘  │
│        │                 │                                  │
│  ┌─────▼─────────────────▼──────┐  ┌──────────────────────┐  │
│  │  AI pipeline                 │  │  Neural engine       │  │
│  │  plan → script → continue    │  │  TripoSR (ONNX)      │  │
│  │  → reformat → repair         │  │  surface nets → GLB  │  │
│  │  8 providers · SSE streaming │  │  device profiling    │  │
│  └─────────────┬────────────────┘  └──────────────────────┘  │
│                │                                            │
│  ┌─────────────▼─────────────────────────────────────────┐  │
│  │  Three.js WebView viewer                                │  │
│  │  orbit controls · wireframe · grid · camera presets     │  │
│  └─────────────────────────────────────────────────────────┘  │
│                │ job.json                                    │
│  ┌─────────────▼─────────────────────────────────────────┐  │
│  │  :engine process                                        │  │
│  │  Blender 5.3 headless  →  engine_wrapper.py             │  │
│  │  helper prelude · statement isolation · GLB export      │  │
│  └─────────────────────────────────────────────────────────┘  │
└──────────────────────────────────────────────────────────────┘
```

---

## Tech stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.2.10 |
| UI | Jetpack Compose (BOM 2024.09.00), Material 3 |
| Architecture | MVVM with `StateFlow`, `AndroidViewModel` |
| Persistence | Room 2.7.0 (KSP) |
| 3D engine | Blender 5.3.0 Alpha — community Android port, headless build |
| Scripting | CPython bundled with Blender, executed in-process |
| Viewer | three.js + OrbitControls + GLTFLoader (bundled, offline) |
| Neural | ONNX Runtime for Android 1.27.0 (TripoSR) |
| AI | Firebase AI Logic (BoM 34.17.0), OkHttp 4.10 SSE, Moshi 1.15.2 |
| Build | Gradle 9.1.1 · AGP 9.1.1 · JDK 17 · NDK r30+ |
| CI | GitHub Actions — builds the engine bundle, then the APK |
| Min SDK | 24 · Target SDK 36 · **arm64-v8a only** |

---

## Build it yourself

### The app

```bash
git clone https://github.com/Opboltejshshskidhdbd/BPY-Model-Lab-Mobile.git
cd BPY-Model-Lab-Mobile

# The Blender engine bundle is a separate release asset (hundreds of MB).
mkdir -p engine_bundle && cd engine_bundle
curl -fL -o engine-bundle.zip \
  "https://github.com/Opboltejshshskidhdbd/blender/releases/download/engine-2/engine-bundle.zip"
unzip -q engine-bundle.zip -d .
cd ..

# Build
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

### The engine

The engine is **not** in this repository — it is Blender's C++ source, compiled for arm64 with the NDK. CI builds it and publishes the result as a release asset.

### Release builds

Tag a version and CI publishes a release:

```bash
git tag v1.0.0 && git push origin v1.0.0
```

Every push also refreshes a rolling `latest` release.

---

## Requirements & honest limitations

This project runs on an **alpha** port of Blender. That is the whole story, and it is worth being precise about.

| | |
|---|---|
| **Architecture** | `arm64-v8a` only. 32-bit devices are not supported. |
| **Android version** | The app runs on Android 7.0 (API 24) and up. The **engine** needs Android 12+ and a Vulkan-capable GPU for the parts of Blender it still links. |
| **Vulkan** | Required by the GUI port — which is why this app does not use it. Headless mode does not open a window. |
| **The port is alpha** | Blender 5.3.0 Alpha, from a community fork, not distributed by the Blender Foundation. Things break. |
| **APK size** | Large, because it contains Blender's native libraries. This is the price of real `bpy` on a phone. |
| **`multiprocessing`** | Does not work on Android. Scripts must avoid it. |
| **Blender's asset library** | Needs network services Android does not provide. Scripts must not rely on it. |
| **Cycles** | Not in this build. Scripts requesting it are mapped to EEVEE. |
| **No GUI** | This app is Blender's **scripting** surface. The modelling UI, sculpting, rigging, and animation timeline are not here — yet. |

**Licensing:** Blender is GPL. Bundling it makes this app GPL too. That is not a limitation to apologise for — it is the price of the engine, and the app is free and open source because of it.

**Privacy:** scripts, models, and photos stay on the phone. AI requests go directly from the device to whichever provider you configure. There is no server in the middle, because there is no server at all.

---

## Project layout

```
app/src/main/
├── assets/
│   ├── engine_wrapper.py       helper prelude, compat layer, GLB export
│   ├── viewer.html             three.js viewport
│   └── examples/               six verified template scripts
└── java/com/example/
    ├── ai/                     providers, pipeline, prompts, knowledge
    ├── engine/                 native bridge, Kotlin preview engine, templates
    ├── neural/                 TripoSR, surface nets, GLB writer, device profile
    ├── ui/                     screens, view model, theme, viewer
    └── data/                   Room entities and DAO
```

---

## Roadmap

- [x] Headless Blender engine on device
- [x] Two-pass AI generation with repair loop
- [x] Knowledge system with real proportions
- [x] Procedural PBR textures, generated at runtime
- [x] On-device TripoSR image-to-3D
- [x] Undo/redo editor with syntax highlighting
- [ ] **Bring back the pattern corpus** — the nine verified subject examples are not yet reaching the model
- [ ] More generator families — characters, creatures, vehicles, buildings
- [ ] A desktop MCP bridge so Claude Desktop or Cursor can drive the same engine
- [ ] Direct model building in the app, beyond running scripts
- [ ] Animation timeline
- [ ] Roblox upload and MeshId copy, for when the studio side comes back

---

## Contributing

Issues and pull requests are welcome. If you are changing the AI pipeline, please read
[`CHANGES_AI_PIPELINE.md`](CHANGES_AI_PIPELINE.md) first — it documents why the pipeline is shaped the way it is, and several of those fixes look arbitrary until you know the failures behind them.

The three guides in `.claude/skills/` describe how generation is meant to work: architecture, prompt engineering, and spatial assembly patterns.

---

## License

**GPL-3.0** — because Blender is GPL and it is bundled here.

Built on the community [Android Blender port](https://github.com/simfeo/blender) by
**simfeo**, and on [Blender](https://www.blender.org) itself by the Blender Foundation and contributors.

---

**Real `bpy`. On a phone. For free.**