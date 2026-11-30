---
name: BPy Model Lab
description: The code editor — the script well, its gutter, and the toolbar above it.
surface: code-editor
---

# Surface brief — The code editor

**Scope and visitor mode**
One surface: the editor half of the main screen — the accessory toolbar, the line-number
gutter and the script well — in split view and in code-only view. Visitor mode:
**Operate**. The visitor is writing or repairing a script; the tool succeeds when a
keystroke lands where they think it will and nothing they typed is ever lost.

**Audience, job, action, proof, constraints**
A mobile maker writing Blender Python with two thumbs, often with one eye on the
viewport. Job: write, paste or repair a script of up to a few hundred lines. Action:
type, insert a helper from a chip, undo a bad generation, open a file from the phone.
Proof: the caret lands where they put it, the gutter numbers agree with the code, and
undo always gives their script back. Constraints: a six-inch screen, a soft keyboard
that takes a third of it, and scripts long enough that per-keystroke cost is the
difference between typing and waiting.

**Chosen direction and memorable moment**
**The recessed well.** The editor is the one surface that sits *below* the room: Editor
Ink, held a step under Obsidian Ground, so the code reads as a well cut into the
workbench rather than a panel on it. Memorable moment: typing stays instant on a
thousand-line script, and the gutter never disagrees with the code — the numbers are
aligned by construction, not by an estimate.

**Direction contract**

THESIS: The script is the material, so the surface that holds it gets the quietest
treatment in the app and the fastest behaviour. Every structural decision serves the two
things the user can feel: nothing they typed is lost, and nothing they typed is out of
step with its line number.

OWN-WORLD: The Dark Atelier, inherited unchanged — the Editor Ink #090807 well, Hairline
Umber #4A3E32 everywhere, Blender Ember #F57921 for keywords and the caret, Signal Cyan
#5CC8D6 for strings and chip labels, Signal Green #5FBE8E for numbers, Electric Indigo
#9A8ED6 for builtins, Graphite #9E9180 for comments, and Editor Gutter #8A7C6C for the
line numbers. Roboto Mono owns every glyph in the well, at 12sp on an 18sp line height.
No shadows, no glows, no new tones.

STORY: The visitor recognises a serious tool. Keywords are ember, strings cyan, numbers
green, builtins indigo, comments graphite *and italic* — the italic is the point, because
colour is never the only code. The toolbar teaches the app's own API first: HELPERS,
then RAW BPY, then PYTHON.

FIRST VIEWPORT: Undo and redo at the head of the accessory toolbar, then Open, then the
three chip groups; below them the well — a 38dp gutter of mono numbers, a 1dp divider,
and the code. In landscape the well takes the right half at full height instead of the
bottom half.

FORM: Code-led. The inherited vocabulary does the work — chips in the toolbar, a hairline
divider, the recessed well. The one thing built for this surface is the gutter, and it is
a single canvas, not a column of text nodes.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish
review, the verdict, DESIGN.md, and every shipping raster carrying its provenance

**What the code actually does today**

| Fact | Where |
|---|---|
| The gutter reads the **field's own measured layout** | `onTextLayout` fills an `EditorLayout` (the `TextLayoutResult` plus each line's offset); the canvas draws each number at that line's reported baseline |
| **One canvas, not a thousand text nodes** | the gutter is one `Canvas` 38dp wide; a thousand-line script used to compose a thousand text nodes on every keystroke |
| A wrapped line cannot desync the numbers | the logical line for each visual line is found by binary-searching the cached newline offsets (`logicalLineAt`) |
| The line width is **fixed from the longest line** and never self-corrects | `contentWidth = charWidth * longestLine + 24dp`, at least 280dp; the earlier self-correction resized the field, which broke the caret and the keyboard, and a wrapped line pushed the code ahead of the numbers |
| The field never scrolls inside itself | its height is the measured layout height, so gutter and code share one vertical scroll; long lines get a horizontal scroll of their own |
| The highlight is cached on the text alone | keying it on the selection too re-scanned and re-styled the whole script on every caret move |
| A `TextFieldValue` carries the caret | an external change (template, AI output, undo) puts the caret at the end; the user's own edits never move it |
| Typing coalesces into single undo steps | `EDIT_COALESCE_MS = 800` ms of consecutive insertions; a snippet insert or a full replacement is always its own step; `MAX_HISTORY = 200` |
| Undo and redo lead the toolbar | on a phone they are the difference between a typo and losing a 200-line script |
| The editor refuses absurd files, not big ones | a file above `MAX_SCRIPT_CHARS = 400_000` characters is declined with a sentence, not a freeze |

**Unresolved decisions**
- Whether the gutter should mark the caret's line, the way desktop editors do. Nothing
  in the code does it yet.
