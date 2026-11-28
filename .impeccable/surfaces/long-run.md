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
| The last script **auto-runs on every launch** | `BpyViewModel.init` calls `executeCurrentScript()` |
| A **ten-minute timeout** already exists | `NativeBlenderEngine`: `timeoutMs = 600_000L` |
| The engine is a **separate process** (`:engine`) | so the script never blocks the UI thread |
| The poll loop is on `Dispatchers.IO`, ticking every 500 ms | `NativeBlenderEngine` |
| **Stop is a real kill** | `Process.killProcess(pid)` — it works even on a tight Python loop |
| There is **no service** | so if the app dies mid-run, the engine process is orphaned and keeps burning CPU until its own timeout |
| The app holds **no record of how long the last run took** | so it cannot tell a light script from a heavy one |

**Why it feels frozen**
The UI thread is never blocked. What the user feels is **starvation**: Blender takes the
cores, the device heats and throttles, memory fills and the system starts killing
processes, and taps stop arriving. The user is not waiting on a lock — they are waiting on
a device that has nothing left to give.

**The constraint**
No timeout. A user is entitled to run a script for an hour. A timeout converts a
legitimate long run into a failure, and it is the reason the current ten-minute limit is
wrong: it is the one thing standing between a user and a slow render.

**Direction contract**

THESIS: A heavy script is not an error condition. It is a legitimate job that needs a
**room to run in** and a **guaranteed way out**. The app protects the device from the
script; it does not put a clock on the user's work.

OWN-WORLD: The Dark Atelier, unchanged. The machine reports honestly: how long it has
been working, how much memory it is using, and why it stopped. Nothing is hidden, nothing
is guessed, and the Stop button is never in doubt.

STORY: The user can leave the app, lock the phone, take a call. The run continues in a
foreground service with a notification that says what is happening and offers Stop. When
they come back, the model is there. If the script eats the device, the app stops the
machine and says so plainly — the run is cancelled by a memory ceiling, not by a clock.

FORM: A foreground service owns the run. The ViewModel observes it. The notification
carries the elapsed time, the engine's memory, and the Stop action.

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
3. **Pass the model as a file, not as a string.** This was the real freeze. A ten-megabyte
   GLB became a fourteen-megabyte base64 string, built and copied on the UI thread before
   it ever reached the renderer. The engine already writes `model.glb` to disk, so the app
   now points the viewer at that file and the bytes never become a string at all. Export
   reads from the same file instead of decoding again.
4. **No timeout.** A script that takes twenty minutes is a legitimate job, and the app's
   ten-minute limit is gone. What replaces it is the user's own control: a Stop button
   that really stops the machine. The app does not put a clock on the user's work.
5. **Report the truth.** The status line says how long the run has been going. The script
   is saved before the run starts, and it stays in the editor whatever happens.

**What this rejects**

- A timeout, or a longer timeout. A user is entitled to a slow render.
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
