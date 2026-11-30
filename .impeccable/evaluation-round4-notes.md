---
run: round 4 evaluation — doctor, foundations, hooks
method: manual. The impeccable launcher could not run in this session (the host command sandbox has no usable backend and escalation is disabled; bash, glob and grep all refused). These findings come from reading the artifacts and sources directly, not from the tools. Nothing was repaired: doctor.md's `auto` repair path is unavailable by definition when the tool cannot run.
---

# Doctor — manual drift report

## Tool version
`impeccable context` could not run, so `UPDATE_AVAILABLE` is **unknown**, not clean.

## Schema drift
- **`.impeccable/design.json` — the motion block is stale.** It declares "The app does
  not override Compose's motion defaults" with `ease-standard` at 100ms/250ms, while the
  code has `ui/theme/Motion.kt` (AtelierMotion: Arrival cubic-bezier(0.16,1,0.3,1);
  400/200/150/120ms) and DESIGN.md documents exactly that. The sidecar contradicts both.
- **`.impeccable/design.json` — off-world leftovers in component CSS.** The chip
  component's hover colour is `#263148` (cool navy) and the tonal button description
  says "Slate Panel fill" — both relics of the pre-Atelier world, both contradicting the
  Atelier Rule that DESIGN.md and Color.kt now enforce.
- **`.impeccable/design.json` — the final "don't" disagrees with DESIGN.md.** Sidecar:
  "Don't add a floating action button… it lives in the top bar or as a filled button in
  the sheet." DESIGN.md (current): "Don't add a **second** floating action button. The
  Run action is the app's one FAB and it lives in the thumb zone." The code has the FAB.
- Sidecar `generatedAt` is 2026-11-25, four days before this heavy code day. The
  `document` command (task-4, already on the board) owns regenerating it.

## Truth drift (named, not fixed — `document`/`init` own these)
- **DESIGN.md internal colour contradiction:** the Colors prose says "Graphite
  (#8D8071)"; the frontmatter, design.json and Color.kt (`TextMuted`) all say **#9E9180**.
  The prose is the drift.
- **DESIGN.md "Touch targets are compact by design: the viewport overlay's icon buttons
  are 40dp"** and Components' "Icon buttons: 34–36dp square" — the viewport toggles and
  Logs button are now 48dp filled-tonal icon buttons. The paragraphs describe an older
  build (task-4 should settle the record together with the touch-target decision).
- **DESIGN.md "its HUD overlay floats at the bottom-left"** — the overlay (arrival
  badge, presets, toggles) is aligned **TopEnd** in all three view modes.
- **DESIGN.md "The gutter renders at most 120 lines"** — the new canvas gutter draws
  from the field's own layout with no 120-line cap in the audited code.
- **README.md** (product truth, not an Impeccable artifact): still says "Two model
  variants are offered — a compact export and a larger one"; the store now ships one
  TripoSR variant. It also predates the landscape split and the API settings destination.

## Config
`.impeccable/config.json` is valid and minimal (`{"buildPath": "code"}`). No findings.

# Foundations — manual roadmap walk

The CLI checker could not run; the marks below are my reading, not its verdicts.
Web-only items are n/a for a native Android app (the reference itself scopes them to
projects that ship a web UI).

- **secrets-out-of-repo: in order.** No key material found in any file read; release
  signing reads `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_PASSWORD` from the environment and
  no keystore exists in the tree; `.gitignore` excludes `*.jks`, `*.keystore`,
  `local.properties`, `.env`. Caveat: with grep unavailable I could not sweep the whole
  tree, so this is "no evidence of a leak in sampled files", not a certified clean.
- **ci-runs-tests: unverified.** `.github/workflows/` exists and README claims CI builds
  the engine bundle then the APK; the workflow filenames could not be enumerated, so
  whether a test command runs (there is `app/src/test/.../BpyEngineTest.kt` to run) is
  unconfirmed.
- **readme-runs: pass on its face.** Clone, engine-bundle download, `./gradlew
  assembleDebug`, tag-and-push release are all present as runnable commands; the
  engine-bundle URL's liveness needs network to confirm.
- **design-tokens: pass** (native equivalent) — one token source (`ui/theme/Color.kt`)
  consumed by name across the audited surfaces; the audit's single raw-hex exception is
  logged there.
- **reduced-motion: pass by construction** — Compose's animation APIs read the system
  animation scale; Motion.kt documents the dependency; no hand-rolled guard.
- **no-giant-files: fail.** `BpyModelLabScreen.kt` is 2,880 lines; `BpyViewModel.kt`
  1,269. The seams already exist: the highlighter/gutter machinery, RobloxPrepSheet,
  LogsBottomSheet, ExportDialog, ApiKeyConfigurationScreen and the library sheet are
  each self-contained and extractable without behaviour change.
- **dependency-scanning: fail on the evidence read.** No `.github/dependabot.yml` (the
  conventional path); Renovate not found either (same enumeration limits apply).
- **error-tracking: fail by declared choice** — no SDK; the crash report is a local file
  by design (free/no-server product decision, recorded in PRODUCT.md's constraints).
- **app-icons (Android sense): present per manifest** — `@mipmap/ic_launcher` +
  round + generated by one script (`tools/generate_launcher_icons.py` per the surface
  brief and the current round's decisions); the raster files themselves were not
  enumerable here.
- **not-found-page / social-previews / legal-pages / readable-contrast-as-CLI / real-packages
  / current-dependencies / reversible-migrations / infrastructure-as-code:** not
  applicable or not checkable offline in this environment; noted rather than scored.

# Hooks — state report

`hooks status` could not run. From the artifacts:

- `.impeccable/config.json` carries **no `hook` key** — the project has never toggled
  the hook through `/impeccable hooks on|off`; defaults apply (no project-level
  enabled/quiet/auditLog settings, no ignored rules/files/values recorded).
- **No harness manifests in the repo:** `.claude/settings.local.json`,
  `.claude/settings.json`, and the other documented provider manifests are absent from
  the project tree (the `.claude/` directory exists and holds project skills, not hook
  wiring). So no design-detector hook is wired for this project as far as its own files
  show.
- Consequence: in a harness without an automatic hook, `impeccable context` would emit
  `MANUAL_DETECTOR_REQUIRED` — and in this session even that detector could not run
  (native Kotlin sources are outside its web-markup scope anyway).
- Left untouched per instructions: no toggling, no ignore rules, no config edits.
