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
extrusion sits in the lower right rather than pushing the letter off centre. On the adaptive canvas the mark is scaled to 74% of the centre 66dp safe
zone, so no launcher mask can clip it. The mark is
read at three sizes in the generator's preview: 44, 48 and 24 pixels. At 24 it is still
unmistakably a B.

FORM: Constructed geometry, not a font outline. The B is a stem 8 units wide and two
D-shaped bowls — flat tops and bottoms, semicircular right ends — the lower one slightly
larger than the upper (15 units against 14), with D-shaped counters (7.5 and 7) so the
wall is the same thickness all the way round. The letter is 33 units wide and 60 tall,
and the extrusion pushes the solid 6.5 units down and to the right. The silhouette is
traced as one loop, and the counters are cut even-odd, so they read as recesses into the
solid behind the letter rather than as holes through to the ground. Everything is
supplied as a picture at brand/icon-source.png and applied everywhere by
tools/apply_icon_image.py: the launcher at every density, the adaptive foreground and
monochrome layers, the 28dp in-app mark cropped to the artwork, and the notification's
silhouette. The rasteriser supersamples 4x4 per pixel; a naive
point-in-polygon test leaves every edge stair-stepped, which is what makes a generated
icon look cheap.

AS BUILT: The drawing is four layers and nothing else. The ground — a full-bleed square
on the legacy bitmaps, a disc on the round variant. The solid: the same silhouette pushed
back along the extrusion vector and filled Panel Charcoal. A Hairline Umber stroke around
that solid — 1.6 units at the 48px raster baseline, 1.3 on the adaptive foreground, 0.9
on the 28dp tile. And the Ember letter on top, drawn last so it occludes the solid. The
isometric cage and the floor grid that an earlier round sketched are still in the
generator's source, but nothing draws them: the mark ships without them. The adaptive
background is Obsidian Ground with a single hairline floor rule in Panel Raised, and the
in-app mark is a 28dp tile of Obsidian Ground with 6dp corners, the letter scaled to 70%
of the tile over the extrusion.

**What was tried and rejected**
- A hairline isometric cube around the letter: its lines crossed the letter and muddied it.
- An isometric ground grid below the letter: too busy, and its top rule cut through the
  letter's foot.
- A flat letter with no depth: legible, but it said nothing about a 3D app.
- Half-disc counters at the bowl centres: the earlier build drew them, and they read as a
  lopsided D rather than a B. The D-shaped counter with the matching D-shaped bowl is
  what makes the letter legible at twenty-eight pixels.

**Unresolved decisions**
- None open. The monochrome question is decided in code: the themed icon is the letter
  alone, one colour, its counters cut even-odd — a themed icon cannot carry a hairline
  beside a solid letter, so the letter stands by itself.
