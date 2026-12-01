# The BPy connector

BPy Model Lab can act as a **Model Context Protocol server**. Any AI client that speaks
MCP — Claude Code, Claude on the web, DeepSeek Harness, Cursor, or your own — can then
ask the phone to build a model, and the phone answers with a real Blender 5.3 run and the
resulting GLB.

The phone is the tool. It is the only place where this app has something the desktop does
not: a full Blender, running locally, on hardware the user is holding.

---

## Turning it on

**Library → BPy connector**, or from the assistant sheet. The screen shows:

- **ADDRESS** — where the phone is listening, for example `http://192.168.1.7:8765/mcp`
- **TOKEN** — a bearer token every client must send. It is created on the phone, kept on
  the phone, and never leaves it.

Switch it on, copy the two values, and point a client at it. The **Test** button does a
real `initialize` round trip, so a green result means a client can actually reach it.

---

## Connecting a client

### Claude Code

```bash
claude mcp add bpy --transport http "http://192.168.1.7:8765/mcp" \
  --header "Authorization: Bearer YOUR_TOKEN"
```

### DeepSeek Harness

```json
{
  "mcpServers": {
    "bpy": {
      "type": "http",
      "url": "http://192.168.1.7:8765/mcp",
      "headers": { "Authorization": "Bearer YOUR_TOKEN" }
    }
  }
}
```

### Any other client

The endpoint is a plain JSON-RPC 2.0 POST to `/mcp` with the header
`Authorization: Bearer YOUR_TOKEN`. Both protocol generations are accepted: the 2025
revisions that use an `initialize` handshake and an `Mcp-Session-Id`, and the stateless
2026 revision that uses neither.

---

## The tools

| Tool | What it does |
|---|---|
| `bpy_helpers` | The whole helper library — every primitive, `sweep`, `loft`, `make_pbr` and the thirteen procedural PBR kinds — plus the geometry guide. **Call this first.** |
| `bpy_run_script` | Runs Blender Python on the phone. Takes a `script`, or a `scriptId` from the library. Returns vertex and face counts, the logs, and the model. |
| `bpy_generate` | Turns a plain-language description into a model using the AI provider configured in the app, then runs it. |
| `bpy_list_scripts` | The scripts saved on this phone. |
| `bpy_get_script` | The code of one saved script. |
| `bpy_save_script` | Saves a script into the phone's library. |
| `bpy_get_status` | Whether the engine is available, whether a run is in progress, what the last run produced. |
| `bpy_get_viewport` | A PNG of the app's 3D viewport, so an agent can **see** what it just built and correct it. Only works while the app is on screen. |

### Resources

| URI | What it is |
|---|---|
| `bpy://model.glb` | The last model, as a binary blob. |
| `bpy://helpers.md` | The helper reference, as Markdown. |

---

## How an agent should work

1. **Call `bpy_helpers` first.** The helper library is not generic Blender — `sweep`,
   `loft`, `section` and `make_pbr` exist and are much better than hand-rolling them.
   An agent that reads this writes a good script on the first attempt.
2. **Call `bpy_run_script`** with the script.
3. **Read `bpy://model.glb`** for the result.
4. **Call `bpy_get_viewport`** to look at it, then adjust and run again.

A run can take minutes on a heavy model — the engine's own limit is ten minutes. The
client should expect a slow `tools/call` and not time out on it.

---

## What it cannot do

- **The phone has to be reachable.** The address is a local network address, so the client
  must be on the same Wi-Fi. There is no relay yet, which is what stops Claude on a phone
  or a browser from reaching this one.
- **One run at a time.** The engine writes to one output directory, so a second caller is
  told the phone is busy rather than being queued.
- **A screenshot needs the app on screen.** The viewport only exists while the app is
  visible.
- **Cycles is not in this build.** EEVEE is used instead.

---

## Security

The bearer token is the whole of the protection. Anyone on the same network who has it
can run code on the phone. Make a new token from the connector screen whenever the old
one has been shared somewhere you did not intend.

---

## How it is built

- `McpServer` — a `ServerSocket` speaking HTTP and JSON-RPC 2.0. No web framework: MCP
  over HTTP is a JSON-RPC POST with a few headers, and the APK already ships three
  hundred megabytes of native libraries.
- `McpTools` — the catalogue and the handlers, calling the engine directly.
- `McpState` — the small bridge between the service and the UI: the script in the editor,
  the last result, the viewport.
- `McpService` — a foreground service, so the connector keeps answering while the phone
  is in a pocket.

The engine needs nothing from the interface, which is why a script can be run whether the
app is on screen or not.
