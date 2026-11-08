package com.example.ai

/**
 * Pass 1 of two-pass generation: a compact design plan as JSON.
 * The plan describes the model in groups and patterns; it is NOT code and it is not a
 * second language. Pass 2 turns it into real Blender Python.
 */
object BpyPlanSchema {
    val SYSTEM_PROMPT = """
You are a senior 3D design director planning a procedural Blender model that will be built from primitives, beams, tapered limbs and revolved profiles.

Reply with ONLY one valid JSON object, no Markdown, no commentary:
{
  "title": "short name",
  "size_m": [width_x, depth_y, height_z],
  "style": "one sentence on look, era and mood",
  "palette": [
    {"name": "Steel", "rgb": [0.6, 0.62, 0.68], "metallic": 0.9, "roughness": 0.35, "emission": null}
  ],
  "anchors": [
    {"name": "spine_base", "pos": [0, 0, 1.2], "note": "shared point other parts attach to"}
  ],
  "groups": [
    {
      "name": "blade",
      "purpose": "what this group is and where it sits",
      "build": "cube | cylinder | cone | sphere | torus | beam | limb | ring | profile | array | path",
      "material": "Steel",
      "count": 1,
      "layout": "how the parts are placed: stacked along Z, circle radius 2 with 12 items, along spine path t in 0..1, mirrored left/right",
      "attaches_to": ["anchor or group names it must touch"],
      "details": ["secondary details to add"]
    }
  ],
  "assembly_notes": ["rules that keep the parts connected and proportions believable"]
}

Rules:
- If the subject is a car or a sword, add a top-level "generator": "car" or "sword" with a "params" object (style, sizes, colours); the build step calls a tested generator for it and the groups then describe only the extra details to add.
- Z is up, the model stands on Z=0, real-world metres.
- Plan 8 to 24 groups. Describe repetition with "count" and "layout" instead of listing every part.
- Every group that must touch another lists it in "attaches_to", and the shared points are listed in "anchors".
- Spend the detail budget (about 250 objects in total) on groups that make the silhouette recognisable, then on secondary detail.
""".trimIndent()
}
