---
name: BPy Model Lab
description: How a long or heavy Blender run is kept from trapping the user.
surface: long-run
---

# Long runs — the design problem

**The situation**
The user writes a script that is genuinely heavy. It takes twenty minutes, or it allocates
until the device is on its knees. The app must survive that, the user must always be able
to stop it, the script must never be lost, and the app must never open into another
unwanted hour of waiting.

**What the code actually does today**

| Fact | Where |
|---|---|
| The last script **auto-runs only when it is known to be quick** | `BpyViewModel.init`: `AUTO_RUN_SAFE_MS = 20_000L`, and a cancelled run never auto-runs |
| A **ten-minute ceiling** exists on the engine wait | `NativeBlenderEngine`: `timeoutMs = 600_000L`; the code's own comment says a user who needs longer should raise it |
| The engine is a **separate process** (`:engine`) | so the script never blocks the UI thread |
| The poll loop is on `Dispatchers.IO`, ticking every 500 ms | `NativeBlenderEngine` |
| **Stop is a real kill** | `Process.killProcess(pid)` — it works even on a tight Python loop |
| There is **no service** | so if the app dies mid-run, the engine process is orphaned and keeps burning CPU until its own timeout |
| The app **records how long the last run took, and whether it was cancelled** | `recordRunOutcome` → `last_run_ms`, `last_run_cancelled` |

**Why it feels frozen**
The UI thread is never blocked. What the user feels is **starvation**: Blender takes the
cores, the device heats and throttles, memory fills and the system starts killing
processes, and taps stop arriving. The user is not waiting on a lock — they are waiting on
a device that has nothing left to give.

**The constraint**
No clock on the user. The interface never puts a clock on the user's work: the status
line reports how long the run has been going, and Stop is always there. As built, the
engine wait itself is capped at ten minutes (`timeoutMs = 600_000L`) — a single constant,
not a policy spread through the UI, and the code's own comment says a user who needs
longer should raise it. When the ceiling is reached the run ends with "Blender execution
timed out after 600s" in the logs, the script still in the editor, and the last good
model still in the viewport.

**Direction contract**

THESIS: A heavy script is not an error condition. It is a legitimate job that needs a
**room to run in** and a **guaranteed way out**. The app protects the device from the
script; it does not put a clock on the user's work.

OWN-WORLD: The Dark Atelier, unchanged. The machine reports honestly: how long it has
been working, how much memory it is using, and why it stopped. Nothing is hidden, nothing
is guessed, and the Stop button is never in doubt.

STORY: The user can leave the app, lock the phone, take a call. When they come back, the
model is there — the viewport keeps the last successful result and the script is still in
the editor. If the script eats the device, the user stops the machine themselves: Stop
kills the engine process, whatever the script is doing.

FORM: The ViewModel's own job owns the run, on `Dispatchers.IO` in the engine, polled
every 500 ms. A second Run stops the first before it starts, so two engines never fight
over the same result files. The notification would come with the foreground service,
which is still deferred — see below.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review,
the verdict, DESIGN.md, and every shipping raster carrying its provenance

**The five layers (as actually built)**

1. **Break the auto-run trap.** The app remembers how long the last run took. A script
   that finished in under twenty seconds may re-run on launch, because it is known to be
   quick. A script that was slow, or that the user cancelled, is restored into the
   editor and waits for the user to press Run. The viewport still shows the last
   successful model, so the app opens looking complete rather than empty.
2. **Restore the last model on launch.** Without this the app opened on an empty viewport
   even though the model was still on disk, which read as "the model failed to load" and
   sent the user tapping Run over and over. The model is a file, so restoring it is cheap.
   The restore waits about 700 ms — long enough for the first frame to paint, short
   enough that the model arrives before the user has read the screen.
3. **Pass the model as a file, not as a string.** This was the real freeze. A ten-megabyte
   GLB became a fourteen-megabyte base64 string, built and copied on the UI thread before
   it ever reached the renderer. Every run now writes its own `model_<timestamp>.glb`
   into the cache (the newest three are kept) and the viewer reads it by file URL; the
   base64 survives only as a fallback for models written before the change. Export copies
   the file instead of decoding again.
4. **A ceiling, not a clock.** The engine wait is capped at ten minutes
   (`timeoutMs = 600_000L` in `NativeBlenderEngine`) — one constant, easy to raise, and
   the code says as much. The control the user actually has is a Stop button that really
   stops the machine, and a status line that reports the elapsed time every two seconds
   while the engine works.
5. **Report the truth.** The status line says how long the run has been going. The script
   is persisted shortly after every edit (a debounced 700 ms write), so a process kill
   cannot lose it, and it stays in the editor whatever happens.

**What this rejects**

- A run that cannot be stopped. Stop kills the engine process, whatever the script is
  doing, and a cancelled run is recorded so it never auto-runs on the next launch.
- Passing a heavy model to the viewer as a string. That is what made the app stop
  responding.
- A resource guard that kills the run for using memory. A user is entitled to a big
  model; the guard was reverted because it made a heavy script impossible.
- Hiding the engine's cost from the user.
- Letting the app die and leave the machine running.
- Losing the script, in any failure path.

**Deferred**

A foreground service with a notification would let the user lock the phone mid-run. It is
the next step, not this one.
