feat: the Atelier B, atelier motion, and the long-run fixes

Replace the launcher icon and app mark with an extruded geometric B built in
the Dark Atelier palette, add the motion language, and fix the editor, the
export path, the heavy-model freeze, and the auto-run trap.

A heavy model used to reach the viewer as a base64 string, built on the UI
thread, which stalled the app; the model now goes to the renderer as a file.
Select-all and delete work again, the line numbers scroll with the code, and
the app no longer re-runs a heavy script on every launch.

Full detail in the v1.3.0 release notes.
