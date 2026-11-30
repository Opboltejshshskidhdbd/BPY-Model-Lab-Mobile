# Refinement decisions — 2026-11-29

Four commands were assessed against the current code. Three conclude "no change"; one
concludes "documented, deferred". Each says why, because a refinement command that
changes nothing without saying why is not a review.

---

## `/impeccable quieter` — no change needed

The rule this command enforces is that a quiet interface is one where the hierarchy is
carried by lightness and spacing rather than by weight, colour and ornament.

The Dark Atelier is already quiet by construction:

- One accent colour. Blender Ember is the only hue that acts. Everything else is warm
  charcoal, warm off-white, or a signal hue that reports machine state.
- Flat. There is no shadow, no glow, no elevation overlay and no gradient anywhere in
  the app. Depth is a lightness step between panels plus a one-pixel hairline.
- The signals are deliberately muted (`#5CC8D6`, `#5FBE8E`, `#D9A13B`, `#E15B4E`) so a
  status reads as instrumentation rather than as a game HUD.
- Type is three voices with a clear division of labour: Space Grotesk speaks for the
  app, Roboto Mono speaks for anything the machine produced, and Roboto carries body
  copy. Nothing is italic, nothing is wide-tracked, nothing shouts.

The one candidate for quieting was the viewport controls overlay, which stacks eight
controls in a column. But each is 48 dp, each is on Panel Charcoal with a hairline
border, and only the active one is ember. Removing any would hide a control the user
asked for. Left alone deliberately.

## `/impeccable bolder` — no change needed

The rule this command enforces is that a safe design is one where nothing would be
missed if it were removed.

The app's boldest moments are already committed: the Atelier B mark, the ember
Run/Cancel button carrying Ink on Pigment, the arrival badge that reports what the run
brought back, and the full-bleed recessed plate on the Photo to 3D surface.

Making any of them bolder would push past the world rather than into it. The mark is
already a solid extruded form; the button is already the only saturated fill on the
screen; the badge is already the app's one authored moment.

## `/impeccable distill` — no change needed

The rule this command enforces is that every element must earn its place by doing work
the user can name.

A sweep of the top bar and the sheets found no ornament:

- The top bar holds the mark, the title, the engine badge (REAL 5.3 / PREVIEW, which
  tells the user which engine will run their script), and the view-mode switcher. Each
  does work.
- The AI sheet holds the provider status line, the prompt field, the first-run hints
  and the suggestions row. The first-run hints disappear after the first generation, so
  they cost nothing once the user is past onboarding.
- The library, logs, export and API-settings surfaces each hold one thing and name it.

The Roblox prep sheet was already hidden rather than removed: the feature is complete
and still in the code, but it is not part of the first-release story. That was a
distillation decision made earlier and it stands.

## `/impeccable extract` — documented, deliberately deferred

The design system already exists and is well-formed:

- Tokens live in `app/src/main/java/com/example/ui/theme/` — `Color.kt` (every colour
  with a comment naming its role and, where it matters, its measured contrast),
  `Type.kt` (the three voices), `Motion.kt` (the shared easings and durations).
- `.impeccable/design.json` records the tokens and ten components.

What is not extracted is the repeated composition inside
`app/src/main/java/com/example/ui/screens/BpyModelLabScreen.kt`. There are at least
four patterns used three or more times with the same intent:

1. **Sheet container** — `ModalBottomSheet` with `containerColor = PanelCharcoal`, a
   drag handle tinted `TextSecondary`, and a padded column. Used by the assistant, the
   library, the logs drawer and the Roblox prep sheet.
2. **Field with label** — a label in `TextMuted` above a text field, used by the API
   key, model name, base URL, the save-title field and the prompt field.
3. **Primary action button** — a full-width filled button in Blender Ember with Ink on
   Pigment, used by Run, Generate, the export confirm and the model download.
4. **Status row** — a small dot plus a label, used by the provider status and the
   model-fit rows.

The migration is not done now, on purpose. That file broke the build twice today from
structural edits, it is 2,800 lines, and it is being edited by another pass in this
same session. Extracting four components and rewriting every call site in the same
window is exactly the kind of change that should happen once, behind a green build,
with the file's structure stable.

**The deferred plan, so it is not lost:**

- Create `app/src/main/java/com/example/ui/components/` with `AtelierSheet.kt`,
  `LabeledField.kt`, `PrimaryAction.kt` and `StatusRow.kt`.
- Each takes the props its call sites actually pass today, and no more.
- Migrate one call site per component first, verify the build, then the rest.
- Only after the app builds and runs on a device.

The components should NOT be extracted while the app has never been seen running with
the current editor, viewer and mark. Premature abstraction is worse than duplication,
and a refactor that cannot be verified against a running app is a refactor that cannot
be trusted.
