---
name: BPy Model Lab
description: A dark atelier for real Blender scripting on Android.
surface: photo-to-3d
---

# Surface brief — Photo → 3D

**Scope and visitor mode**
One surface: turn a photograph into a 3D model, entirely on the phone.
Visitor mode: **Operate**. The visitor completes a task; the tool succeeds when a
model exists and can be exported.

**Audience, job, action, proof, constraints**
A mobile 3D maker who has a photo of a physical object — a prop they want as a
mesh — and no desktop. Job: get from a photo to a GLB.
Action: choose a photo, confirm the model and quality, generate, then export.
Proof: the mesh itself, plus the run facts that show the machine did the work.
Constraints: one TripoSR model runs locally — about 3.35 GB of fp32 ONNX,
downloaded once, with a fp16 export preferred automatically if the repository
ever gains one — the phone may not be able to run the big export, and the photo
never leaves the device.

**Chosen direction and memorable moment**
**The Darkroom.** The photograph is the subject: it occupies the largest plane
on the screen, treated as a plate in a darkroom. Everything else — model,
quality, run facts — is a caption rail beneath it. Choosing a photo replaces the
plate in place; it does not open a picker in a different place.
Memorable moment: the plate filling with the photo — the photograph fades up on
the arrival curve, a short rise under it — then the caption rail quietly
recording what the machine did with it.

**Direction contract**

THESIS: A photograph is the subject of this surface, not a file to be picked.
The arrangement refuses the generic "upload a file, wait for a spinner, see a
result" pipeline: the plate is always the largest thing, and the machine's work
is reported underneath it as a caption, not as a modal.

OWN-WORLD: The Dark Atelier, inherited unchanged — Obsidian Ground #100D0A,
Panel Charcoal #1D1813, Hairline Umber #4A3E32, Editor Ink #090807, Blender
Ember #F57921 as the only acting colour, Ink on Pigment #140C06 on every
saturated fill, Space Grotesk for the app's voice, Roboto Mono for anything a
machine produced. The plate is a hairline-bordered rectangle on Editor Ink, the
same recessed-well treatment the code editor gets. No shadows, no glows, no
rounded corners beyond 8dp.

STORY: The visitor understands that a photograph can become a model without
leaving the phone, sees exactly which model and quality will do the work, and
reads afterwards what the machine actually produced — triangle count, elapsed
time, which export ran.

FIRST VIEWPORT: The plate fills the upper two thirds, full width, its caption
rail directly beneath it with model, quality and fit on one line each, plus the
last development when there has been one. The plate's empty state says what it
is ("PLATE EMPTY") and gives the next action. The quality row offers Fast,
Balanced, High and Max, and marks the recommended one "Suggested for this
phone." in Signal Green. The primary action — "Choose a photo" before a photo
exists, "Generate model" after ("Download a model first" when nothing is
installed, "A photo is developing" while the machine works) — sits at the bottom
of the screen as a filled Ember button, in the thumb zone. The top bar carries a
back arrow, the title "PHOTO → 3D" with a BETA badge in the engine badge's own
language (Signal Cyan, 20% tint, 1dp border, 10sp bold mono), the line "Runs
entirely on this phone", and one action that opens the model manager.

FORM: Code-led. The inherited component vocabulary does the work: a bordered
recessed plate, a caption rail of mono readouts, a top bar, and one filled
button. No new form is invented for this surface.

FINISH: unreviewed and undocumented is unfinished; this build ends with the
finish review, the verdict, DESIGN.md, and every shipping raster carrying its
provenance

**Unresolved decisions**
- Whether the caption rail should expose the last run's GLB thumbnail.
- Whether a second photo can be kept alongside the first for comparison.
