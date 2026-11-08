# BPy Model Lab: Android Mobile App

A dedicated mobile 3D procedural modeling workbench that executes Blender Python (`bpy`) scripts directly on Android to generate, inspect, and export 3D models with real-time interactive 3D visualization and Gemini AI High Thinking assistance.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> The primary focus for Release 1 is ensuring the **BPY Scripting Engine** executes flawlessly on mobile devices, transforming Python scripts into real 3D geometry with interactive preview and zero GPU glitches.

- **Confirmed: Stand-alone Headless Engine Architecture**: We implement a native Python execution runner equipped with a procedural `bpy` emulation and compilation bridge. This bypasses Mali Vulkan rendering bugs by executing Blender Python commands headlessly, generating clean glTF/GLB files, and rendering them via an embedded high-performance WebGL viewport.
- **Confirmed: GitHub Actions CI/CD Pipeline**: The project is architected with standard Android Gradle conventions so that `.github/workflows/build-apk.yml` can build and sign release and debug APKs directly from any GitHub push or tag.
- **Confirmed: First Release Focus**: Prioritize flawless script editing, syntax highlighting, instant script-to-model compilation, error diagnostics, template loading, and Gemini AI-powered script generation (`gemini-4-argon` with High Thinking).

---

## 1. Overview & Core Concept

- **What It Does**: BPy Model Lab brings the power of Blender's Python API to Android smartphones and tablets. Users write or generate `bpy` scripts (e.g. `bpy.ops.mesh.primitive_cylinder_add()`, modifier stacks, procedural math geometries), execute them with one tap, immediately see the resulting 3D model in a touch-friendly 3D viewport, and export to GLB/OBJ/STL.
- **Target Audience**: Mobile 3D creators, indie game developers, Roblox builders, and programmers who want to generate 3D assets on the go without carrying a desktop PC.
- **Key Value**: Free, offline-capable procedural 3D modeling directly on mobile with no reliance on desktop Blender GUI or laggy virtual desktops.

---

## 2. User Experience & Visual Design

### Key User Flows

1. **Create & Edit Flow**: User opens the app into the Script Editor featuring a tailored mobile coding toolbar (tabs, indentation, quick symbols, `bpy.` autocomplete snippets).
2. **Execute & Render Flow**: User taps "Run Script" (`Ctrl+Enter` or Run FAB). The background engine parses and executes the Python script, collects logs and stdout/stderr, produces a 3D GLB mesh, and seamlessly switches or splits to the 3D Viewport.
3. **Interactive 3D Inspection**: User inspects the generated model with touch gestures (orbit rotate, pinch-to-zoom, two-finger pan, wireframe toggle, matcap shading).
4. **AI Generation with High Thinking**: User opens the AI Assistant sheet, types a natural language prompt (e.g. "Create a low-poly procedural medieval tower with spiral stairs"), and Gemini `gemini-4-argon` generates verified BPY code with step-by-step thinking diagnostics.
5. **Template & History Library**: User explores built-in procedural templates (terrain, procedural buildings, sci-fi props, Roblox avatar accessories) and loads them with one tap.

### Visual Identity & Theme

- **Aesthetic Direction**: **Cyber Precision Dark Mode** — Inspired by modern IDEs and creative engineering tools. Deep slate surfaces, neon amber/orange accents matching the Blender legacy, and crisp cyan highlights.
- **Color Palette**:
  - Background: Deep Obsidian (`#0F141C`)
  - Surface & Cards: Elevated Charcoal (`#1B2230`, `#242E42`)
  - Primary Accent: Blender Ember (`#F57921`)
  - Secondary Accent: Neon Cyan (`#22D3EE`)
  - Code Editor Surface: Monaco Dark (`#121722`)
- **Typography**: Clean monospace for code editor (`Roboto Mono`), paired with modern sans-serif (`Inter` / M3 typography) for menus and navigation.

---

## 3. Key Product Decisions & Trade-Offs

### 1. Headless BPY vs Full Blender GUI
- **Chosen Approach**: Completely isolate the BPY execution engine from the display pipeline. The Python engine executes geometry code headlessly and outputs standard GLB 3D buffers. The UI uses an embedded WebGL Three.js canvas.
- **Why**: Full Blender on Android requires Vulkan 1.3 and crashes or renders invisible stripes on Mali GPUs. The headless approach guarantees 100% compatibility across all Android devices (Qualcomm Adreno, MediaTek Mali, Samsung Exynos).

### 2. Embedded Three.js WebGL Viewport vs Native OpenGL
- **Chosen Approach**: High-performance embedded Three.js WebGL canvas communicating via two-way JavaScript bridge.
- **Why**: Three.js handles PBR materials, orbit controls, camera framing, wireframe shaders, and glTF animations out of the box with zero native compilation overhead.

### 3. Local + Dual Mode Engine Bridge
- **Chosen Approach**: Built-in native Python execution runner that handles standard BPY procedural geometry, meshes, transforms, modifiers, and exports. In addition, an optional remote bridge toggle allows connecting to Codespace/local servers for advanced simulation features.

---

## 4. Technical Architecture & Data Strategy

### System Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────┐
│                      BPy Model Lab Android                       │
├───────────────────────────────┬─────────────────────────────────┤
│          UI Layer             │       Execution Engine          │
│  (Jetpack Compose M3)         │                                 │
│                               │  ┌───────────────────────────┐  │
│  ┌─────────────────────────┐  │  │   BPy Native Runner       │  │
│  │     Code Editor         │  │  │  (Chaquopy / CPython)     │  │
│  │ Syntax + Snippets Bar   ├──┼─►│                           │  │
│  └─────────────────────────┘  │  │  - Headless BPY Context   │  │
│  ┌─────────────────────────┐  │  │  - Mesh Operations        │  │
│  │   3D Viewport (WebGL)   │◄─┼──┤  - glTF / GLB Exporter    │  │
│  │ Three.js Touch Orbit    │  │  └─────────────┬─────────────┘  │
│  └─────────────────────────┘  │                │                │
│  ┌─────────────────────────┐  │                ▼                │
│  │ Gemini AI Assistant     │  │  ┌───────────────────────────┐  │
│  │ gemini-4-argon Thinking ├──┼─►│   Room Local Database     │  │
│  └─────────────────────────┘  │  │  Scripts, Models, History │  │
│  ┌─────────────────────────┐  │  └───────────────────────────┘  │
│  │ Templates & Exporter    │  │                                 │
│  └─────────────────────────┘  │                                 │
└───────────────────────────────┴─────────────────────────────────┘
                                 │
                    ┌────────────┴────────────┐
                    ▼                         ▼
        ┌──────────────────────┐   ┌──────────────────────┐
        │  Export Pipeline     │   │  GitHub Actions CI   │
        │  GLB / OBJ / STL     │   │  Automated APK Build │
        └──────────────────────┘   └──────────────────────┘
```

### Data Model & Persistence
- **ScriptEntity**: `id`, `title`, `code`, `createdAt`, `updatedAt`, `isFavorite`, `tags`
- **ModelRunHistory**: `id`, `scriptId`, `outputGlbPath`, `vertexCount`, `faceCount`, `executionTimeMs`, `logs`, `status`
- **TemplateCategory**: Bundled curated starter scripts for primitives, procedural low-poly assets, math surfaces, and Roblox models.

### GitHub Actions Workflow Specification
- File: `.github/workflows/build-apk.yml`
- Steps: Checkout -> Set up JDK 17 -> Set up Android SDK -> Cache Gradle -> Assemble Debug & Release APKs -> Upload Artifacts.

---

## 5. Verification & Testing Plan

1. **Compilation**: Verify complete build with Gradle via `compile_applet`.
2. **Execution Test**: Execute test scripts (`cube`, `cylinder_array`, `bezier_curve`, `procedural_tree`) and verify output geometry generation.
3. **3D Viewport Verification**: Validate touch interaction, lighting, wireframe toggles, and mesh rendering.
4. **AI Generation Test**: Test Gemini prompt-to-code generation with structured error handling.
5. **CI/CD Validation**: Verify GitHub Actions workflow configuration syntax and Gradle reproducibility.
