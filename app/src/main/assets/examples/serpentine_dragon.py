"""A serpentine Chinese dragon, built with the BPy helper library.

Written through the MCP connector, against the helper reference it publishes.
The body runs along Y so that mirror_x can put a leg on each side.
"""

import bpy
from math import sin, pi, radians
from mathutils import Vector

# ---------------------------------------------------------------- materials
scale_mat = make_pbr(
    "dragon_scales", "scales",
    color=(0.040, 0.115, 0.050), color2=(0.215, 0.400, 0.105),
    roughness=0.40, rough_var=0.28, normal_strength=2.6,
    tiles=(7, 3), seed=7,
)
belly_mat = make_pbr(
    "dragon_belly", "leather",
    color=(0.320, 0.255, 0.140), color2=(0.520, 0.435, 0.255),
    roughness=0.60, rough_var=0.22, normal_strength=1.4,
    tiles=(5, 2), seed=11,
)
horn_mat = make_mat("dragon_horn", (0.135, 0.105, 0.070), roughness=0.32)
claw_mat = make_mat("dragon_claw", (0.055, 0.050, 0.045), roughness=0.25)
eye_mat = make_mat(
    "dragon_eye", (1.0, 0.52, 0.04),
    emission=(1.0, 0.42, 0.02), emission_strength=7.0,
)
beard_mat = make_mat("dragon_beard", (0.55, 0.16, 0.05), roughness=0.55)

# ---------------------------------------------------------------- the spine
L = 4.0                       # nose to tail-tip length
N = 13                        # a dozen points keeps the S readable
spine = []
for i in range(N):
    t = i / (N - 1.0)
    y = -L * 0.5 + L * t
    x = 0.33 * sin(t * pi * 2.0)          # one S across the body
    z = 0.34 + 0.075 * sin(t * pi * 3.0)  # a small rise and fall
    spine.append((x, y, z))

# Radius along the body: a point at the tail, the belly at its widest, a drawn-in
# neck, then the head widening again.
radii = [
    0.010, 0.042, 0.070, 0.084, 0.086, 0.072,
    0.054, 0.050, 0.056, 0.082,
]

body = sweep("dragon_body", spine, radii, mat=scale_mat,
             segments=20, power=2.0, samples=8, smooth=True)

# A paler underside, a flatter shape hugging the belly.
belly_spine = [(x, y, z - 0.045) for (x, y, z) in spine]
belly_radii = [0.055, 0.055, 0.058, 0.060, 0.060, 0.050, 0.036, 0.033, 0.036, 0.050]
sweep("dragon_belly", belly_spine, belly_radii, mat=belly_mat,
      segments=18, power=2.0, aspect=0.55, samples=8, smooth=True)

# ---------------------------------------------------------------- the head
head_base = Vector(spine[-1])
head_dir = (Vector(spine[-1]) - Vector(spine[-3])).normalized()

head = uv_sphere("dragon_head", head_base + head_dir * 0.04,
                 radius=0.095, mat=scale_mat,
                 scale=(0.95, 1.10, 0.80), segments=28, rings=16)

snout_end = head_base + head_dir * 0.40 + Vector((0, 0, -0.035))
sweep("dragon_snout",
      [head_base + head_dir * 0.06, head_base + head_dir * 0.22, snout_end],
      [0.072, 0.048, 0.022], mat=scale_mat,
      segments=16, power=2.0, samples=6, smooth=True)

# The lower jaw hangs under the snout.
jaw_end = head_base + head_dir * 0.34 + Vector((0, 0, -0.105))
sweep("dragon_jaw",
      [head_base + head_dir * 0.04 + Vector((0, 0, -0.045)),
       head_base + head_dir * 0.20 + Vector((0, 0, -0.085)),
       jaw_end],
      [0.058, 0.034, 0.012], mat=belly_mat,
      segments=14, power=2.0, samples=6, smooth=True)

# Horns: two swept branches sweeping back and up.
for side, tag in ((1, "R"), (-1, "L")):
    root = head_base + head_dir * 0.02 + Vector((side * 0.055, 0, 0.055))
    sweep("dragon_horn_%s" % tag,
          [root,
           root + Vector((side * 0.055, -0.10, 0.115)),
           root + Vector((side * 0.075, -0.24, 0.135)),
           root + Vector((side * 0.080, -0.34, 0.105))],
          [0.030, 0.022, 0.013, 0.004], mat=horn_mat,
          segments=12, power=2.0, samples=6, smooth=True)

# Eyes.
for side, tag in ((1, "R"), (-1, "L")):
    uv_sphere("dragon_eye_%s" % tag,
              head_base + head_dir * 0.13 + Vector((side * 0.062, 0, 0.030)),
              radius=0.026, mat=eye_mat, segments=16, rings=10)

# Whiskers: long, thin, curling forward from the snout.
for side, tag in ((1, "R"), (-1, "L")):
    root = snout_end + Vector((side * 0.030, 0, 0.010))
    sweep("dragon_whisker_%s" % tag,
          [root,
           root + Vector((side * 0.10, 0.16, 0.055)),
           root + Vector((side * 0.16, 0.36, 0.040)),
           root + Vector((side * 0.14, 0.52, -0.020))],
          [0.010, 0.007, 0.004, 0.002], mat=horn_mat,
          segments=8, power=2.0, samples=8, smooth=True)

# A beard of flat fins under the jaw.
for i in range(5):
    t = i / 4.0
    p = head_base + head_dir * (0.08 + 0.26 * t) + Vector((0, 0, -0.075 - 0.02 * t))
    fin = uv_sphere("dragon_beard_%d" % i, p, radius=0.030, mat=beard_mat,
                    scale=(1.5, 0.35, 1.9), segments=12, rings=8)
    fin.rotation_euler = (radians(12), 0, 0)

# ---------------------------------------------------------------- the legs
# Two pairs: one at about a quarter of the length, one at about three quarters.
# Each is built on the right and mirrored across X.
def leg_at(y, hip_z, tag):
    hip = Vector((0.055, y, hip_z))
    knee = Vector((0.135, y - 0.02, hip_z - 0.16))
    foot = Vector((0.165, y - 0.04, 0.030))

    thigh = sweep("dragon_thigh_%s" % tag, [hip, knee], [0.052, 0.038],
                  mat=scale_mat, segments=12, samples=4, smooth=True)
    shin = sweep("dragon_shin_%s" % tag, [knee, foot], [0.036, 0.024],
                 mat=scale_mat, segments=12, samples=4, smooth=True)
    sweep("dragon_foot_%s" % tag,
          [foot, foot + Vector((0.030, 0.075, -0.018))],
          [0.026, 0.014], mat=scale_mat, segments=10, samples=4, smooth=True)

    # Three claws at the toe.
    for c in range(3):
        spread = (c - 1) * 0.030
        toe = foot + Vector((0.030, 0.070, -0.016))
        cone("dragon_claw_%s_%d" % (tag, c),
             toe + Vector((spread * 0.4, 0.018, -0.006)),
             radius1=0.010, radius2=0.0, depth=0.052,
             mat=claw_mat, vertices=10,
             rot=(radians(78), 0, radians(spread * 5)))

    # Mirror the whole leg to the other side.
    mirror_x(thigh, "dragon_thigh_%s_mirror" % tag)
    mirror_x(shin, "dragon_shin_%s_mirror" % tag)


leg_at(-1.05, 0.30, "rear")
leg_at(0.88, 0.33, "fore")

# ---------------------------------------------------------------- the ridge
# Flat spines standing along the back, tallest over the shoulders.
dense = catmull(spine, 8)
for i in range(len(dense)):
    t = i / float(len(dense) - 1)
    if t < 0.20 or t > 0.88:
        continue
    p = Vector(dense[i])
    # Find the body's height here so the spine sits on the back, not in the air.
    height = 0.075 * (math.sin(t * pi * 3.0) * 0.5 + 0.5)
    peak = 0.13 * math.sin(min(1.0, max(0.0, (t - 0.20) / 0.68)) * pi)
    if peak < 0.012:
        continue
    cone("dragon_ridge_%d" % i,
         p + Vector((0, 0, 0.072 + peak * 0.5)),
         radius1=peak * 0.42, radius2=0.0, depth=peak,
         mat=horn_mat, vertices=8,
         rot=(radians(8), 0, 0))

# ---------------------------------------------------------------- the tail
# A whip at the end of the body, curling up.
tail_root = Vector(spine[0])
sweep("dragon_tail",
      [tail_root,
       tail_root + Vector((0, -0.22, 0.06)),
       tail_root + Vector((0.04, -0.44, 0.20)),
       tail_root + Vector((0.02, -0.60, 0.42)),
       tail_root + Vector((-0.04, -0.70, 0.66))],
      [0.042, 0.026, 0.015, 0.007, 0.001], mat=scale_mat,
      segments=12, power=2.0, samples=8, smooth=True)

print("dragon built")
