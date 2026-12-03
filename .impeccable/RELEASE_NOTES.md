## BPy Model Lab 1.6.0

A phone running real headless Blender 5.3, with a skill library it reads on demand, a way
for a text-only caller to reason about a model without seeing it, and headless sculpting.

### A skill library the app and the connector both read

One hundred and forty Blender skills now ship in the app: sculpting, rigging, retopology
and UVs, PBR materials, geometry nodes, hard-surface, hair and clothing, environments,
texture baking, rendering, export, headless automation, and ninety-four genre and style
guides from anime to brutalism. One hundred and ten Python scripts come with them.

A skill is read only when the request is about it. The one-line list of every skill goes
into the system prompt; the body of a skill is fetched when it is needed. The same
library is used by the app's own AI assistant and by the connector, so the two are never
out of step — the connector's generate-from-prompt tool now goes through the app's own
pipeline, which plans, reads the skills, continues a cut-off answer and repairs a broken
one.

`bpy_list_skills` lists the library and `bpy_get_skill` reads one.

### A model a reader without eyes can judge

A picture tells a text-only reader very little about a three-dimensional form. These do
better, and they are computed from the real mesh inside Blender rather than from a
photograph of it:

- **`bpy_describe_scene` with `mode=scene`** — named objects with their size, place and
  material. The scene's structure, not a mesh dump.
- **`bpy_describe_scene` with `mode=voxels`** — the model as a stack of horizontal slices,
  like an MRI scan. The way to see a taper, a hole, or a hollow shell, which no list of
  objects can show.
- **`bpy_describe_scene` with `mode=obj`** — the raw mesh as quantised text, for a model of
  a few hundred vertices. It refuses anything larger and says why.
- **`bpy_analyze_model`** — size in metres, how many separate pieces the model is in, where
  it is solid from three views, and how deep each part reaches.
- **`bpy_analyze_model` with a reference photograph** — the model's silhouette against the
  photograph's, cell by cell: where the model is bigger, where it is smaller, and the
  percentage that overlaps. This is the reference-picture loop without a vision model.

### Headless sculpting

The engine has no screen, so there are no brush strokes to send. A sculpt brush in Blender
is a loop over the vertices inside a radius, moved along their normals by a falloff; that
arithmetic is what the helpers do, with Blender's own falloff.

`import_glb`, `voxel_remesh`, `sculpt_stroke` (DRAW, INFLATE, GRAB, FLATTEN, SMOOTH),
`smooth_mesh`, `sculpt_smooth`, `noise_displace`, and `sculpt_from_image`, which raises the
surface of an object using the brightness of an image as a height map — a photograph
becomes the sculpt, without a vision model.

A model from photo to 3D arrives as scattered parts; import plus `voxel_remesh` turns it
into one solid surface.

### Look at the model from any side

The viewport camera now has nine angles: iso, front, side, top, back, left, right, close
and bottom. `bpy_set_view` points it without taking a picture, and `bpy_get_viewport`
accepts an angle. `close` pulls the camera in so a face or a small detail is big enough to
read — a model photographed from far enough away to fit the whole thing loses every detail
on it.

### A guide for a caller with only an address and a token

The tool list says what each tool is for, but it does not say how the phone behaves.
`bpy_guide`, and the `bpy://guide.md` resource, are the map: how a job goes, what the
helpers are, how to see a model when you cannot see pictures, what the skills are for, and
what the phone will not do. The server's own instructions now point at it.

### Twenty tools

`bpy_helpers`, `bpy_run_script`, `bpy_generate`, `bpy_get_viewport`, `bpy_set_view`,
`bpy_analyze_model`, `bpy_describe_scene`, `bpy_import_glb`, `bpy_sculpt`,
`bpy_list_skills`, `bpy_get_skill`, `bpy_list_scripts`, `bpy_get_script`, `bpy_save_script`,
`bpy_get_status`, `bpy_diagnostics`, `bpy_repair_runtime`, `bpy_clear_cache`, `bpy_stop`,
`bpy_guide`.

`bpy_clear_cache` empties the model cache, and `bpy_stop` ends the engine process — a
script cannot be interrupted from inside it, so the process is the only way to cut a run
short.

### Fixed

- **Glass arrived as a sheet of white card.** The viewer was forcing every material to be
  opaque with full opacity. It no longer touches a material at all: the engine produces
  correct Principled BSDF materials, and the viewer's job is to display them, not to
  reinterpret them. The only adjustment left is a plane's side, and only for a plane.
- **`make_mat` gained transmission and IOR**, and there is a `make_glass` helper. Alpha
  fades a surface; transmission lets you see through it. A window is the second.
- **The export log now says whether a material is see-through**, and with what
  transmission and IOR, so a glass that arrived opaque can be told from one that did not.
- **The design plan no longer demands eight to twenty-four groups.** It asks for as many
  groups as the model needs. A mug is three.
- The connector can build a model while the app is in the background, given the overlay
  permission and unrestricted battery use. The screen still has to be on; that is a rule of
  the platform.
- A run is given ten minutes. The old memory-pressure stopping is gone.
