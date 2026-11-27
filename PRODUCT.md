# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Anyone who has a model to make and is on a phone. There is no fixed niche: the same person may be building a Roblox prop, an art asset, a tool, or turning a photo into a model. What they share is the situation — a model-related job to do away from a desktop, where running desktop Blender is impractical.

The audience is open-ended by the owner's decision; do not narrow future work to a vertical.

## Product Purpose

BPy Model Lab is a Blender scripting workbench for Android. It runs real headless Blender 5.3 on the phone, so a written or AI-generated `bpy` script becomes an actual 3D model the user can inspect, adjust, and export — without a PC.

The longer goal is a feature-rich 3D app for mobile that carries Blender's capabilities across progressively: script execution today, with more of Blender's tools and direct in-app model building to follow.

Success means the user can start from a blank editor, a template, a prompt, or a photo, and finish holding a usable 3D model file on their phone.

## Positioning

Most mobile 3D apps are either a simplified modelling GUI or a cloud service that renders elsewhere. BPy Model Lab runs the actual engine locally — Blender 5.3 headless, in its own `:engine` process on the device, exporting GLB straight from the phone.

Three advantages a neighbouring product cannot copy:

- **Scripting, not GUI.** The product deliberately takes only Blender's scripting and export surface, never its desktop interface. That is what makes it viable on devices where Blender's own GUI renders incorrectly — the owner observed half-visible geometry and line-like glitches on a Mali GPU without adequate Vulkan.
- **No server, no hosting cost.** The engine runs on the user's phone and AI calls go straight to the provider, so the app can stay free indefinitely instead of metering generations.
- **Models stay editable.** The output is parametric Blender Python with a live editor, not a frozen mesh. Change a proportion, re-run, get a new model.

## Operating Context

- The user works on a phone, often away from a desktop.
- The Blender engine bundle is downloaded separately as a release asset; it is not inside the APK.
- Sessions are short: write or generate, run, look, adjust, export.
- A run spans two processes — the app, and Blender in `:engine`. Blender writes `result.json` last and the app polls for it; the engine process is killed after each run.
- Exports leave through the system share sheet. Scripts are kept in an in-app Room library.
- The app identifies which engine is live in its top bar (`REAL 5.3` or `PREVIEW`), so the user always knows what produced the model in front of them.

## Capabilities and Constraints

### Confirmed capabilities

- **Text-to-model via AI** — two-pass generation (design plan → script), streamed with live status, with automatic continuation when output is truncated, re-formatting when line breaks are lost, and an auto-repair loop that feeds Blender's own error output back to the model.
- **Seven AI provider paths** plus Auto-Detect: Gemini via Firebase, Gemini direct, OpenAI, Anthropic, FreeLLMAPI (self-hosted), custom OpenAI-compatible, and a fully offline template generator. Auto-Detect picks the first configured provider and falls back to Firebase Gemini.
- **Real Blender 5.3 execution** in a separate `:engine` process, with a desktop compatibility layer (Cycles → EEVEE, blend-relative paths redirected, viewport setup skipped), statement-level error isolation, and partial GLB export even when a script fails partway through.
- **A pure-Kotlin preview engine** for devices without the Blender bundle, and as a fallback when the native run fails.
- **A preloaded helper library** — `make_mat`, `make_pbr`, `cube`, `cylinder`, `cone`, `uv_sphere`, `ico`, `torus`, `beam`, `limb`, `ring`, `loft`, `section`, `sweep`, `prism`, `parametric_profile`, `catmull`, `mirror_x`, `subsurf`, `bevel`, `jitter` — so generated scripts stay short, consistent, and parametric rather than ad-hoc.
- **A knowledge system** that injects subject-specific proportions and build methods (humanoid, serpentine, hard-surface, nature, architecture), selected by keywords in the request, plus a core page on building non-box geometry.
- **Procedural PBR materials** — 13 kinds (leather, brushed, hammered, damascus, scales, wood, stone, weave, carbon, tread, panels, flake, bumps) whose colour, normal, and roughness maps are generated at runtime from fractal noise inside Blender's node tree. No texture assets are bundled.
- **On-device image-to-3D** via TripoSR ONNX graphs: a model manager that reads device RAM, storage, and ABI, rates each variant as good / possible / risky / won't run, recommends one, and runs a real CPU GFLOPS and memory-headroom benchmark before the user commits to a download.
- **A Three.js 3D viewport** with orbit controls, wireframe, auto-rotate, grid, camera presets, and a Roblox-scale reference figure.
- **Script library** (Room) with save, load, favourites, and vertex/face metadata.
- **Export** to GLB, OBJ, and the Python source itself, through the system share sheet.
- **A Roblox export preparation pipeline** — triangle budget, ground placement, target size, colour baking.

### Technical constraints

- **arm64 only.** The APK filters to `arm64-v8a`.
- **The Blender port is alpha.** It is the community `simfeo/blender` fork — Blender 5.3.0 Alpha, arm64 + Vulkan — not officially supported by Blender.org. Some things will break.
- **The engine bundle needs Vulkan.** Devices without adequate Vulkan fail to render the engine correctly. The app's own Three.js viewer uses WebGL and is unaffected.
- **Android 12+ and a Vulkan-capable GPU are required by the engine bundle**, while the app's own `minSdk` is 24. The real floor for native execution is far higher than the manifest suggests.
- **The app is GPL-bound.** Bundling Blender's Python requires a GPL-compatible licence and open-source distribution.
- **APK size is large** because of Blender's native libraries.
- **No server and no hosting cost.** AI bills land on the user's own provider key.
- **`multiprocessing` and Blender's network features (Online Essentials) do not work on Android**, so scripts must avoid them.
- **Cycles does not exist in this build**; scripts asking for it are silently mapped to EEVEE.

### Open product decisions

- The "Prepare for Roblox" panel is not wanted in the product right now. The owner's intent is to hide it rather than remove it, and to return to Roblox integration if the mood strikes.
- AI-generated script quality is not yet where the owner wants it; further work on the generation pipeline is planned.
- Direct in-app model building, beyond running scripts, is a stated goal and is not implemented.
- No monetisation model has been decided beyond "free".

## Brand Commitments

- Name: **BPy Model Lab**.
- Free and open source on GitHub, with no paid tier.
- The live engine is advertised honestly in the UI: a `REAL 5.3` badge when native Blender is present, `PREVIEW` otherwise.
- Image-to-3D is labelled `beta` wherever it is offered.
- No claim, badge, or marketing line may imply better output than the engine actually produced.

## Evidence on Hand

- `Example/` — six verified Blender scripts (Galaxy Axe, Godslayer Sword, Skeleton Dragon, Sky Serpent, Sky Temple, World Tree) that form the pattern corpus behind AI generation.
- `public/assets/aistudio/` — three screenshots of the working app, plus the original research plan (`BPy_Model_Lab_Mobile_App_Research___Plan_f4aedc73.md`), which records the owner's own testing of the Android Blender port, the Mali GPU rendering failure, the decision to ship only Blender's scripting surface, and the open-source/no-server commitment.
- `CHANGES_AI_PIPELINE.md` — the AI pipeline rewrite: root causes found, fixes applied, and an explicit list of what was *not* verified in that environment.
- `.claude/skills/` — three project-authored guides: AI generation architecture, prompt engineering, and spatial assembly patterns.
- `app/src/test/java/com/example/engine/BpyEngineTest.kt` — unit coverage for the preview engine.

**Not on hand, and must not be fabricated:** user counts, testimonials, downloads, install numbers, crash rates, timings on named handsets, any published review or press, and any claim that the Blender engine performs well on a specific device. The only performance evidence in the repository is the owner's own observation on an unnamed device.

## Product Principles

1. **The real engine is the product.** Native Blender 5.3 output is the promise; the preview engine is the fallback and must always be presented as such, never as equivalent.
2. **Scripts are the source of truth.** Models are generated from readable Python so they stay parametric, re-runnable, and editable. A frozen mesh is a lesser artifact.
3. **The phone is the only computer.** Every feature is judged against whether it works on a mid-range Android device, not against desktop Blender parity.
4. **Free means the user pays nothing and the owner hosts nothing.** No server, no metering. Quality comes from the local engine and the user's own AI provider.
5. **Add Blender's capabilities gradually and honestly.** Ship a tool only once it genuinely runs on a phone, and say plainly what is beta, approximate, or preview-quality.

## Accessibility & Inclusion

No product-specific accessibility standard has been set. Two structural facts for future work: the 3D viewport depends on WebGL and excludes devices without hardware-accelerated WebGL, and the preview engine exists precisely so that a device without the native Blender bundle is not locked out of the core workflow.
