# BPy Model Lab v1.5.2

Real Blender 5.3 on a phone, and now the phone can be driven from a desktop AI client.

---

## The connector

BPy Model Lab can now act as a **Model Context Protocol server**. Any AI client that
speaks MCP — Claude Code, Claude on the web, DeepSeek Harness, Cursor — can ask the
phone to build a model, and the phone answers with a real Blender run and the resulting
GLB.

The phone is the tool. It is the only place where this app has something the desktop
does not: a full Blender, running locally, on hardware the user is holding.

### What it offers

| Tool | What it does |
|---|---|
| `bpy_helpers` | The whole helper library — every primitive, `sweep`, `loft`, `make_pbr` and the thirteen procedural PBR kinds — plus the geometry guide. **Call this first.** |
| `bpy_run_script` | Runs Blender Python on the phone. Returns vertex and face counts, the logs and the model. |
| `bpy_generate` | Turns a plain-language description into a model using the AI provider configured in the app, then runs it. |
| `bpy_list_scripts` | The scripts saved on this phone. |
| `bpy_get_script` | The code of one saved script. |
| `bpy_save_script` | Saves a script into the phone's library. |
| `bpy_get_status` | Whether the engine is available, whether a run is in progress, what the last run produced. |
| `bpy_diagnostics` | The engine's own state: runtime unpacked, native libraries on disk, last crash, process alive. |
| `bpy_repair_runtime` | Throws away the unpacked runtime so the next run unpacks it again — the fix for an interrupted first-run extraction. |
| `bpy_get_viewport` | A PNG of the 3D viewport, so an agent can **see** what it just built and correct it. |

Two resources as well: `bpy://model.glb` (the last model) and `bpy://helpers.md`.

### Connecting

The connector runs in a foreground service with a notification, so it keeps answering
while the phone is in a pocket.

```bash
claude mcp add bpy --transport http "http://bpy-model-lab.local:8765/mcp" \
  --header "Authorization: Bearer YOUR_TOKEN"
```

The phone publishes itself on the network under the name **bpy-model-lab**, so the
address in a client is written once and keeps working when the phone joins another
network. The raw address is shown next to it for the times the name is not available.

Both protocol generations are accepted: the 2026 revision, which is stateless, and the
2025 revisions, which use an `initialize` handshake and a session id.

---

## The mark

The launcher icon, the mark in the top bar and the notification icon are now one
supplied picture, applied everywhere by one script from the 2048-pixel master in
`brand/icon-source.png`. The adaptive background is a flat colour sampled from the
picture's own corners, so the mask edge is invisible, and the notification's icon is the
artwork's own silhouette because Android draws a notification icon as a shape.

---

## The editor

The gutter is now drawn from the text field's **own measured layout** — its line offsets
and its baselines — so the numbers line up with the code by construction and cannot
drift. It is drawn on a canvas rather than composed as a thousand text nodes, and the
syntax highlighter matches words in place instead of cutting a substring out of the
script for every identifier it meets.

In landscape the split runs sideways: the viewport on the left, the editor on the right.

---

## Fixed

- A model is now a file on disk rather than a base64 string handed to the JavaScript
  bridge, and each run writes its own file, so a second run is no longer mistaken for
  the first and the viewport keeps showing the old model.
- Rotating the phone no longer tears down the renderer and leaves the viewport blank.
- The app opens on the last successful model, restored shortly after the first frame
  rather than during launch.
- The restored model can be exported; it was the model on screen that could not be.
- Exporting something that is not there now says so instead of doing nothing.
- Native library extraction is restored, which the bundled Blender engine needs in order
  to start.
- The app reports its own version. It claimed to be 1.0 while the releases were tagged
  1.5.x.

## A run in the background

A script started from a desktop client while the phone lay on a table used to stop after a
second or two, with an error saying the engine had exited unexpectedly and nothing
written. The phone was killing it: the app was not exempt from battery optimisation, so
Android treated the engine's process as a background one and stopped it when the device
went idle.

The connector now says so plainly — the run fails with a sentence that names the cause
and the setting to change, the connector's own tab shows a warning with one tap that
opens the right screen, and the warning is checked again every time the tab comes back,
so it reappears if the setting is ever turned back. A wake lock and a foreground service
keep the run alive in the meantime.

## Known and open

- The connector is reachable from the local network. Reaching it from the internet needs
  a relay, which is the next piece of work.
- The highlighter and the gutter are fast now, but a very long script is still laid out
  in one piece rather than windowed.
- The viewer shows the exported GLB. It is not Blender's own viewport, so interactive
  sculpting is not something the app can offer — though the engine bundle contains a
  full Blender UI, and putting a button to it is the obvious next step.
