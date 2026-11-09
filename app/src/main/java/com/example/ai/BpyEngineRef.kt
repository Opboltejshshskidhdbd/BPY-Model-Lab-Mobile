package com.example.ai

/**
 * Reference sent to the model with the script pass. It describes ONLY what really exists:
 * real Blender 5.3 Python plus the helper library that engine_wrapper.py pre-loads.
 * (The old version described an in-app interpreter with "engine-evaluated loops" that no longer
 * runs the scripts; that made models write code in a language Blender cannot execute.)
 */
object BpyEngineRef {
    val CONTENT = """
BLENDER 5.3 SCRIPT REFERENCE

Everything runs as ordinary Python in real Blender: loops, functions, lists, f-strings, math and random all work normally.

Helper signatures (already defined before your script starts):
  make_mat(name, (r,g,b), metallic=0.0, roughness=0.6, emission=None, emission_strength=2.0, alpha=1.0)
  cube(name, loc, scale=(1,1,1), mat=None, bevel=0.0, rot=None)          unit cube scaled by scale
  cylinder(name, loc, radius=0.5, depth=1.0, vertices=24, mat=None, rot=None, scale=None)
  cone(name, loc, radius1=1.0, radius2=0.0, depth=1.0, vertices=24, mat=None, rot=None)   radius1 is the bottom
  uv_sphere(name, loc, radius=0.5, mat=None, scale=None, segments=24, rings=14)
  ico(name, loc, scale=(1,1,1), mat=None, subdivisions=1)
  torus(name, loc, major_radius=1.0, minor_radius=0.25, mat=None, rot=None)
  beam(name, start, end, width=0.1, depth=None, mat=None)               box from point to point
  limb(name, start, end, r1=0.1, r2=None, mat=None)                     tapered round bar from point to point
  ring(name, center, radius, mat=None, segments=40, thickness=0.05)     horizontal ring made of beams
  parametric_profile(rings, segments=24, mat=None)                      rings = [(height, radius), ...] (a third value = twist is optional)
  section(center, width, height, axis="Y", power=2.0, segments=24)      closed loop of points; axis is the travel direction
  loft(name, sections, mat=None, caps=True, smooth=True)                closed solid through equal-length sections
  make_pbr(name, kind, color, color2=None, metallic=0, roughness=0.5, rough_var=0.3, normal_strength=2.0, tiles=(1,1), seed=1, rotate=False)
     generated colour + normal + roughness maps. kinds: leather brushed hammered damascus scales wood stone weave carbon tread panels flake bumps
     Example: steel = make_pbr("Steel", "brushed", (0.85, 0.86, 0.9), (0.4, 0.4, 0.45), metallic=1.0, roughness=0.3)
All helpers return the created object. rot is an Euler tuple in radians. loc, start, end are (x, y, z).

Generators (tested, return anchors dict):
  car(length=4.4, width=1.8, height=1.3, wheel_radius=0.34, style="sport"|"muscle"|"sedan"|"suv", body=paint_mat, glass=None, chrome=None, tire=None, name="Car", loc=(0,0,0),
      stripes=None|True|mat, spoiler=False, hood_scoop=False, flares=False, interior=True, spokes=5,
      splitter=False, diffuser=False, exhausts=2)
  sword(style="knight"|"katana"|"greatsword"|"scimitar", blade_length=None, blade_width=None, thickness=None, guard_width=None, grip_length=None, curve=None, blade=mat, guard=mat, grip=mat, fuller=mat, name="Sword", loc=(0,0,0), glow=(r,g,b)|None, gem=(r,g,b)|None, scabbard=None|True|mat)
  Example: info = car(style="muscle", body=make_mat("Paint", (0.7, 0.05, 0.05), metallic=0.6, roughness=0.2))
           x, y, z = info["at"](-1.0, 0.0, 0.35)      # rear centre, low: never guess which axis is the length
           cube("RearBadge", (x - 0.01, y, z), (0.02, 0.4, 0.06), info["chrome"])
           px, py, pz = sword_info["along"](0.5)         # middle of a sword

Patterns that keep parts connected:
  def spine_point(t): return Vector((x(t), y(t), z(t)))     # one path function shared by every attached part
  for i in range(N): a = tau * i / N; p = (cos(a) * r, sin(a) * r, z)   # radial symmetry
  for side in (-1, 1): ...                                              # mirrored parts
  limb("Forearm", elbow, wrist, 0.09, 0.06, SKIN); uv_sphere("Elbow", elbow, 0.1, SKIN)   # limb plus joint sphere

Loft example (car body travelling along Y, rounded-box cross-sections, nose and tail taper):
  stations = [(-2.1, 0.9, 0.35), (-1.4, 1.7, 0.55), (0.0, 1.8, 0.7), (1.2, 1.7, 0.6), (2.1, 1.0, 0.3)]   # (y, width, height)
  body = loft("Body", [section((0, y, 0.55), w, h, axis="Y", power=4, segments=20) for y, w, h in stations], PAINT)

Custom geometry (when the helpers are not enough):
  mesh = bpy.data.meshes.new("Name"); mesh.from_pydata(verts, [], faces); mesh.update()
  obj = bpy.data.objects.new("Name", mesh); bpy.context.scene.collection.objects.link(obj); mesh.materials.append(mat)

Material colours are read from the Principled BSDF, so always create materials with make_mat (or set Base Color on the node) and append them to the object's mesh.
""".trimIndent()
}
