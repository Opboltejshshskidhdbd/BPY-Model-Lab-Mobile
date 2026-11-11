package com.example.ai

/**
 * Reference knowledge sent to the model with every request: one core page about building non-box geometry,
 * plus up to two pages picked by keywords in the request. The numbers in the humanoid and serpentine pages were
 * measured from sculpted reference meshes supplied by the project owner (approximate).
 */
object BpyKnowledge {

    private class Page(val keywords: Regex, val text: String)

    private val CORE = """
BUILDING GOOD GEOMETRY (applies to every subject)
1. Block out first. Choose the overall size, then define 5 to 12 named anchor points as Vector variables (hip, shoulder, hand, nose, wheel centre...). Build every part from those anchors so parts meet. Never place parts by guesswork.
2. Pick the right tool for each form, not boxes: limbs, necks, tails, horns, branches, hoses, pipes = sweep(path, radii) with tapering radii; torsos, hulls, fuselages, helmets, bodies = loft of section() rings that change size along the length; vases, columns, domes, bottles = parametric_profile; muscles, heads, joints, fruit, stones = uv_sphere with a non-uniform scale; plates, wings, fins, blades, signs = prism(outline); use a box only where the real object is a box (crates, slabs, screens, buildings).
3. Smooth organic forms: build a coarse version and call subsurf(obj, 1). Soften hard edges with bevel(obj, width). Never go above level 2.
4. Symmetry: build one side and use mirror_x(obj) for the other side; centre the model on X = 0.
5. Overlap joints: every limb or tube starts inside the previous part (10 to 20 percent overlap) and meets it with a sphere at elbows, knees, shoulders, hubs.
6. Detail at three scales: primary forms carry 70 percent of the mass; secondary forms (muscles, panels, folds, rings, scales) vary the silhouette; tertiary details (rivets, stitches, veins, teeth, bolts) are small parts repeated in loops. Give parts real material contrast (make_pbr for skin, leather, metal, wood, stone, cloth).
7. Proportions beat detail. Fix the silhouette and real-world sizes in metres first, then add detail.
""".trimIndent()

    private val PAGES = listOf(
        Page(
            Regex("\\b(human|man|men|woman|women|boy|girl|kid|child|person|people|character|warrior|knight|soldier|hero|guy|body|muscular|bodybuilder|athlete|avatar|villager|wizard|samurai|ninja|robot|zombie|skeleton|armor|armour|statue|mannequin)\\b"),
            """
HUMANOID PROPORTIONS (height H = 1.0, ground Z = 0; measured from sculpted reference meshes, approximate)
Adult muscular man (7.5 to 8 heads tall): crown 1.00, chin 0.87, shoulder line 0.82, chest centre 0.72, waist 0.60, crotch 0.48, knee 0.27, ankle 0.04.
Widths: shoulders 0.30 to 0.35 including deltoids, waist 0.18, hips 0.21, thigh (each) 0.08, knee 0.06, calf 0.06, ankle 0.04, upper arm 0.065, forearm 0.05, wrist 0.03.
Depths: chest 0.15, waist 0.11, thigh 0.10, calf 0.07, head 0.13, foot length 0.15. Arms hang slightly away from the body (A-pose); the hands reach about the crotch line.
Stylised child or chibi (about 5 heads tall): head height 0.19 and width 0.18, torso (shirt) from 0.47 to 0.78, shorts from 0.33 to 0.52, legs plus shoes below 0.33, shoes about 0.06 high; cap or hair sits on the head; clothes are separate shells a little larger than the body (cuffs, collars, folded hems).
How to build: torso = loft of 6 to 10 section(axis="Z") rings using the widths and depths above; every leg and arm = sweep with 3 to 4 path points and tapering radii (build the right side, mirror_x for the left); head = uv_sphere scaled (0.9, 1.0, 1.15); hands and feet = flattened uv_sphere plus small finger sweeps; subsurf the torso. Clothes and armour = bigger lofts or prisms layered over the body in another material.
""".trimIndent()
        ),
        Page(
            Regex("\\b(dragon|serpent|snake|worm|eel|naga|wyrm|centipede|lizard|crocodile|salamander|creature|monster|hydra|chinese|beast|dinosaur|tentacle|octopus)\\b"),
            """
LONG SERPENTINE BODY (spine length L = 1.0; measured from a sculpted Chinese dragon, approximate)
Body tube: diameter about 0.04 L over the middle (35 to 70 percent of the length); neck narrower (0.026 to 0.03 L, 12 to 19 percent from the head); head 0.05 to 0.06 L wide and 0.047 L high, with horns and whiskers (the head region with whiskers is about 0.16 L wide); the tail keeps 0.04 L until about 70 percent, falls to 0.027 L at 80 percent and ends in a point (0.004 L).
Legs: two pairs, one pair at about 23 to 28 percent of the length and one at 72 to 77 percent; each leg is about 0.09 L tall, stance 0.09 L wide, claws spread outward. Body centre height above the ground is about 0.06 L.
How to build: spine = 8 to 14 path points with a gentle S curve (sideways amplitude 0.05 to 0.1 L, small up and down wave); body = sweep(spine, radii) with the profile above (neck, chest bulge, belly, tail taper); ridge spikes, fins and scales = small cones or prisms placed along catmull(spine) points; head = scaled uv_sphere + sweep snout and jaw + horn sweeps; limbs = sweep thigh, shin, foot, mirrored with mirror_x (keep the spine centred on X = 0, or pass center_x); scales via make_pbr("scales").
""".trimIndent()
        ),
        Page(
            Regex("\\b(car|cars|truck|vehicle|bike|motorcycle|gun|rifle|pistol|weapon|sword|katana|axe|tank|mech|machine|ship|boat|plane|aircraft|jet|rocket|spaceship|spacecraft|hover|engine|tool|drone|helmet|shield|lantern|clock|camera|phone|radio|furniture|chair|table|camaro|mustang|supercar)\\b"),
            """
HARD-SURFACE FORMS
Main volumes (car body, hull, fuselage, gun receiver, helmet) = loft of section(power 3 to 5) rings whose width and height change along the length, then a light bevel or subsurf. Panel lines = thin dark beams; rivets and bolts = small cylinders placed in loops; use mirror_x for symmetrical parts.
Wheels, barrels, pipes, pistons = cylinder rotated with rot=(pi/2, 0, 0) (axis along Y) or rot=(0, pi/2, 0) (axis along X); tyres get a torus or make_pbr("tread"); glass = make_mat with alpha 0.3 to 0.4.
Real sizes in metres: car 4.5 long, 1.8 wide, 1.3 high, wheel radius 0.34, wheelbase 2.7; rifle 0.95 long (barrel radius 0.012, stock 0.25); pistol 0.2; sword blade 0.9 to 1.0 long and 0.04 to 0.08 wide, grip 0.2; helmet 0.3 high; chair seat 0.45 high.
Blades = tapering lofts of lens-shaped section(power 1.5) rings, with a thin inset for the fuller; guards and pommels = scaled spheres or prisms. Decide the length axis first (for example X) and build everything relative to it.
""".trimIndent()
        ),
        Page(
            Regex("\\b(tree|trees|plant|flower|bush|grass|forest|rock|rocks|stone|boulder|mountain|terrain|island|cliff|cave|mushroom|fruit|apple|vine|coral|leaf|garden)\\b"),
            """
NATURE AND LANDSCAPE
Trunks, branches, roots, vines, stems = sweep with a curved path and radii shrinking to 25 percent (a branch starts inside its parent). Leaf or petal clusters = flattened, scaled uv_sphere or cone placed in loops around branch ends, using random.seed for repeatable variety. Rocks and boulders = uv_sphere or ico (subdivisions 2) then jitter(obj, amount) and an unequal scale. Terrain and islands = stacked scaled spheres or a loft of wide irregular rings. Mushrooms and fruit = parametric_profile or scaled spheres. Ground cover = many small parts scattered in a loop (stay within the object budget). Use make_pbr("stone"), "wood", "leather" or "bumps" for bark, rock and skin.
""".trimIndent()
        ),
        Page(
            Regex("\\b(castle|tower|house|building|temple|church|cathedral|bridge|wall|ruins|city|village|fortress|palace|pagoda|gate|arch|dome|lighthouse|hut|cabin|barn|windmill)\\b"),
            """
ARCHITECTURE
Towers and domes = parametric_profile or loft of circular section rings (cylinder plus cone roof; dome = half-sphere profile). Arches = sweep along a half-circle path. Walls and floors = cube with make_pbr("stone") or "panels" and a bevel. Windows and doors = thin dark recessed boxes with frames. Battlements, columns, fence posts, bricks, roof tiles, steps = loops that place repeated parts at computed positions. Roofs = prism of a triangle outline, or a cone with 4 or 8 vertices. Keep floors on exact heights so levels stack without gaps (z = sum of the heights below).
""".trimIndent()
        )
    )

    /** Core page plus the (up to two) pages whose keywords match the request best. */
    fun select(request: String): String {
        val t = request.lowercase()
        val picked = PAGES
            .map { page -> page to page.keywords.findAll(t).count() }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(2)
            .map { it.first.text }
        return (listOf(CORE) + picked).joinToString("\n\n")
    }
}
