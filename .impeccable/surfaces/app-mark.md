---
name: BPy Model Lab
description: The launcher mark and the app mark for BPy Model Lab.
surface: app-mark
---

# Brand mark — "The Atelier B"

**Scope and visitor mode**
One mark: the launcher icon and the app mark in the top bar. Visitor mode: **Experience**
— the mark is the artifact. It has to be recognisable in a launcher grid at 48 dp, and
honest at 28 dp inside the app.

**Audience, job, action, proof, constraints**
A user scanning a launcher grid for a 3D tool. Job: recognise this as the app that runs
real Blender on a phone. Proof: the mark itself. Constraints: 48 dp is the smallest
launcher size, the adaptive-icon safe zone is the centre 66 of 108 dp, Android 13+ renders
a monochrome variant, and the mark appears in the top bar at 28 dp.

**What the mark says**
The app is one idea: a script becomes an object. The mark is a **B** — the initial, cut
out of the world it works in. The letter is the tool; the depth behind it is the scene the
tool works in.

**Direction contract**

THESIS: A bold geometric B in solid Blender Ember, extruded toward the lower right. The
front face is the one acting colour; the solid behind it is Panel Charcoal; a Hairline
Umber separates them. Depth here is a lightness step, exactly as it is everywhere else in
the app — never a shadow, never a gradient. The mark stands on Obsidian Ground.

OWN-WORLD: The Dark Atelier, unchanged. Ground Obsidian Ground #100D0A. The letter is
Blender Ember #F57921, the only colour that acts. The extrusion is Panel Charcoal
#1D1813. The separation is Hairline Umber #4A3E32, one hairline. The counters are
negative space showing the charcoal solid behind, so they read as recesses rather than as
holes. No gradient, no glow, no shadow, no second hue.

STORY: The user recognises the B. The extrusion says it is a solid, and a solid in this
world is something made by hand. The counters say it was cut out of something.

FIRST VIEWPORT: The B occupies about 58% of the icon's height, raised slightly so the
extrusion sits in the lower right rather than pushing the letter off centre. The mark is
read at three sizes in the generator's preview: 44, 48 and 24 pixels. At 24 it is still
unmistakably a B.

FORM: Constructed geometry, not a font outline. The B is a stem and two semicircular
bowls of equal radius with a flat waist; the counters are half-discs at the same centres
and a smaller radius. Everything is generated from one Python source of truth that emits
both the VectorDrawable and the rasterised PNGs, so the adaptive icon and the legacy
bitmaps can never drift apart. The rasteriser supersamples 4x4 per pixel; a naive
point-in-polygon test leaves every edge stair-stepped, which is what makes a generated
icon look cheap.

**What was tried and rejected**
- A hairline isometric cube around the letter: its lines crossed the letter and muddied it.
- An isometric ground grid below the letter: too busy, and its top rule cut through the
  letter's foot.
- A flat letter with no depth: legible, but it said nothing about a 3D app.

**Unresolved decisions**
- Whether the monochrome variant should keep a hint of the extrusion. A themed icon is one
  colour, so the cage may become indistinguishable from the letter's edge.
