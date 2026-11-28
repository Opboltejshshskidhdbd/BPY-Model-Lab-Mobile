# v1.3.0 — The Atelier B

**Real Blender 5.3, running headless on your phone.**

This release is a pass over the whole app: a new mark, a motion language, and
the fixes for the editor, the export path, the heavy-model freeze, and the
auto-run trap.

---

## ✨ The Atelier B

The launcher icon and the app mark are new. A bold geometric **B**, extruded
toward the lower right: the front face is Blender Ember, the solid behind it is
Panel Charcoal, and a hairline separates them — the app's own depth language,
not a shadow. It stands on a tile of Obsidian Ground, because the top bar and
the extrusion are both Panel Charcoal, and without its own ground the depth
would not read.

The same drawing is the launcher icon at every density, the Android 13+ themed
icon, and the 28 dp mark in the top bar. The geometry is constructed rather than
taken from a font, and one script generates both the vector drawables and the
rasterised PNGs, so the two can never drift apart. The rasteriser supersamples
four times per pixel; a naive point-in-polygon test leaves every edge
stair-stepped, which is what makes a generated icon look cheap.

---

## 🎬 Motion

The app now has a motion language, and it has one rule: **motion says what the
machine just did.**

The run arriving is the only authored moment. When Blender finishes, a
hairline badge fades through into the top of the viewport with an exponential
ease-out, reporting exactly what came back — vertices, faces and elapsed time.

Everything else is quiet and fast: the divider grip grows while it is held, the
run notice slides down into the logs drawer, **Run** becomes **Cancel** and the
generate label becomes "Formulating…" in a fade-through, the newest line of the
machine's log fades in, the assistant's thinking panel expands open, and the
Photo to 3D plate fades up under a chosen photograph.

All of it uses Compose's standard animation APIs, which read the system
animation scale — so with **Remove animations** switched on, every one of them
becomes an instant cut without a line of extra code.

---

## 🐛 Fixed

### Heavy models froze the app

A ten-megabyte GLB became a fourteen-megabyte base64 string, built and copied
on the UI thread before it ever reached the renderer. The app stopped
responding, and the model looked as though it had failed to load. The engine
already writes `model.glb` to disk, so the app now points the viewer at that
file and the bytes never become a string. Export reads from the same file
instead of decoding it a second time.

### The editor could not be cleared

Selecting all and pressing delete did nothing. The editor held its selection
while a watcher rebuilt that value from the saved code on every keystroke, which
reset the selection and undid the delete. The editor now records what it
pushed, so only an external change — a template, an AI result, an undo — may
move the caret.

### The line numbers did not scroll

The numbers stopped at the height of the editor and never moved with the code,
and a script over 120 lines had no numbers past that point at all. The gutter
and the code now share one vertical scroll, and every line is numbered. The
code is given the width of its longest line so it never wraps and one logical
line stays one visual line — with the width correcting itself if a line still
wraps.

### Export failed every time

`Couldn't find meta-data for provider with authority…` — the manifest declared
`${applicationId}.fileprovider` and the code asked for
`${packageName}.filechosenProvider`. Fixed.

### The app re-ran a heavy script on every launch

Running the last script on every open was a trap: a heavy script would start
again every time, and the user had to fight the app to reach the Stop button.
The app remembers how long the last run took. A script that finished quickly
may re-run, because it is known to be quick. A slow one — or one that was
cancelled — waits in the editor for you to press Run.

The app also used to open on an empty viewport even though the model was still
on disk, which read as a failed load. The last successful model is restored now,
so the app opens looking complete.

### The crash report appeared on every launch

The Blender engine was reported as a crash every time, because the app kills it
after every run by design. A release build says nothing at all now; the report
is kept in a file for the developer.

### The divider fought the finger

The drag distance was applied to the starting weight on every frame instead of
accumulating, so the divider snapped about. It follows the hand now, and it is
measured against the body rather than against its own height.

### The two TripoSR models were the same download

The "compact" and "large" variants pointed at different repositories, but those
repositories hold byte-identical files — `triplane.onnx_data` at 3.349 GB in
both. The 1.6 GB figure came from a README that itself says the bundle is
about 3.4 GB. There is one model now, and it is labelled honestly.

---

## ✨ New

- **Open a script from your files.** The editor toolbar has an **Open**
  button, so a script no longer has to be pasted through a keyboard.
- **The API provider settings are their own screen.** Two stacked sheets with
  the keyboard open was a broken combination; it is a full-screen destination
  now.
- **Photo → 3D has its own place.** A photograph is a different task from
  browsing saved scripts, so it does not live inside a sheet. It opens on a
  large recessed plate holding the photograph, with a monospace caption rail
  beneath it recording the model, the quality and what the last run produced.

---

## 🛠 Changed

- **No timeout on a Blender run.** A user is entitled to a slow render. The
  Stop button really stops the machine, and the run reports how long it has
  been going.
- **The engine dies with the app,** so a run is never left orphaned.
- **The viewport draws on demand** instead of sixty times a second, and it is
  no longer rebuilt on every rotation.
- **Predictive Back** is enabled, the keyboard inset is handled on every
  surface that holds an input, and the viewport announces its model and its
  vertex and face counts to a screen reader.
- **The Roblox export settings are hidden.** The feature is complete and still
  in the code; it is simply not offered yet.

---

## 📋 Known and open

- The editor still lays a long script out as one paragraph. Pasting a very
  large file is slower than it should be.
- Landscape still uses the vertical split, which leaves each half short.
- The Photo → 3D model is the full fp32 export at about 3.35 GB. A half
  precision export would halve it.

---

**Thank you for using BPy Model Lab.** It is free, open source, and has no
server behind it — the only person it can cost anything to is you, through
your own AI provider.
