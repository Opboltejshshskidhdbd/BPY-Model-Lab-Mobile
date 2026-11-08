# BPy Model Lab — AI Generation Architecture

## System Overview

```
User Prompt
    ↓
[BpyPromptEnhancer] → Expands short prompts using SELECTED PROVIDER
    ↓
[BpyPromptBuilder.buildPlanPrompt] → Injects: System Prompt + Engine Ref + Pattern Examples
    ↓
[Provider.generateBpyScriptWithStreaming] → PASS 1: JSON Plan
    ↓
[BpyPromptBuilder.buildScriptPrompt] → Injects: Plan + Examples
    ↓
[Provider.generateBpyScriptWithStreaming] → PASS 2: Full bpy Script
    ↓
[BpyViewModel] → Updates code editor, runs execution
```

---

## Key Components

### 1. BpyPromptEnhancer.kt
- **Purpose**: Auto-expand short/vague prompts into detailed design briefs
- **Trigger**: Prompt < 20 words AND no detail keywords
- **Uses**: `AiServiceFactory.getService(chosenProvider).generateText()`
- **Provider-agnostic**: Uses whatever provider user selected

### 2. BpyPromptBuilder.kt
- **buildPlanPrompt()**: Returns prompt for JSON plan generation
- **buildScriptPrompt()**: Returns prompt for bpy script from plan
- **buildPrompt()**: Legacy single-pass (fallback)

### 3. BpyEngineRef.kt (CONTENT constant)
- **Injected into EVERY prompt** as "ENGINE REFERENCE"
- Documents all primitives, math, loops, transforms, materials
- **CRITICAL**: SPATIAL ASSEMBLY PATTERNS section (rules 1-8)

### 4. BpyPatternExamples.kt
- 9 curated examples: Sword, Dragon, Serpent, Tree, Vehicle, Furniture, Architecture, Robot, Spaceship
- `selectExamples(prompt)` picks relevant ones by keyword matching

### 5. BpyPlanSchema.kt
- JSON schema for Pass 1 output
- Defines: parts[], loops[], spatial_assembly rules

### 6. Provider Implementations (all implement AiService interface)
| File | Provider | Streaming | Two-Pass |
|------|----------|-----------|----------|
| GeminiAiService.kt | GEMINI_FIREBASE | ✅ SSE | ✅ |
| OpenAiCompatibleService | OPENAI, FREE_LLM_API, CUSTOM_OPENAI | ✅ SSE | ✅ |
| AnthropicService | ANTHROPIC | ❌ (falls back) | ❌ |
| GeminiDirectService | GEMINI_DIRECT | ❌ (falls back) | ❌ |
| OfflineService | OFFLINE | Instant | N/A |

---

## Critical Rules Enforced in Prompts

1. **Python Syntax** (Rule 6/11): One statement per line, `=` required, no concatenation
2. **Spatial Connections** (Rule 7/12): beam() + joint spheres mandatory
3. **Z-Up Coordinates**: Ground at Z=0, stack along Z
4. **Cone for Tapers**: radius1 (bottom), radius2 (top)
5. **Loops for Repetition**: range, circle, helix, enumerate
6. **Materials First**: Create before objects, assign immediately
7. **200 parts / 20k triangles** budget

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