---
name: BPy Model Lab
description: A dark atelier for real Blender scripting on Android.
colors:
  blender-ember: "#F57921"
  blender-ember-deep: "#D6600B"
  blender-ember-light: "#FF9E59"
  ink-on-pigment: "#140C06"
  signal-cyan: "#5CC8D6"
  signal-cyan-deep: "#358C99"
  electric-indigo: "#9A8ED6"
  obsidian-ground: "#100D0A"
  panel-charcoal: "#1D1813"
  panel-raised: "#2E241B"
  hairline-umber: "#4A3E32"
  editor-ink: "#090807"
  editor-gutter: "#8A7C6C"
  bone: "#F6F1E9"
  ash: "#B3A695"
  graphite: "#9E9180"
  signal-green: "#5FBE8E"
  signal-amber: "#D9A13B"
  signal-red: "#E15B4E"
typography:
  display:
    fontFamily: "Space Grotesk"
    fontSize: "32sp"
    fontWeight: 700
    lineHeight: "38sp"
    letterSpacing: "-0.5sp"
  headline:
    fontFamily: "Space Grotesk"
    fontSize: "20sp"
    fontWeight: 600
    lineHeight: "26sp"
    letterSpacing: "0sp"
  title:
    fontFamily: "Space Grotesk"
    fontSize: "16sp"
    fontWeight: 500
    lineHeight: "22sp"
    letterSpacing: "0.15sp"
  body:
    fontFamily: "Roboto"
    fontSize: "15sp"
    fontWeight: 400
    lineHeight: "22sp"
    letterSpacing: "0.25sp"
  label:
    fontFamily: "Roboto Mono"
    fontSize: "11sp"
    fontWeight: 500
    lineHeight: "14sp"
    letterSpacing: "0.5sp"
rounded:
  badge: "4dp"
  chip: "6dp"
  surface: "8dp"
  card: "12dp"
spacing:
  hairline: "1dp"
  xs: "2dp"
  sm: "4dp"
  md: "6dp"
  lg: "8dp"
  xl: "12dp"
  xxl: "16dp"
  section: "24dp"
components:
  button-primary:
    backgroundColor: "{colors.blender-ember}"
    textColor: "{colors.ink-on-pigment}"
    rounded: "{rounded.surface}"
    padding: "0 24dp"
  button-tonal:
    backgroundColor: "{colors.panel-charcoal}"
    textColor: "{colors.bone}"
    rounded: "{rounded.surface}"
  button-outline:
    backgroundColor: "transparent"
    textColor: "{colors.bone}"
    rounded: "{rounded.surface}"
  chip-code:
    backgroundColor: "{colors.panel-raised}"
    textColor: "{colors.signal-cyan}"
    typography: "{typography.label}"
    rounded: "{rounded.chip}"
    padding: "4dp 8dp"
  card-panel:
    backgroundColor: "#120F0C"
    textColor: "{colors.bone}"
    rounded: "{rounded.card}"
    padding: "14dp"
  badge-engine:
    backgroundColor: "{colors.signal-cyan}"
    textColor: "{colors.signal-cyan}"
    typography: "{typography.label}"
    rounded: "{rounded.badge}"
    padding: "2dp 5dp"
  field-input:
    backgroundColor: "{colors.panel-charcoal}"
    textColor: "{colors.bone}"
    rounded: "{rounded.surface}"
  panel-sheet:
    backgroundColor: "{colors.panel-charcoal}"
    textColor: "{colors.bone}"
    rounded: "{rounded.surface}"
---

# Design System: BPy Model Lab

## Overview

**Creative North Star: "The Dark Atelier"**

A dark atelier is a room where something is made by hand, carefully, by someone who knows the material. BPy Model Lab is that room rendered at phone scale. The app is a workbench, not a showcase: the viewport and the script sit side by side and take all the light. Everything around them — the top bar, the bottom sheets, the log panel — recedes into a warm near-black so that the model and the code are the only two things you ever look at.

The room is warm. The ground is charcoal with brown and umber undertones — graphite, oiled wood, old steel — not a cold slate night. A cool slate-navy palette reads as generic and machine-generated, and this room is not generic: it is the one place on a phone where real Blender runs. The single cool note in the room is the signal cyan, which stays cool precisely because everything around it is warm, and which exists only to report machine state.

The aesthetic is professional and modern, never playful. There is no toy chrome and no bubbly shaping; buttons are flat and rectangular, surfaces are separated by a single hairline rather than a drop shadow, and type is either a geometric sans for the app's own voice or a monospace for anything a machine produced. Density is the point. This is a tool that has to fit a script, a live viewport, a log stream, and a control panel onto a six-inch screen, so it is built tight and it stays tight.

One idea does the heavy lifting across the whole interface: **pigment is stamped with ink, not light.** Every saturated fill in the app carries a near-black warm foreground rather than white, so a filled button reads as a pressed pigment chip in a workshop rather than a glowing web button. It is the visual signature of the atelier, and it happens to be the difference between a primary action that passes WCAG AA and one that fails it.

**Key Characteristics:**
- The viewport and the script are the only bright surfaces on screen.
- The room is warm; one cool note reports machine state.
- Depth is a hairline, never a shadow.
- Saturated fills carry ink, never white.
- Monospace marks anything the machine produced.
- Flat, dense, rectangular — a workbench, not a gallery.

## Colors

The palette is one warm accent in a warm charcoal room, with four muted signal hues reserved exclusively for machine state.

### Primary
- **Blender Ember** (#F57921): the single acting color. Primary buttons, the AI assistant action, the selected state of a control, and the active border of a card. It is the one hue that may fill a large surface, and it is canonical Blender orange — unchanged from the first build.
- **Blender Ember Deep** (#D6600B): the pressed and container variant of the primary.
- **Blender Ember Light** (#FF9E59): the light container variant, used sparingly.

### Ink
- **Ink on Pigment** (#140C06): the foreground for every saturated fill in the app. Near-black with a warm undertone, so a filled control reads as pigment stamped with ink. On Blender Ember it measures **7.04:1**; the white-on-ember pairing it replaced measured **2.75:1** and failed WCAG AA on the app's most-used control.

### Secondary
- **Signal Cyan** (#5CC8D6): functional only — code-snippet chip labels, the live-engine badge, the viewport status dot, stdout log lines. It is the one cool hue in the room and therefore the one that reads most clearly as instrumentation. It never fills a large surface and never acts as decoration.

### Tertiary
- **Electric Indigo** (#9A8ED6): bound as Material `tertiary` in the theme scheme but not yet placed on any component.

### Neutral
- **Obsidian Ground** (#100D0A): the app background, behind everything. Warm near-black with a brown undertone.
- **Panel Charcoal** (#1D1813): the Material surface — sheets, dialogs, the accessory toolbar, tonal buttons.
- **Panel Raised** (#2E241B): a step above the panel, used for selected controls and chip fills.
- **Hairline Umber** (#4A3E32): every 1dp border in the app.
- **Editor Ink** (#090807): the code surface, held a step *below* the app ground so the editor reads as a recessed well rather than a lit panel.
- **Editor Gutter** (#8A7C6C): line numbers in the code gutter.
- **Bone** (#F6F1E9): primary text and icon tints. Warm off-white, never cool.
- **Ash** (#B3A695): secondary text, explanations, viewport readouts.
- **Graphite** (#9E9180): muted text and faint labels.

### Semantic
- **Signal Green** (#5FBE8E): success — a clean run, a model that fits. A sage, not a video-game green.
- **Signal Amber** (#D9A13B): caution — a device that *might* run the model, a risky fit. Brass, not traffic-cone orange.
- **Signal Red** (#E15B4E): error, destructive actions, a device that won't run the model at all. Brick, not fire-engine red.

### Named Rules

**The One Actor Rule.** Blender Ember is the only color that acts. Per screen it appears on one primary action and one selected state, and nowhere else. Its scarcity is the point.

**The Ink-on-Pigment Rule.** Every saturated fill carries Ink on Pigment, never white. Ember, signal cyan deep, success green, signal amber, and signal red all take the same near-black foreground. One rule, every filled surface, and it is why the app's primary action is legible in daylight.

**The Hairline Rule.** Separation is a 1dp Hairline Umber, never a shadow and never a tonal overlay. If two surfaces must read as different, one is a step lighter.

**The Signal Rule.** Cyan, green, amber, and red are reserved for machine state — engine live or preview, device fit, error, success. They are never decorative and never fill a large surface.

**The Atelier Rule.** The ground is warm. No blue-family neutrals: no slate-navy, no cool grey, no midnight. If a new surface needs a colour, it takes its undertone from the ember and the umber, never from the cyan. The signal cyan is the only cool hue permitted, and only because it reports state.

## Typography

**Display Font:** Space Grotesk
**Body Font:** Roboto (the platform default)
**Label/Mono Font:** Roboto Mono

**Character:** A geometric sans with a slightly squared, technical bearing carries every structural element — the app name, sheet titles, section headings. Roboto Mono owns everything the machine wrote: code, logs, vertex counts, timings, status badges, chip labels. There is no third voice, and nothing sits between them.

The editor is the one place where type does structural work beyond hierarchy: Python is **coloured by token kind** — keywords in Blender Ember, strings in Signal Cyan, numbers in Signal Green, builtins in Electric Indigo, comments in Graphite and italic. Colour is never the only code: comments also carry an italic, so the structure survives for a reader who cannot separate the hues.

### Hierarchy
- **Display** (Bold, 32sp / 38sp, −0.5sp tracking): panel and sheet titles. Rare — one per surface.
- **Headline** (SemiBold, 20sp / 26sp): the app title in the top bar, major section headings.
- **Title** (Medium, 16sp / 22sp, +0.15sp tracking): sub-headings, list-item titles, card titles.
- **Body** (Regular, 15sp / 22sp, +0.25sp tracking): prose, descriptions, settings explanations. Keep measures under 75 characters.
- **Label** (Medium, 11sp / 14sp, +0.5sp tracking, monospace): logs, counts, status, chip labels. Inside the code editor and the log panel the same voice steps down to 12sp and 13sp for density.

### Named Rules

**The Machine's Voice Rule.** Anything that came out of a machine — code, logs, counts, statuses, timings, identifiers — is set in Roboto Mono. Anything the app says to a person is set in the sans.

**The One Scale Per Surface Rule.** A single surface does not mix the sans and the mono in the same text block. A heading is sans or mono, never a blend of the two in one line.

**The Token Colour Rule.** In the editor, each token kind gets one colour and keeps it. Colour is a second signal, never the only one: comments are italic as well as coloured.

## Layout

Single-screen, split-body, sheet-driven.

- A fixed top app bar carries the app mark, the app name, the engine badge, the current model's title, and four icon actions: view mode, AI assistant, templates and library, and export. The body below it splits between the 3D viewport and the code editor, and the view-mode toggle cycles the same split through its two collapsed states.
- **The app mark is "The Atelier B":** a bold geometric B, extruded toward the lower right. The letter is constructed from primitives, not taken from a font: a stem 8 units wide and two D-shaped bowls — flat tops and bottoms, semicircular right ends — the lower one slightly larger than the upper (15 units against 14), with D-shaped counters (7.5 and 7) so the wall is the same thickness all the way round. The letter is 33 units wide and 60 tall, and the extrusion pushes the solid 6.5 units down and to the right. The front face is Blender Ember, the solid behind it is Panel Charcoal, and a Hairline Umber line separates them — the app's own depth language, not a shadow; the counters are cut even-odd, so they look into the charcoal solid behind the letter rather than through it. The mark stands on a tile of Obsidian Ground, because the top bar is Panel Charcoal and the extrusion is Panel Charcoal too, and the depth would not read without it. The same drawing is the launcher icon at every density, the Android 13+ themed icon (the letter alone, in one colour), and the 28dp mark in the bar, and one script (`tools/generate_launcher_icons.py`) generates both the vector drawables and the rasterised PNGs so the two can never drift apart.
- **A model is a file, not a string.** Every run writes its own `model_<timestamp>.glb` into the cache (the newest three are kept) and the viewer reads it by file URL; the base64 survives only as a fallback for a model written before the change, and export copies the file rather than decoding it again. Nothing hands a multi-megabyte model to the JavaScript bridge as base64 — doing that stalled the app on the UI thread while a heavy model made its way to the renderer, and the model appeared not to load at all. The WebView lives in a holder owned by the ViewModel, so a rotation keeps the renderer and the model instead of re-parsing them, and the app opens on the last successful model, restored shortly after the first frame rather than during launch.
- **A long run is the user's work, not an error.** The interface never puts a clock on the user: the status line reports how long the run has been going, Stop really stops the machine, and every edit is persisted shortly after it is typed, so a process kill cannot lose the script. The engine wait itself is capped at ten minutes — a single constant (`timeoutMs = 600_000L`), which the code's own comment says a user who needs longer should raise, rather than a policy spread through the UI. The app opens on the last successful model rather than an empty viewport, so it never looks as though the model failed to load.
- **A crash is the developer's problem, not the user's.** The crash report is silent in release builds and kept in a file (`last_crash.txt`) for the developer to pull; only a debug build surfaces it, by copying it to the clipboard.
- Everything else — the AI assistant, templates and library, the logs drawer, the export dialog, the model manager — arrives as a bottom sheet. Sheets are used over dialogs whenever a surface has more than one field or a list. Two surfaces are destinations instead of sheets: the Photo → 3D surface and the AI provider settings are full-screen, each with its own Back handling, because a sheet under the keyboard — and worse, two stacked sheets — breaks on a phone.
- **The Roblox export settings are hidden, not removed.** The pipeline is complete and still in the code — the sheet, the engine options, the Luau snippet — but the library sheet no longer offers the entry: the studio side of the project is not ready, and the setting confused people who never use it. Turning it back on is restoring one commented-out button.
- **Spacing rhythm:** 8dp is the base unit (the most-used value in the codebase by a wide margin). 4dp and 12dp are its half-steps for padding inside a component; 2dp and 6dp are for tight optical adjustments; 1dp is reserved exclusively for hairlines. 16dp separates major blocks, 24dp separates sections.
- **Touch targets hold the 48dp Material minimum.** The viewport overlay's controls are 48dp buttons with 18dp glyphs and a text label under each, so the control is legible without guessing what the glyph means. The density lives in the labels and the glyphs, not in smaller targets.
- **The code editor** is a 38dp line-number gutter drawn on a single canvas, a 1dp divider, and a monospace body at 12sp on Editor Ink. The gutter reads the text field's own measured layout — line offsets and baselines — so the numbers are aligned by construction and can never drift; the line width is fixed from the longest line and never self-corrects, because that correction resized the field and broke the caret and the keyboard. Undo and redo lead the accessory toolbar, because on a phone they are the difference between a typo and losing a 200-line script.
- **Landscape is a different shape, not a shorter one.** The split runs sideways — viewport left, editor right — chosen from the window's own orientation, so a tablet in split-screen gets it too. The divider's grip turns ember and grows while it is held, in both orientations.
- **The viewport** fills its half completely. Inside it, the viewer's own readout badge floats at the bottom-left in its self-contained HUD, and the app's controls overlay — the arrival badge, the camera presets, the toggles — sits at the top-right.
- **The Photo → 3D surface** is a full-screen destination, not a tab: picking a photograph and reading the machine's output is a different task from browsing saved scripts. It opens on a large recessed **plate** holding the photograph, with a monospace **caption rail** beneath it recording the model, the quality, the device fit, and what the last run produced. Choosing a photograph replaces the plate in place.
- **Insets are consumed, never guessed.** Status bar, navigation bar, display cutout, and the keyboard all push content: every surface that holds an input takes `imePadding()`, so the keyboard never sits on the field being typed into.

### Motion

Motion in this app has one job: to say what the machine just did. There is no choreography for its own sake — a workbench should feel immediate, and a user waiting for Blender to finish a model should never be made to wait through an animation first.

- **One authored moment.** The run arriving is the only sequence with a voice. Every other animation is a fast acknowledgment of an action the user just took.
- **Transform and opacity only.** The room is flat: no shadows, no glows, no blur. A motion effect that would need a shadow to read does not belong here.
- **Exit faster than entrance.** A dismissal that lingers reads as lag.
- **The timing set** lives in one place, `AtelierMotion` in `ui/theme/Motion.kt`: an exponential ease-out (cubic-bezier 0.16, 1, 0.3, 1) for the arrival, Material's standard curve for routine changes, and four durations — 400ms for the arrival, 200ms for feedback, 150ms for exits, 120ms for anything under the finger.
- **Reduce Motion is honoured for free.** Every animation uses Compose's standard animation APIs, which read the system animation scale. With "Remove animations" on, all of it becomes an instant cut without a single extra line of code.
- **The arrival.** When a run finishes, a hairline-bordered badge fades through into the top of the viewport overlay with a short rise, reporting what came back: vertices, faces, and elapsed time. A success is marked in Signal Cyan, a failure in Warning Amber — the two colours the Signal Rule already reserves for machine state.
- **What else moves, and why:** the divider grip grows a little while it is held; the run notice slides down into the logs drawer; Run becomes Cancel and the Generate label becomes "Formulating 3D Geometry..." in a fade-through; the newest line of the machine's log fades in; the assistant's thinking panel expands open; the Photo to 3D plate fades up under a chosen photograph. All of them acknowledge something that just happened, and none of them is on a static surface.

## Elevation & Depth

This system has **no shadows**. There is not a single `shadow()` call and not a single `tonalElevation` assignment in the codebase. Material's elevation model is deliberately bypassed.

Depth is conveyed by exactly two things: a **1dp border** in Hairline Umber, and a **step up in surface lightness** (Obsidian Ground → Panel Charcoal → Panel Raised). The app is flat because the viewport needs the contrast — not the chrome. The editor goes the other way: Editor Ink sits *below* the ground, so the code area reads as a recess.

### Named Rules

**The Flat-By-Default Rule.** Nothing casts a shadow and nothing glows. If a surface must lift, it lifts by hairline and by lightness, or not at all.

**The Three-Step Rule.** There are three surface tones and no more — ground, panel, raised — plus the recessed editor ink. A fourth tone is a bug, not a feature.

## Shapes

Rectangular with gentle softening. Never pills, never circles, never fully square.

- **4dp** — the engine badge; a small, almost-square label.
- **6dp** — code-snippet chips and the 28dp app mark.
- **8dp** — the default for buttons, fields, sheets, the code surface, and the log panel. Most of the app.
- **12dp** — cards and grouped panels.
- The only circle in the system is the 6px status dot in the viewport HUD.
- **Borders are 1dp everywhere.** No stroke is thicker than a hairline.

## Components

### Buttons
Flat and definite.

- **Shape:** 8dp radius.
- **Primary:** Blender Ember fill, **Ink on Pigment** label, 24dp horizontal padding.
- **Tonal:** Panel Charcoal fill, Bone label — used for secondary actions inside sheets.
- **Outline:** transparent fill, 1dp Hairline Umber border; the AI panel's outline action uses a 1dp Blender Ember border instead, which is how a secondary action is marked as belonging to the app's primary color.
- **Pressed:** a shift to Panel Raised rather than a ripple. A ripple fights the flat surfaces and the dark ground.
- **Icon buttons:** 48dp square — Material's own minimum, which the viewport overlay meets with an 18dp glyph and a text label under it. In the top bar the tints are Bone except two: the AI assistant is Blender Ember, and the view-mode toggle is Signal Cyan.

### Chips
The code accessory toolbar is a horizontal scroller of snippet chips, grouped into three labelled runs.

- **Style:** Panel Raised fill, 1dp Hairline Umber border, 6dp radius, 4dp vertical and 8dp horizontal padding.
- **Label:** Signal Cyan, 11sp, Roboto Mono, Medium.
- **State:** static. A tap inserts the snippet at the cursor in the editor below, as one undoable step.
- **Groups, in order:** **HELPERS** — the preloaded library the engine actually exposes (`cube`, `cylinder`, `cone`, `uv_sphere`, `torus`, `beam`, `limb`, `loft`, `sweep`, `prism`, `ring`, `parametric_profile`, `make_mat`, `make_pbr`, `mirror_x`). **RAW BPY** — the operator calls, for when a helper does not reach. **PYTHON** — syntax fragments like `for i in range`, `if / else`, `def`.
- The helper group comes first deliberately: the toolbar should teach the API the app recommends, not the API it replaced.

### Cards / Containers
- **Corner Style:** 12dp.
- **Background:** #120F0C, a dedicated panel tone reserved for the model manager's grouped content.
- **Shadow Strategy:** none.
- **Border:** 1dp Hairline Umber; an active or selected card takes a 1dp Blender Ember border instead, which is how the panel marks the model currently in use.
- **Internal Padding:** 14dp.

### Inputs / Fields
- **Style:** a 1dp Hairline Umber stroke on Panel Charcoal, 8dp radius.
- **Focus:** the stroke takes Blender Ember. No glow, no halo.
- **Error / Disabled:** a Signal Red stroke for invalid input; disabled fields drop to Graphite on Panel Charcoal.

### Navigation
A single TopAppBar, and nothing else. It carries the 28dp Atelier B on its Obsidian Ground tile, the app name, the engine badge, the current model's title in Ash, and four icon actions: view mode, AI assistant, templates and library, and export. The Photo → 3D surface and the AI provider settings are full-screen destinations reached from the library sheet and the assistant respectively; everything else is a bottom sheet. The top bar's action tints are Bone except the AI assistant, which is Blender Ember — the accent marks the one primary action — and the view-mode toggle, which is Signal Cyan.

### Toggles
The viewport overlay's five controls share one rule.

- **On:** a Blender Ember fill with an Ink on Pigment glyph.
- **Off:** a flat Panel Charcoal fill with a Bone glyph.
- The rule matches the camera-preset row directly above it, the active library card, the template tab, and the AI panel's high-thinking chip: **ember means active, everywhere.**
- The Logs button is an action rather than a toggle, so it never takes the ember fill.

### Engine Badge
*Signature component.* A 4dp rounded Surface with a 20%-alpha tint of the state color, a 1dp border in that same color, and a 10sp Bold Roboto Mono label. It reads **REAL 5.3** in Signal Cyan when the native Blender engine is present and **PREVIEW** in Blender Ember when the Kotlin preview engine is running. It is the only element that states system truth, and it states it without a tooltip or a trip to a settings screen.

### Viewport HUD
*Signature component.* The 3D viewport is a WebView running Three.js, and its overlay continues the app's language rather than starting a new one: a 6px-radius badge over rgba(29, 24, 19, 0.85) with an 8px backdrop blur, a 1px rgba(92, 200, 214, 0.25) border, a Signal Cyan status dot, and 11px Ash text for the readouts, floating at the bottom-left. A second badge appears only when dimensions are known, reporting the model's size in metres. The renderer uses ACES filmic tone mapping at 1.1 exposure, lit by a warm key and a warm-neutral fill, over an Editor Ink background, and draws only when something changes rather than on a clock. The Roblox reference figure is scaled to a 0.28m stud and carries Signal Cyan. Above the WebView, the app's own controls overlay — the arrival badge, the camera-preset row, the toggle row — occupies the top-right corner and speaks the same language.

## Do's and Don'ts

Concrete guardrails grounded in the implemented system and the owner's confirmed direction.

### Do:
- **Do** use Blender Ember for exactly one primary action per screen, plus the selected state of whichever control is active.
- **Do** put Ink on Pigment on every saturated fill. If you add a coloured button, it inherits the same near-black foreground.
- **Do** separate surfaces with a 1dp Hairline Umber and a lightness step, never with a shadow.
- **Do** set anything the machine produced — code, logs, counts, timings, statuses — in Roboto Mono.
- **Do** hold the 8dp rhythm, using 4dp and 12dp as its half-steps inside a component.
- **Do** keep the engine badge on screen whenever a model is visible. Honest state is part of the brand.
- **Do** give a new neutral an undertone from the ember or the umber. Warm, always.
- **Do** keep emoji out of the chrome and in the AI status log, where the markers (📋 plan, 🧱 script, ✂️ cut-off, ✅ clean, ⚠️ warning) are a deliberate exception that aids scanning a long stream.

### Don't:
- **Don't** introduce blue-family neutrals. Slate-navy grounds and cool greys read as generic and machine-generated; the room is warm, and it stays warm.
- **Don't** put white on a saturated fill. Ink on Pigment is the foreground for every one of them, and it is also the accessibility floor.
- **Don't** use cyan, green, amber, or red as decoration. They are machine-state signals, and their value comes from being scarce.
- **Don't** add shadows, glows, elevation overlays, or a fourth surface tone.
- **Don't** round controls into pills or circles, and don't introduce a second accent hue.
- **Don't** use playful type, oversized radii, or bubble-like surfaces. This is a professional tool.
- **Don't** add a second floating action button. The Run action is the app's one FAB and it lives in the thumb zone while the viewport fills the screen; everything else is a top-bar icon or a filled button in the sheet that owns it.
