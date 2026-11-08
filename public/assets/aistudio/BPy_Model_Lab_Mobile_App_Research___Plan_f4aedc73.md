# BPy Model Lab: Mobile App Research & Plan

*Android Blender (bpy) ko apne app mein add karne ki poori research, plan aur risks*

---

## 1. Project ka summary

**BPy Model Lab** ek Blender Python (`bpy`) workbench hai jisme script likh kar ya AI se generate karke Blender mein chalate hain, aur GLB / STL / BLEND / FBX / OBJ files milti hain, 3D preview ke saath.

**Abhi ka structure (zip se):**

- **API server** (Express + TypeScript): Blender script chalana, model import, AI script assistant (user ki `ANTHROPIC_API_KEY` se), aur Roblox Open Cloud upload.
- **Frontend** (React + Vite): script editor, model viewer, import panel, script library, AI panel, Roblox panel.
- **"Prepare for Roblox"** export pipeline aur ek Studio plugin (`roblox-plugin/BPyModelLab.server.lua`).
- Haal hi mein **Animation feature** add kiya gaya hai.

**Aapka goal:**

- Isko **sirf phone users** ke liye banana (PC users seedha Blender use karte hain, unhe ye nahi chahiye).
- **100% free aur open source**, GitHub par.
- Sirf Blender ka **scripting feature** chahiye, Blender ka UI nahi.
- App **har tarah ke device par** chale, kyunki aapne dekha ki Blender ka GUI Mali devices par kharab render hota hai.

---

## 2. Aapne jo test kiya (confirmed)

- Aapne community ke Android Blender port ka **Lite APK** use kiya (`blenderandroid.github.io`, GitHub: `simfeo/blender`, release `android-alpha-4`).
- Us app ke **Scripting tab** mein `bpy` scripts **perfectly chalti hain**.
- Aapne **FBX aur GLB/glTF export** kiye aur online viewer mein kholi, **GLB sahi khuli**.
- **Problem jo aapne dekhi:** app kaafi laggy hai, kyunki poora Blender mobile par chal raha hai. Ek **Mali device par** (bina achhe Vulkan version ke) UI aur models **aadhe visible, aadhe invisible** (lines jaise glitch) dikhte the.
- Is se pata chalta hai ki **engine (scripting + export) kaam karta hai**, aur dikkat Blender ke **GUI/GPU rendering** mein hai.

**Aapka sahi point:** hamein Blender ki screen nahi chahiye. Android ko script chalane mein kuch seconds lagte hain, aur agar Android beech mein app ko kill kare to dobara run kar sakte hain. Isliye long background running ka concern is project mein zaroori nahi hai.

---

## 3. Research: Android Blender port (simfeo/blender)

**Kya hai ye:** Blender ka unofficial fork (`android` branch), **Blender 5.3.0 Alpha**, **arm64 + Vulkan** ke liye. Official Blender Foundation se affiliated nahi.

**Release notes se facts:**

- Android **12 ya naya** chahiye, sirf **arm64** (32-bit nahi).
- **Vulkan driver zaroori hai**, OpenGL fallback nahi hai. (Isi wajah se aapke Mali device par glitch aaya.)
- Do builds hain:
  - **blender-lite.apk**: modelling, sculpting, animation, **Python aur add-ons: yes**. Alpha 1 mein \~115 MB, alpha 3 mein \~193 MB.
  - **blender-full.apk**: Cycles, video (FFmpeg), USD/Alembic/OpenVDB/MaterialX, LLVM. Alpha 1 mein \~166 MB, alpha 3 mein \~272 MB.
- Release notes ka suggestion: mid-range hardware ke liye **Lite** use karo.
- UI Blender ka **desktop UI** hai (touch aur stylus se).
- Tested devices (README): Galaxy Tab S7 FE (Adreno 642L, Vulkan 1.1) aur Galaxy S22 Ultra (Xclipse 920, Vulkan 1.3).
- Startup ka sab output `Download/blender-startup.log` mein likha jata hai (bug report ke liye kaam aata hai).
- Parallel community fork: **Wanderson-Magalhaes/blender\_for\_android** (Galaxy S24 Ultra par bana). Uska `ANDROID_AI_GUIDE.md` build ke traps aur ADB se device chalane ka tareeka batata hai.

**Known issues (release notes se):**

- **Online Essentials asset library kaam nahi karti.** Wo alag process se download karti hai, aur Android mein **named semaphores nahi hote**, isliye Python ka `multiprocessing` kaam nahi karta. *Hamari scripts mein `multiprocessing` use nahi karna chahiye.*
- Android RAM kam hone par app ko kill kar sakta hai.
- Blender ko pehle Android par usable **temp directory** nahi milti thi (fix ke taur par alag temp path chahiye).

**Build ke baare mein:**

- **Alpha 2 se** port apni dependencies khud nahi banata. Wo Blender project ka diya hua **prebuilt Android library set** use karta hai, ek submodule ke roop mein.
- **NDK r30 ya naya** zaroori hai (purane NDK se APK install ho jata hai par start hote hi crash karta hai).
- Pehle ke spec mein dependencies ko "sabse mushkil hissa" bataya gaya tha. Naye release notes ke hisaab se ab ye kaam kaafi kam ho gaya hai.

**Port ke design ke notes (`ANDROID_PORT_SPEC.md`):**

- Android par **event loop ulta** hai: platform har frame par Blender ko call karta hai (`WM_main_loop_body`), Blender ka apna loop nahi hota. Entry `android_main` (NativeActivity) se hoti hai.
- Graphics ke liye `GHOST_ContextVK` ko Android surface (`VK_KHR_android_surface`) support diya gaya hai. Spec mein ye bhi likha hai ki `GHOST_ContextVK` pehle se headless platform ko abstract karta hai.
- Touch ko Blender ke maujooda trackpad/button events mein map kiya gaya hai.
- License: Blender GPL hai (releases mein GPL-2.0-or-later likha hai, upstream README mein GPL v3). Exact license text apni final release se pehle ek baar check kar lena.

---

## 4. Research: `bpy` ko app mein kaise add karein

**Sabse zaroori finding:** Blender ko **Python module** ke roop mein build kiya ja sakta hai (`WITH_PYTHON_MODULE=ON`). Isse executable ki jagah **`bpy.so`** banta hai, jise koi bhi Python `import bpy` karke use kar sakta hai.

- Ye **officially supported nahi** hai (Blender.org ise releases ke saath distribute nahi karta), lekin ye ek build option hai jo aap apne use ke liye enable kar sakte ho.
- Docs ke mutabiq `bpy` module ka use **background mode** (`blender --background --python script.py`) jaisa hai. Yaani **GPU aur window ki zaroorat nahi**, aur GPU preview render jaise features nahi milte. *Hamare liye yahi chahiye*, kyunki isse Vulkan/Mali wali problem sidha bypass ho sakti hai.
- **Python version ka match zaroori hai:** jis Python version se `bpy.so` build hua, usi version ka Python use karna padega.
- Build desktop par `make bpy` ya `cmake -C build_files/cmake/config/bpy_module.cmake ...` se hota hai. Output mein `bpy.so` ke saath Blender ka **data folder** (scripts, datafiles) bhi chahiye hota hai, aur wo module ke relative location par hona chahiye.
- Module import karne par Blender ke normal signal handlers initialize nahi hote.

**Android par Python host karne ke 2 tareeke:**

| Tareeka | Fayda | Risk |
| --- | --- | --- |
| **Chaquopy** (Python 3.13, Apache 2.0, Maven Central) | Ready-made Python runtime, Kotlin/Java se aasan integration | `bpy.so` ka Python version Chaquopy se match hona chahiye. Blender 5.3 kaunsa Python use karta hai, ye maine verify nahi kiya |
| **Blender ka apna bundled Python** (jaise simfeo ka APK karta hai) | Version mismatch nahi hota | JNI/native glue khud likhni padegi |

**Fallback:** Blender ka executable `-b --python script.py` ke saath subprocess ki tarah chalana. Android mein ye tab hi hota hai jab binary `jniLibs` mein pack ho. Ye tabhi mumkin hai jab port executable build kare (abhi ye NativeActivity ke roop mein bana hai).

---

## 5. Research: Roblox upload (Model vs MeshPart)

- Aapka project upload mein `assetType: "Model"` use karta hai, isliye assets **Models & Packages** tab mein dikhte hain (screenshot mein "BPy Model", "MilkBottle", "Barn", "Pauua" ke saath).
- Model asset ke **andar MeshPart hi hota hai**, aur har MeshPart ka apna `MeshId` hota hai. `InsertService:LoadAsset` se insert karne par MeshPart hi milta hai.
- **Meshes tab** standalone mesh assets ke liye hai, jo Studio ke Asset Manager ya Bulk Import se banti hain. Open Cloud API se standalone Mesh upload abhi seedha support hota hai ya nahi, ye maine verify nahi kiya (Roblox API badalta rehta hai). Docs mein ek baar check kar lena.
- **Options:** (1) Model hi use karo (sabse aasaan), (2) "Copy MeshId" button jodo jo model load karke andar ke `MeshPart.MeshId` nikale, (3) Studio Bulk Import se Meshes tab mein daalo.

---

## 6. Architecture (phone-only app)

```
Phone app (Kotlin + WebView / Capacitor)
 ├─ UI: React build (editor, library, panels)
 ├─ 3D viewer: three.js (WebGL, har device par chalta hai)
 ├─ AI: user ki apni API key se direct call
 ├─ Roblox upload: Capacitor native HTTP (CORS ka masla nahi)
 └─ Engine: Python + bpy (headless, bina GUI)
       script chalao -> GLB / FBX / OBJ / STL wapas
```

**Server ka kaam badalna padega:** abhi ka Node/Express server phone par nahi chalega. Uske kaam (script run, import, export, Roblox upload) Python ya Kotlin mein dobara likhne honge.

**Cost:** server nahi hai, to hosting cost **₹0**. AI ka bill user ki apni key par aata hai.

---

## 7. Plan (milestones)

**Milestone 0 (sabse zaroori, pehle ye):** ek khaali test app jo sirf ye chalaye:

```python
import bpy
print(bpy.app.version_string)
bpy.ops.mesh.primitive_cube_add()
bpy.ops.export_scene.gltf(filepath="cube.glb")
```

Agar ye pass ho gaya, to poora plan realistic hai. Fail hua to hum jaan jayenge ki dikkat kahan hai (module build, Python version, ya data folder).

**Milestone 1:** simfeo ka fork lo, GitHub Actions par NDK r30+ ke saath `bpy` module build karo (`bpy_module.cmake`), aur `bpy.so` + data folder nikalo.

**Milestone 2:** Python host chuno (Chaquopy ya bundled Python) aur Milestone 0 ka test app phone par chalao.

**Milestone 3:** Server ke kaam (run script, export, import) ko Python/Kotlin API mein badlo, aur UI ko WebView mein jodo.

**Milestone 4:** AI, Roblox upload (native HTTP), script library, aur animation feature mobile layout ke saath jodo.

**Milestone 5:** GitHub par open source release (LICENSE, README, build instructions).

**Pehle ek chhota prototype (build ke bina):** Lite APK ke andar ek add-on chalao jo `localhost` par server khole, taaki script bhejne ka flow test ho. Ye sirf flow ka sabut hoga, final solution nahi, kyunki Blender ka GUI abhi bhi start hota hai.

---

## 8. Risks aur jo abhi verify nahi hua

**Verify nahi hua (research mein source nahi khula ya docs mein nahi mila):**

- Kya simfeo ke fork mein `WITH_PYTHON_MODULE` Android ke liye cross-compile hota hai? (`BUILDING.md` aur source maine padhe nahi.)
- Blender 5.3 ka Python version kya hai, aur wo Chaquopy ke 3.13 se match karta hai ya nahi.
- Kya `-b` mode is port mein bina changes ke chalta hai.
- Lite build mein Draco-compressed glTF import/export support hai ya nahi.
- Roblox Open Cloud se standalone Mesh upload ho sakta hai ya nahi.

**Known risks:**

- Ye port **alpha** hai, kuch cheezein toot sakti hain.
- Build bhaari hai (NDK, lambe build times). Practical tareeka hai **GitHub Actions** par build karna.
- APK size bada hoga (\~115-190 MB, trim karne ki koshish karni hogi).
- Sirf **arm64, Android 12+**.
- `multiprocessing` aur network-based Blender features (Online Essentials) kaam nahi karenge.
- Temp directory ko app ke cache folder par set karna padega.
- **GPL:** Blender bundle karne par app GPL-compatible rakhna padega. Aap open source karna hi chahte ho, to ye problem nahi hai.

---

## 9. Features jo baad mein add ho sakte hain

- **Animation:** timeline scrubber, animation templates (walk, spin, bounce), AI animation prompts, per-clip export.
- **Roblox:** model validator (triangle count, scale, non-manifold), auto LOD, "Copy MeshId" button.
- **Quality of life:** run history, material/texture editor, batch convert, project save.

---

## 10. Useful links

- Android Blender website: `blenderandroid.github.io`
- Port repo: `github.com/simfeo/blender` (branch `android`)
- Releases: `github.com/simfeo/blender/releases`
- Community fork: `github.com/Wanderson-Magalhaes/blender_for_android`
- Blender as a Python module (docs): `developer.blender.org/docs/handbook/building_blender/python_module/`
- `bpy` module API notes: `docs.blender.org/api/current/info_advanced_blender_as_bpy.html`
- Chaquopy (Python for Android): Maven Central `com.chaquo.python`
