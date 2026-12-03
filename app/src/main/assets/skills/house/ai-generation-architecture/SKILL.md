---
name: ai-generation-architecture
description: How this app's AI generation works, from the request through the parts plan to the script, and what to do when it goes wrong. Use when a generation fails, comes out half-built, or has to be repeated. Triggers: generation failed, half-built, script errors, how generation works, re-generate, the plan.
---

# BPy Model Lab — AI Generation Architecture

## System Overview

```
User Prompt
    ↓
[BpyPromptEnhancer] → Expands short prompts using SELECTED PROVIDER
    ↓
[BpyPromptBuilder.buildPlanPrompt] → Injects: Knowledge pages (BpyKnowledge.select)
    ↓
[Provider.generateBpyScriptWithStreaming] → PASS 1: JSON Plan
    ↓
[BpyPromptBuilder.buildScriptPrompt] → Injects: Plan + Engine Ref + Knowledge pages
    ↓
[Provider.generateBpyScriptWithStreaming] → PASS 2: Full bpy Script
    ↓
[BpyViewModel] → Updates code editor, runs execution
```

---

## Key Components

### 1. BpyPromptEnhancer.kt
- **Purpose**: Auto-expand short/vague prompts into detailed design briefs
- **Trigger**: Prompt under 14 words (no keyword check)
- **Uses**: `AiServiceFactory.getService(chosenProvider).generateText()`
- **Provider-agnostic**: Uses whatever provider user selected

### 2. BpyPromptBuilder.kt
- **buildPlanPrompt()**: Returns prompt for JSON plan generation
- **buildScriptPrompt()**: Returns prompt for bpy script from plan
- **buildPrompt()**: Legacy single-pass (fallback)

### 3. BpyEngineRef.kt (CONTENT constant)
- **Injected into EVERY prompt** as "ENGINE REFERENCE"
- Documents all 21 helpers: make_mat, make_pbr, catmull, sweep, section, loft,
  parametric_profile, cube, cylinder, cone, uv_sphere, ico, torus, beam, limb, ring,
  prism, subsurf, bevel, jitter, mirror_x
- **CRITICAL**: the "Patterns that keep parts connected" section — a condensed form of
  `spatial-assembly-patterns.md`. The full eight patterns live in that skill file.

### 4. BpyKnowledge.kt  (replaced BpyPatternExamples in the prompt path)
- One CORE page about building non-box geometry, plus keyword-selected subject pages:
  Humanoid, Serpentine, Hard-surface, Nature, Architecture.
- `select(prompt)` returns the core page plus the two best-matching subject pages.
- `BpyPatternExamples.kt` still holds 9 verified subject scripts but is **not wired into the
  prompt builder** any more. Its examples ship as in-app templates under
  `app/src/main/assets/examples/` and are the corpus for the gallery.
  Reconnecting it is an open item.

### 5. BpyPlanSchema.kt
- JSON schema for Pass 1 output
- Defines: parts[], loops[], spatial_assembly rules

### 6. Provider Implementations (all implement AiService interface)
| File | Provider | Streaming | Two-Pass |
|------|----------|-----------|----------|
| GeminiAiService.kt | GEMINI_FIREBASE | ✅ SSE + thought summaries | ✅ |
| OpenAiCompatibleService | OPENAI, FREE_LLM_API, CUSTOM_OPENAI | ✅ SSE | ✅ |
| AnthropicService | ANTHROPIC | ✅ SSE + thinking deltas | ✅ |
| GeminiDirectService | GEMINI_DIRECT | ✅ SSE | ✅ |
| OfflineService | OFFLINE | Instant | N/A |

All providers stream over SSE through the shared `postSse` helper in `AiClients.kt`.
AUTO resolves to the first configured provider, falling back to Gemini via Firebase.

---

## Critical Rules Enforced in Prompts

1. **Python Syntax** (Rule 6/11): One statement per line, `=` required, no concatenation
2. **Spatial Connections** (Rule 7/12): beam() + joint spheres mandatory
3. **Z-Up Coordinates**: Ground at Z=0, stack along Z
4. **Cone for Tapers**: radius1 (bottom), radius2 (top)
5. **Loops for Repetition**: range, circle, helix, enumerate
6. **Materials First**: Create before objects, assign immediately
7. **300 mesh objects / 60,000 triangles** budget (a subsurf level multiplies triangles by 4)

---

## Streaming Logs Flow

```
BpyViewModel.requestAiGeneration()
    → _aiThinkingLogs = ["Initializing..."]
    → BpyPromptEnhancer.enhanceIfNeeded()  (if short prompt)
    → Log: "🔧 Prompt enhanced: short -> detailed..."
    → Log: "🤖 Provider: X | Model: Y | Thinking: Z"
    → Log: "📝 Mode: Enhanced Two-Pass"
    → currentAiService.generateBpyScriptWithStreaming()
        → onLog() callback fires for each chunk
        → PASS 1: "📋 PASS 1/2: Generating JSON plan..."
        → Streaming: "💭 {chunk}" (thinking visualization)
        → "✅ Plan received, extracting JSON..."
        → PASS 2: "📋 PASS 2/2: Converting plan to BPY..."
        → Streaming: "💭 {chunk}"
        → "✅ Script generated, cleaning..."
        → "🎉 Generation complete!"
    → _isAiThinking = false
    → Update code editor, execute
```

---

## Common Fixes Applied

| Issue | Fix Location |
|-------|--------------|
| SyntaxError: missing `=` | BpySystemPrompt.kt, BpyPromptBuilder.kt, BpyEngineRef.kt |
| SyntaxError: concatenated | Same + explicit `\n` examples |
| Parts floating (wheels, lights) | Pattern examples rewritten with beam()+uv_sphere |
| Wrong model name for FreeLLMAPI | BpyViewModel.kt modelName logic |
| Hardcoded Gemini in enhancer | BpyPromptEnhancer uses AiServiceFactory.getService(chosenProvider) |
| Default params in override | Removed `=true` from all generateBpyScriptWithStreaming |

---

## Testing Checklist

1. **Short prompt**: "red car" → enhanced → two-pass → connected wheels
2. **Detailed prompt**: "dragon skeleton" → spine_path + rib beams + wing fingers
3. **FreeLLMAPI selected**: Logs show "FreeLLMAPI (self-hosted)" not "gemini-4-argon"
4. **High thinking ON**: Shows "HIGH thinking" in logs
5. **Copy logs**: Works in LogsBottomSheet (full + errors)
6. **Execution**: GLB renders in Three.js viewer
7. **Offline fallback**: Works when no API configured