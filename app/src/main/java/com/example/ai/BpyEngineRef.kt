package com.example.ai

/**
 * Reference sent to the model with the script pass. It describes ONLY what really exists:
 * real Blender 5.3 Python plus the helper library that engine_wrapper.py pre-loads.
 */
object BpyEngineRef {
    val CONTENT = """
BLENDER 5.3 SCRIPT REFERENCE

Everything runs as ordinary Python in real Blender: loops, functions, lists, f-strings, math and random all work normally.

Helper signatures (already defined before your script starts; all return the created object unless noted):
  make_mat(name, (r,g,b), metallic=0.0, roughness=0.6, emission=None, emission_strength=2.0, alpha=1.0)
  make_pbr(name, kind, color, color2=None, metallic=0, roughness=0.5, rough_var=0.3, normal_strength=2.0, tiles=(1,1), seed=1, rotate=False)
     kinds: leather brushed hammered damascus scales wood stone weave carbon tread panels flake bumps
     Example: steel = make_pbr("Steel", "brushed", (0.85, 0.86, 0.9), metallic=1.0, roughness=0.3)
  catmull(points, samples=6) -> list of Vectors on a smooth path through the points
  sweep(name, path, radii, mat=None, segments=16, power=2.0, aspect=1.0, samples=6)
     tapering tube along a smooth path. radii: list of numbers or (rx, ry) pairs spread along the path
  section(center, width, height, axis="Y", power=2.0, segments=24) -> one closed ring (list of points); axis = travel direction
  loft(name, [ring, ring, ...], mat=None, caps=True, smooth=True) -> closed solid; every ring needs the same point count
  parametric_profile([(height, radius), ...], segments=24, mat=None)
  cube(name, loc, scale=(1,1,1), mat=None, bevel=0.0, rot=None)          unit cube scaled by scale
  cylinder(name, loc, radius=0.5, depth=1.0, vertices=24, mat=None, rot=None, scale=None)
  cone(name, loc, radius1=1.0, radius2=0.0, depth=1.0, vertices=24, mat=None, rot=None)   radius1 is the bottom
  uv_sphere(name, loc, radius=0.5, mat=None, scale=None, segments=24, rings=14)
  ico(name, loc, scale=(1,1,1), mat=None, subdivisions=1)
  torus(name, loc, major_radius=1.0, minor_radius=0.25, mat=None, rot=None)
  beam(name, start, end, width=0.1, depth=None, mat=None)               box from point to point
  limb(name, start, end, r1=0.1, r2=None, mat=None)                     tapered round bar from point to point
  ring(name, center, radius, mat=None, segments=40, thickness=0.05)     horizontal ring made of beams
  prism(name, outline, depth, mat=None, loc=(0,0,0), rot=None)           extruded 2D outline [(x,y),...] counter-clockwise
  subsurf(obj, levels=1)   bevel(obj, width=0.01, segments=2)   jitter(obj, amount=0.03, seed=1)
  mirror_x(obj, name=None, center_x=0.0) -> mirrored copy across the plane x = center_x
rot is an Euler tuple in radians. loc, start, end are (x, y, z). Cylinders and cones point along Z by default.

Patterns that keep parts connected:
  hip = Vector((0, 0, 0.95)); shoulder = Vector((0.2, 0, 1.45))        # named anchors, defined once
  arm = sweep("ArmR", [shoulder, shoulder + Vector((0.1, 0, -0.3)), hand], [0.07, 0.05, 0.035], skin)
  arm_left = mirror_x(arm, "ArmL")                                      # build one side, mirror the other
  rings = [section((0, y, 0.7), w, h, axis="Y", power=3) for y, w, h in stations]   # stations = list of (y, width, height)
  body = loft("Body", rings, paint); bevel(body, 0.01)

Custom geometry (only when the helpers are not enough):
  mesh = bpy.data.meshes.new("Name"); mesh.from_pydata(verts, [], faces); mesh.update()
  obj = bpy.data.objects.new("Name", mesh); bpy.context.scene.collection.objects.link(obj); mesh.materials.append(mat)

Material colours are read from the Principled BSDF, so always create materials with make_mat or make_pbr and pass them to the helpers.
""".trimIndent()
}
