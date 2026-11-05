package com.example.ai

/**
 * BPY Engine Capability Reference — injected into every AI prompt.
 * Documents ALL primitives, math, loops, transforms, materials, helpers, and export options
 * supported by the in-app BpyEngine.kt (Preview) and the Native Blender 5.3 bundle.
 * AI must use these features instead of raw bpy.ops where possible.
 */
object BpyEngineRef {
    const val CONTENT = """
        ============================================================
        BPY MODEL LAB — ENGINE CAPABILITY REFERENCE (v5.3)
        ============================================================

        --- PRIMITIVES (all support location, scale, rotation) ---

        cube(size=1.0, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Standard Blender cube, centered at location, extends ±size/2 along X,Y,Z.

        cylinder(radius=1.0, depth=2.0, vertices=24, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Stood UP vertically along Z axis. Circular cross-section in XY plane.
        • Bottom cap at z = -depth/2, top at z = +depth/2.

        cone(radius1=1.0, radius2=0.0, depth=2.0, vertices=24, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Conical frustum along Z axis. radius1 = bottom radius (z=-depth/2), radius2 = top radius (z=+depth/2).
        • radius2=0 → sharp cone. radius2>0 → frustum (bottle necks, shoulders, tapered parts). ESSENTIAL.

        uv_sphere(radius=1.0, segments=24, ring_count=14, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Z is UP. North pole at z=+radius, south at z=-radius.

        ico_sphere(radius=1.0, subdivisions=1, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Icosphere for organic/rocky shapes.

        torus(major_radius=1.0, minor_radius=0.25, major_segments=28, minor_segments=14, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Lies in XY plane, ring thickness along Z.

        plane(size=4.0, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Lies flat on ground in XY plane at z=0.

        grid(x_subdivisions=10, y_subdivisions=10, size=4.0, location=(x,y,z), scale=(sx,sy,sz), rotation=(rx,ry,rz))
        • Subdivided plane for displacement.

        --- MATH CONSTANTS & FUNCTIONS (available in expressions) ---

        pi, math.pi = 3.14159...          tau, math.tau = 2*pi          e, math.e = 2.71828...
        sin(x), cos(x), tan(x)            radians(x), degrees(x)        sqrt(x), pow(x, y) or x**y
        abs(x), min(x,y), max(x,y)        clamp(x, lo, hi)              lerp(a, b, t)
        noise(x) → simplex noise [-1,1]   noise(x, y) → 2D noise        noise(x, y, z) → 3D noise
        random() → [0,1)                  random(-1, 1)                 random(a, b)

        All usable inside ANY numeric parameter: radius=sin(t)*2+1, location=(cos(a)*r, sin(a)*r, h)

        --- LOOP CONSTRUCTS (evaluated by engine, NOT Python runtime) ---

        for i in range(N):                              # i = 0..N-1
        for i in range(start, stop):                    # i = start..stop-1
        for i in range(start, stop, step):              # step can be negative
        for i, (a, b, c) in enumerate([(..), (..)]):   # multi-variable destructuring
        for (a, b) in [(..), (..)]:                    # direct tuple list iteration
        for item in [1, 2, 3]:                          # simple list iteration

        Inside loop body: any primitive, assignment, transform, material call.
        Engine evaluates loops at parse time → unrolls to explicit primitives.
        Max safe iterations: 80 (range), 60 (enumerate/list).

        --- VARIABLE ASSIGNMENTS (engine-evaluated) ---

        x = 2.5                    # scalar
        r, h = 1.0, 2.0            # tuple unpack
        location = (0, 0, 1.5)     # vector tuple
        angles = [0, pi/2, pi]     # list
        params = [(1.0, 2.0), (0.5, 1.5)]  # list of tuples for enumerate()

        Expressions in RHS support full math parser above.

        --- TRANSFORM SYSTEM (Blender Z-UP, Euler XYZ in radians) ---

        object.location = (x, y, z)              # absolute world position
        object.location.x = expr                 # single axis
        object.location.z = expr                 # Z is UP! Lowest Z = 0 = ground
        object.scale = (sx, sy, sz)              # non-uniform scale
        object.scale.z = expr                    # single axis
        object.rotation_euler = (rx, ry, rz)     # Euler XYZ in RADIANS
        object.rotation_euler[0] = radians(45)   # single axis by index

        Quaternion helper (engine adds):
        quaternion_from_vector((x, y, z), "Z", "Y")  # aligns object -Z to vector, +Y up
        Use for beam() orientation: obj.rotation_quaternion = quaternion_from_vector(delta, "Z", "Y")

        --- MATERIAL SYSTEM ---

        mat = bpy.data.materials.new("Name")
        mat.diffuse_color = (r, g, b, 1.0)        # sRGB 0..1
        # PBR extensions (native Blender only):
        # mat.use_nodes = True
        # p = mat.node_tree.nodes["Principled BSDF"]
        # p.inputs["Metallic"].default_value = 0.0..1.0
        # p.inputters["Roughness"].default_value = 0.0..1.0
        # p.inputs["Emission Color"].default_value = (r, g, b, 1.0)
        # p.inputs["Emission Strength"].default_value = 0.0..

        CRITICAL: Create material BEFORE object. Assign immediately after creation:
        obj = bpy.context.active_object
        obj.data.materials.append(mat)

        --- HELPER PATTERNS (reusable functions — define once, use everywhere) ---

        def beam(name, start, end, width, depth, material):
            # Creates oriented beam/cylinder from start to end along Z
            delta = Vector(end) - Vector(start)
            obj = cube(name, (start+end)/2, (width, depth, delta.length), material)
            obj.rotation_quaternion = delta.to_track_quat("Z", "Y")
            return obj

        def ico(name, loc, scale, material, subdivisions=1):
            # Icosphere with scale tuple
            bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=1, location=loc)
            obj = bpy.context.object
            obj.scale = scale
            obj.data.materials.append(material)
            return obj

        def ring(name, center, radius, material, segments=40, thickness=0.05):
            # Horizontal ring in XY plane at center.z
            for i in range(segments):
                a = tau * i / segments; b = tau * (i+1) / segments
                p1 = (cx+cos(a)*r, cy+sin(a)*r, cz); p2 = (cx+cos(b)*r, cy+sin(b)*r, cz)
                beam(name, p1, p2, thickness, thickness, material)

        def parametric_profile(rings, segments, material):
            # rings = [(height, radius, twist), ...]  twist in radians
            # Revolves profile around Z axis → watertight mesh
            verts, faces = [], []
            for h, r, t in rings:
                for i in range(segments):
                    angle = (i/segments)*tau + t
                    verts.append((r*cos(angle), r*sin(angle), h))
            for ri in range(len(rings)-1):
                for i in range(segments):
                    a = ri*segments + i
                    b = ri*segments + (i+1)%segments
                    faces.append([a, b, b+segments, a+segments])
            # caps
            faces.append(list(range(segments-1, -1, -1)))
            faces.append(list(range((len(rings)-1)*segments, len(rings)*segments)))
            mesh = bpy.data.meshes.new("Profile")
            mesh.from_pydata(verts, [], faces)
            obj = bpy.data.objects.new("Profile", mesh)
            obj.data.materials.append(material)
            bpy.context.scene.collection.objects.link(obj)
            return obj

        --- ROBLOX PREP OPTIONS (passed to engine, not in script) ---

        roblox_prep = {
            "enabled": true,
            "bake_colors": true,           # vertex colors → material bake
            "place_on_ground": true,       # shift so min Z = 0
            "max_triangles": 20000,        # decimate if over
            "target_size": 4.0             # uniform scale so max dimension = 4 studs (0.28m each)
        }

        --- HARD RULES (ALWAYS OBEY) ---

        1. Z is UP. Model stands on ground: lowest vertex Z = 0.
        2. Real-world metres. Max 200 lines, 20,000 triangles.
        3. Use cone(radius1, radius2) for ALL tapers (bottles, horns, spikes, shoulders).
        4. Use loops for repetitive geometry (ribs, scales, teeth, segments, particles).
        5. Use beam() for oriented edges (branches, bones, horns, spines).
        6. Use parametric_profile() for complex revolved shapes (vases, lanterns, horns).
        7. Materials first → assign after creation. Distinct colors per part.
        8. Native Blender only: no Cycles, no GPU, no compositor, no file I/O.
        9. Imports: bpy, bmesh, mathutils, math, random ONLY.
        10. End with print("Summary") line.

        ============================================================
    """.trimIndent()
}