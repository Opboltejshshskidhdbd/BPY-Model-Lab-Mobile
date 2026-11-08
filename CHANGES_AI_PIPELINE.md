# AI pipeline rewrite (single-line code, cut-off scripts, fake thinking)

## Root causes found
1. GeminiAiService.extractJson / extractPythonCode had 4 backslashes in the regex source, so they never matched.
   Pass 1 was always "invalid JSON" -> silent fallback to single pass; ``` fences were never stripped.
2. The plan prompt said "match BpyPlanSchema" but the schema was never sent. The system prompt said "output only Python",
   so pass 1 contradicted itself.
3. The system prompt was pasted into the USER message (OpenAI, Gemini). Anthropic and Gemini Direct skipped the
   prompt builder entirely (no examples, no engine reference, no two-pass).
4. BpyEngineRef described the old in-app interpreter ("engine-evaluated loops", "max 80 iterations",
   "engine splits on newlines") although scripts now run in real Blender. Its helper code did not even run
   (`(start+end)/2` on tuples, undefined cx/cy, `p.inputters`). Pattern examples called cube()/beam()/MAT that
   nothing defined. Prompt text about "\n in string templates" pushed models into writing literal \n on one line.
5. Contradictory limits: "under 200 lines" vs "50-200+ parts". No output token limit (OpenAI/Gemini) or 8192 (Anthropic).
   Result: scripts cut off.
6. "Thinking" log printed the first 100 characters of every OUTPUT chunk with a bubble emoji. No real reasoning was shown.
   Every chunk was a new list row. Errors were swallowed and replaced by a template model.
7. The prompt enhancer skipped almost every prompt (keywords like "with", "model", "design").

## Fixes
- ScriptSanitizer.kt: strips fences/<think>/prose, restores literal \n, detects cut-off and broken line breaks, stitches continuations.
- BpyPipeline.kt: one flow for every provider: plan -> script -> continue (max 3) -> re-format. No silent template fallback.
- AiClients.kt / GeminiAiService.kt: real system messages, streaming for all providers, 32k output tokens,
  real thought summaries only (Gemini includeThoughts, Anthropic thinking_delta, reasoning_content), honest errors.
- engine_wrapper.py: pre-loaded helper library (make_mat, cube, cylinder, cone, uv_sphere, ico, torus, beam, limb, ring,
  parametric_profile). Models no longer rewrite helpers, so scripts are shorter and examples really run.
- Prompts rewritten for real Blender 5.3; plan schema is now actually sent.
- UI/ViewModel: live status line instead of one row per chunk, last 14 lines shown.

## Not verified here (no Gradle / Blender in this environment)
- Kotlin was not compiled. Build with GitHub Actions and send me the first error if any.
- The helper library passed a syntax check and a stubbed run, not real Blender 5.3.
- Firebase: `includeThoughts`, `thoughtSummary`, `systemInstruction`, `FinishReason.MAX_TOKENS` need firebase-ai from BoM 34.17.0.
- Model names "gemini-4-argon" and "gemini-3.8-flash" were kept; I cannot verify they exist.
