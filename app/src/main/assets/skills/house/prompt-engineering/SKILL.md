---
name: prompt-engineering
description: How to write a request that produces a good model: what to say about silhouette, proportions and surface, and what a vague request leaves to the model. Use when a request is vague or the result comes out generic. Triggers: how to prompt, better prompt, vague request, generic result, describe a model, what to write.
---

# BPy Model Lab — Prompt Engineering Skill

## Core Philosophy
**"Think like a 3D artist, not a programmer."** The AI generates Blender Python — you provide the design vision.

---

## Prompt Formula (for best results)

```
[SPECIFIC OBJECT] + [STYLE/ERA] + [MATERIALS/COLORS] + [KEY FEATURES] + [STRUCTURAL BREAKDOWN]
```

### Example Transformations

| ❌ Weak | ✅ Strong |
|--------|-----------|
| "red car" | "1967 Ford Mustang fastback, candy apple red metallic paint, chrome bumpers, wire wheels, racing stripes, V8 visible through hood scoop, leather bucket seats, low wide stance" |
| "cool robot" | "Humanoid mech, industrial cyberpunk aesthetic, brushed titanium chassis, neon cyan glow strips, hydraulic joint spheres at shoulders/elbows/knees, exposed cable routing, tactical visor head" |
| "magic sword" | "Double-edged longsword, damascus steel blade with hamon line, gold-inlaid crossguard with dragon motifs, wrapped black leather grip, faceted crystal pommel, display plinth with runic engravings" |
| "tree" | "Ancient oak, gnarled trunk with bark texture, 3 canopy layers of varying green, twisted root system breaking ground, moss on north side, hollow with glowing interior" |

---

## Spatial Assembly Keywords (MANDATORY for connected parts)

Use these terms to trigger correct beam/joint/loop generation:

| Keyword | Effect |
|---------|--------|
| `beam-connected` | Parts linked with oriented cylinders between exact points |
| `joint spheres` / `uv_sphere at connections` | Spherical joints at beam endpoints |
| `shared parametric path` / `spine_point(t)` | All parts sample same mathematical function |
| `circular distribution` / `radial symmetry` | Even spacing around center (wheels, rings, roots) |
| `helical path` / `helix(t)` | Continuous coil (serpents, springs, DNA) |
| `Z-stacked` / `stacked along Z` | Vertical assembly ground-up |
| `cone transitions` / `radius1 radius2` | Tapered connections (bottles, horns, shoulders) |

---

## Provider-Specific Tips

| Provider | Best For | Model Settings |
|----------|----------|----------------|
| **Gemini Firebase** | Complex geometry, high thinking | Enable "High Thinking" for swords, dragons, architecture |
| **Gemini Direct** | Fast iteration, detailed prompts | Use `gemini-2.5-flash` or `gemini-2.5-pro` |
| **OpenAI/Custom** | Structured output, JSON plans | Set model to `gpt-4o` or `gpt-4o-mini` |
| **Anthropic** | Clean code, good reasoning | Use `claude-sonnet-5-5` or `claude-opus-5-5` |
| **FreeLLMAPI** | Self-hosted, privacy | Configure your server URL + unified key |
| **Offline** | Instant fallback, no API needed | Keyword-matched templates |

---

## Two-Pass Generation Flow

1. **Pass 1 (JSON Plan)**: AI outputs structured plan with:
   - `parts[]` with `primitive`, `params`, `material`
   - `loops` with `type`: circle/helix/line/range
   - `spatial_assembly`: beam connections, joint spheres, shared paths

2. **Pass 2 (bpy Script)**: Plan expanded into full script with:
   - 50-200+ primitives (match pattern examples)
   - Secondary details: rivets, seams, trim, engravings
   - All parts perfectly connected via beam/joint patterns

---

## Auto-Enhancement Trigger

Short prompts (< 20 words, no detail keywords) are auto-expanded:
- "red car" → 150-word design brief → two-pass generation
- Uses your **selected provider's fast model** (not hardcoded Gemini)

---

## Debugging Checklist

| Symptom | Fix |
|---------|-----|
| SyntaxError: missing `=` | Add `y_pos = 1.3 + 0.02` not `y_pos 1.3 + 0.02` |
| SyntaxError: concatenated | One statement per line, use `\n` in templates |
| Floating parts (wheels, lights) | Add `beam()` + `uv_sphere` joints in prompt |
| Model shows wrong provider | Check `BpyViewModel.kt` line ~390 for model name logic |
| Generic output | Add style/era/materials/structural breakdown to prompt |
| Too simple | Enable two-pass + high thinking, study pattern examples |

---

## Pattern Examples (study these structures)

1. **Sword** — parametric blade path, beam edges, circular halo shards
2. **Dragon** — spine_path(t), rib loops, wing finger beams
3. **Serpent** — helix path, cross-product scales, orbital rings
4. **Tree** — trunk + roots + branches + voxel canopy layers
5. **Vehicle** — chassis + cabin + beam-connected wheels/axles + joint spheres
6. **Furniture** — seat + beam legs + joint spheres + backrest beams
7. **Architecture** — cylinder tower + cone roof + beam arches + railings
8. **Robot** — torso + beam limbs + joint spheres at all connections
9. **Spaceship** — parametric_profile fuselage + wings + engine beams

---

## Advanced: Custom Prompt Templates

Save frequently used prompt structures in Script Library → Saved tab.
Then load, modify, and regenerate for variations.

---

## Quick Reference Card

```
✅ "cyberpunk motorcycle, matte black carbon fiber frame, neon magenta glow tubes along chassis, hubless wheels with beam-connected spokes, exposed hydraulic suspension, angular LED headlight unit, minimal seat"
✅ "victorian pocket watch, brass case with engine-turned guilloché, glass crystal bezel, gold filigree hands, spring-loaded cover with floral engraving, chain attachment loop, displayed open at 3:14"
✅ "fantasy potion bottle, emerald green glass, faceted hexagonal body, cork stopper with wax seal, silver filigree collar, glowing liquid with suspended particles, label with alchemical symbols"

❌ "cool bike"
❌ "old watch"  
❌ "magic bottle"
```