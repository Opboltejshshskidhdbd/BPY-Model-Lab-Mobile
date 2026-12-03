---
name: spatial-assembly-patterns
description: Use when parts of a model come out floating, disconnected, or poking through each other. Teaches how to connect primitives so a model reads as one object instead of a pile of pieces. Triggers: floating parts, disconnected, assembly, join, parts not touching, seams, gaps, overlapping joints, wrong rotation.
---

# BPy Model Lab — Spatial Assembly Patterns (The Secret to Connected Parts)

## The Core Problem
AI generates floating separate primitives. Real 3D models need **exact connections**.

---

## Pattern 1: SHARED PARAMETRIC PATH (Zero Gaps)

```python
# ONE function defines the path - ALL parts sample it
def spine_point(t):
    x = -5.2 + 10.4 * t
    y = 0.8 + math.sin(t * math.pi * 1.35)
    z = 0.65 + 0.18 * math.sin(t * math.pi * 2)
    return Vector((x, y, z))

# Vertebrae, ribs, neural spines ALL use spine_point()
for i in range(24):
    t = i / 23.0
    p = spine_point(t)
    cube("Vertebra", p, (0.35, 0.45, 0.35), BONE)
    if i % 2 == 0:
        beam("NeuralSpine", p, (p.x, p.y, p.z + 0.8), 0.15, BONE_DARK)
```

**Rule**: Never compute positions twice. One source of truth.

---

## Pattern 2: BEAM() FOR EXACT CONNECTIONS

```python
def beam(name, start, end, width, depth, material):
    delta = Vector(end) - Vector(start)
    obj = cube(name, (start+end)/2, (width, depth, delta.length), material)
    obj.rotation_quaternion = delta.to_track_quat("Z", "Y")
    return obj

# Wheel axle: chassis floor → wheel center
beam("Axle_FR", (0.6, 1.1, 0.45), (0.6, 1.1, 0.35), 0.08, 0.08, METAL)

# Wing: fuselage → wingtip
beam("Wing_L", fuselage_point(0.5), wing_tip_L, 0.2, 0.05, HULL)

# Rib: vertebra → tip
beam("Rib", spine_point(t), rib_tip, 0.18, 0.18, BONE)
```

**Rule**: Every touching part pair needs a beam between computed endpoints.

---

## Pattern 3: JOINT SPHERES AT ENDPOINTS

```python
# At EVERY beam endpoint where parts meet
uv_sphere("Hub_FR", (0.6, 1.1, 0.35), radius=0.1, mat=HUB_MAT)
uv_sphere("Elbow_L", elbow_pos, radius=0.1, mat=JOINT_MAT)
uv_sphere("Knee_R", knee_pos, radius=0.12, mat=JOINT_MAT)
uv_sphere("WingRoot_L", wing_root_pos, radius=0.15, mat=HULL)
```

**Rule**: Visual + structural connection. No gaps at joints.

---

## Pattern 4: CIRCULAR DISTRIBUTION (Radial Symmetry)

```python
# Wheels, roots, halo rings, turret positions
for i in range(8):
    angle = math.tau * i / 8
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    # All parts share SAME center (0,0) and radius
    beam(f"Root_{i}", (0,0,1.0), (x*1.8, y*1.8, 0.4), 0.75, 0.65, BARK)
```

**Rule**: Single center, single radius, math.tau * i / N

---

## Pattern 5: HELICAL PATH (Continuous Coils)

```python
def helix(t):
    angle = math.tau * turns * t
    r = radius
    x = math.cos(angle) * r
    y = math.sin(angle) * r
    z = height * t
    return Vector((x, y, z))

for i in range(50):
    t = i / 49.0
    p = helix(t)
    cube("Segment", p, (thickness, thickness, length), BODY_MAT)
```

**Rule**: Continuous parameter t → continuous geometry.

---

## Pattern 6: Z-STACKING (Vertical Assembly)

```python
# Ground at Z=0, each part sits on previous
# location.z = previous_top + half_current_depth

# Bottle: base(0.15) → body(0.95) → shoulder(1.90) → neck(2.50) → cap(2.87)
# Tower: base(3.0) → cone roof base at tower top (6.0) → peak at 9.0
```

**Rule**: Bottom of part at Z=0 or on previous part's top.

---

## Pattern 7: CONE TRANSITIONS (All Tapers)

```python
# radius1 = bottom (wider), radius2 = top (narrower)
cone(radius1=0.40, radius2=0.15, depth=0.6, location=(0,0,1.90))  # bottle shoulder
cone(radius1=3.0, radius2=0.2, depth=3.0, location=(0,0,7.5))      # tower roof
cone(radius1=0.5, radius2=0.0, depth=1.0, location=(0,0,2.0))      # tree canopy
```

**Rule**: NEVER use cylinder+cube for tapers. cone() is exact.

---

## Pattern 8: NESTED LOOPS (Complexity Multiplier)

```python
# Dragon: spine segments × left/right ribs
for i in range(24):           # spine segments
    p = spine_point(i/23)
    for side in (-1, 1):      # bilateral symmetry
        beam(f"Rib_{i}_{side}", p, rib_tip(side), 0.18, BONE)

# Spaceship: fuselage rings × panel segments
for ring_i in range(len(rings)-1):
    for seg_i in range(segments):
        # quad face between ring_i and ring_i+1
```

---

## Complete Vehicle Example (All Patterns)

```python
# 1. SHARED CHASSIS PATH
def chassis_point(t):
    return Vector((0, -1.2 + 2.4*t, 0.6 + 0.3*sin(t*pi)))

# 2. Z-STACKED CHASSIS
cube("Chassis", chassis_point(0.5), (1.2, 2.4, 0.3), CHASSIS_MAT)

# 3. BEAM PILLARS (chassis → cabin)
for sy in (-0.5, 0.5):
    beam("Pillar", chassis_point(0.1), cabin_corner(sy), 0.05, 0.05, PILLAR_MAT)

# 4. WHEELS: BEAM AXLE + JOINT SPHERE + WHEEL + RIM
for sx, sy in [(1,1), (-1,1), (1,-1), (-1,-1)]:
    y_pos = sy * 1.1
    beam(f"Axle_{sx}{sy}", (sx*0.6, y_pos, 0.45), (sx*0.6, y_pos, 0.35), 0.08, 0.08, METAL)
    uv_sphere(f"Hub_{sx}{sy}", (sx*0.6, y_pos, 0.35), 0.1, HUB_MAT)
    cylinder(f"Wheel_{sx}{sy}", (sx*0.6, y_pos, 0.35), 0.4, 0.25, TIRE_MAT)
    cylinder(f"Rim_{sx}{sy}", (sx*0.6, y_pos, 0.35), 0.25, 0.27, RIM_MAT)

# 5. HEADLIGHTS: BEAM MOUNT + JOINT SPHERE
for sx in (-1, 1):
    beam(f"HL_Mount_{sx}", (0, 1.3, 0.8), (sx*0.5, 1.3, 0.8), 0.06, 0.06, METAL)
    uv_sphere(f"Headlight_{sx}", (sx*0.5, 1.3, 0.8), 0.12, GLASS_MAT)
```

---

## Prompt Keywords That Trigger Patterns

| User says... | AI generates... |
|--------------|-----------------|
| "beam-connected wheels" | beam() axle + uv_sphere hub |
| "joint spheres at connections" | uv_sphere at all beam endpoints |
| "shared parametric spine" | spine_point(t) function + all parts sample it |
| "circular distribution 8 wheels" | for i in range(8): angle = tau*i/8 |
| "helical body 3 turns" | helix(t) with turns=3 |
| "Z-stacked sections" | location.z = prev_top + half_depth |
| "cone transitions" | cone(radius1, radius2) for all tapers |
| "nested loops for ribs" | for segment in spine: for side in (-1,1) |

---

## Validation Checklist (Run Before Execute)

- [ ] No floating parts — every touching pair has beam()
- [ ] All beam endpoints have uv_sphere joints
- [ ] Circular parts share center + radius
- [ ] Helical parts use single helix(t) function
- [ ] Tapers use cone(radius1, radius2) not cylinder+cube
- [ ] Z=0 is ground, parts stack upward
- [ ] One statement per line, all assignments have `=`
- [ ] Materials created before objects, assigned immediately