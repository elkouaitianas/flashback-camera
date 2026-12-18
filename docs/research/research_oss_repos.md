# Flashback Camera: open-source landscape (research only)

Method note: `gh api` and direct api.github.com calls were blocked in this session ("GitHub access not enabled"). Repo facts below (license SPDX, stars, pushed_at, archived) come from the same GitHub REST `GET /repos/{owner}/{name}` and `search/repositories` endpoints, called through the Firecrawl "github-com" provider on 2026-12-18. Descriptions of features come from the API description, READMEs I read (wysaid, flashback-raw-editor) and my own background knowledge; anything not checked is marked (unverified). "License null" means GitHub's detector found no recognised license file; that is NOT the same as "free to use".

## Category 1: Android camera and GPU filter pipelines

| Project | Lang | License | Stars | Last push | Notes |
|---|---|---|---|---|---|
| wysaid/android-gpuimage-plus | C/C++/Java | MIT | 1931 | 2026-12-06 (active) | See below |
| wasabeef/android-gpuimage (cats-oss/android-gpuimage redirects here) | Java | null per API (unverified; historically Apache-2.0) | 9146 | 2022-08-03 | Basic GPUImage port |
| natario1/CameraView | Java | NOASSERTION per API (README says Apache-2.0, unverified) | 5134 | 2024-09-03 | Camera1/2 wrapper with GL filters |
| natario1/Egloo | Kotlin | MIT | 157 | 2021-09-23 | Grafika-inspired EGL/GLES helpers |
| google/grafika | Java | Apache-2.0 | 6138 | 2024-02-09, ARCHIVED | Reference code for SurfaceTexture/EGL/MediaCodec |
| android/camera-samples | Kotlin | null per API (repo files carry Apache-2.0 headers, unverified) | 5480 | 2026-11-03 | Official Camera2/CameraX samples |
| androidx/androidx (CameraX) | Kotlin/Java | Apache-2.0 | 6168 | 2026-12-18 | CameraX itself; see CameraEffect note |
| androidx/media (Media3 Transformer/Effect) | Java | Apache-2.0 | 3129 | 2026-12-18 | GL video effects, OverlayEffect-type APIs |
| MasayukiSuda/GPUVideo-android | Java | MIT | 677 | 2023-01-25 | Camera2 + MediaCodec + GL filters |
| FossifyOrg/Camera | Kotlin | GPL-3.0 | 510 | 2026-12-16 | Plain camera app, no film look |
| google/skia | C++ | BSD-3-Clause | 11099 | 2026-12-18 | Android's AGSL RuntimeShader is the Skia SkSL path |
| margelo/react-native-vision-camera | TS/Kotlin/Swift | MIT | 9690 | 2026-12-17 | Frame processors, Skia effects |
| Shopify/wcandillon react-native-skia | TS/C++ | MIT | 8812 | 2026-12-12 | Skia shaders in RN |

### 1.1 wysaid/android-gpuimage-plus (HIGH)
- URL: https://github.com/wysaid/android-gpuimage-plus. MIT, 1931 stars, active (pushed 2026-12-06), v3.x adds CameraX support (`CameraXProvider`) per README (read).
- Tech: C++ OpenGL ES filter engine + Java wrappers, text "rule strings" (`@curve`, `@adjust hsl`, `@blend overlay ...`, LUT/lookup filters), real-time `CGEFrameRenderer` for camera preview, FFmpeg-based recorder (optional), "min" image-only AAR variants, 16 KB page-size builds. Accepts custom GLSL filters via `CGEImageFilterInterface`.
- Reuse: MIT, so code may be copied or the AAR used commercially (keep notice). The optional FFmpeg-bundled AAR carries FFmpeg's LGPL/GPL obligations (unverified which build flags); use the `-min` variant (no FFmpeg).
- Limits: C++ JNI layer with its own conventions, 8-bit pipeline, own filter DSL that we would bypass, 125 MB repo (assets). Same filter chain can run on a Bitmap, but fidelity between preview (camera texture) and still capture depends on how we wire capture.
- Usefulness: HIGH as a study/reference and as a possible fast path to a real-time filter chain with LUT; MEDIUM as a long-term dependency (we likely want our own shader pipeline for halation/grain).

### 1.2 CameraX effects: CameraEffect / OverlayEffect (HIGH, architecture-relevant)
- Source: androidx/androidx (Apache-2.0). From my knowledge (unverified in this session): `androidx.camera.core.CameraEffect` lets an app supply a `SurfaceProcessor` that receives the camera frames as a Surface/SurfaceTexture and renders into the output Surface for any of PREVIEW, VIDEO_CAPTURE and IMAGE_CAPTURE targets (IMAGE_CAPTURE support is limited to JPEG-path semantics and is the newer/less mature part). `OverlayEffect` (CameraX 1.4) draws on the frames with a Canvas. Using one SurfaceProcessor for PREVIEW + IMAGE_CAPTURE is exactly the "same shader for viewfinder and photo" idea. Verify device behaviour and current limits in the CameraX release notes before committing.
- Samples: android/camera-samples (CameraX* samples); check whether a CameraEffect sample exists (unverified).

### 1.3 google/grafika (MEDIUM, archived)
- Apache-2.0, last push 2024-02-09, archived. Canonical examples: camera -> SurfaceTexture -> GLES with fragment-shader filters ("Show + capture camera"), EGL setup, MediaCodec. Good to copy patterns from (license permits). Old API (Camera1), so use as reference only. Egloo (MIT) is a maintained-style Kotlin port of those ideas but last pushed in 2021.

### 1.4 natario1/CameraView (MEDIUM)
- Real-time filters (`Filter` interface, GL), frame processing, Camera1/Camera2 engines. 5134 stars but last push 2024-09-03 and the API reports license as NOASSERTION; verify the actual LICENSE text (believed Apache-2.0, unverified) before use. Useful as a design reference for filter plumbing and capture of "filtered" snapshots (`takePictureSnapshot` captures the filtered preview, i.e. low quality; not what we want for final photos).

### 1.5 wasabeef (cats-oss) android-gpuimage (LOW-MEDIUM)
- 9146 stars, no commits since 2022-08, GitHub shows no license (historically Apache-2.0 for the Android port; verify). Many simple GPUImage-style filter classes (including a lookup/3D-LUT-ish ones, unverified). Old and CPU-copy heavy; use only as shader reference.

### 1.6 MasayukiSuda/GPUVideo-android (LOW-MEDIUM)
- MIT, 2023. Camera2 recording with GL filters plus ExoPlayer filter; relevant if video comes later, not for stills.

### 1.7 androidx/media Transformer / Effects (MEDIUM, only if video)
- Apache-2.0, very active. `GlEffect`/`GlShaderProgram`, `SingleColorLut`/`Contrast`/`HslAdjustment`, `OverlayEffect`, `RgbAdjustment`, 3D LUT effect (`SingleColorLut.createFromCube`) are all real Media3 effect classes to my knowledge (unverified in this session). Good source of clean Apache-licensed Kotlin/Java GL code for LUT upload and application.

### 1.8 Film-look Android camera apps found on GitHub (all tiny, none proven)
All are 0-4 stars, created in 2026 (many by single authors, AI-generated-looking); treat as idea sources, not dependencies. License null => all rights reserved, DO NOT COPY.
- YahiaAngelo/FilmCamera-Android: Kotlin, Jetpack Compose, MIT, 4 stars, pushed 2026-09-26. "Shoots through film emulation LUTs, rendered live with OpenGL ES shaders." The closest match to our concept and MIT, so reuse is allowed. Usefulness MEDIUM-HIGH as a reference of LUT-in-viewfinder wiring; quality unverified (clone and benchmark before trusting). https://github.com/YahiaAngelo/FilmCamera-Android
- YahiaAngelo/Film-Camera-IOS: Swift/Metal, MIT, 7 stars (iOS twin; useful for pipeline design only).
- MatheoPoyot/latent: TypeScript Expo/React Native + Skia shaders + 3D LUTs + disposable mode, MIT, 0 stars, pushed 2026-12-11. Different stack (RN), idea source for "disposable mode/develop later" UX.
- zz9331215-creator/dazz-cam: "Dazz-style Android film camera app (CameraX + live filters)", Kotlin, license null, 1 star (cannot reuse).
- erfaralabs/kroma: Kotlin, real-time film filters with grain slider and WB presets, license null (cannot reuse).
- Jonathansakafu/filmera, najmul-haque-talukder/lumora: Kotlin, license null (cannot reuse).
- dferrandizmont/diapo: Flutter/Dart, "film camera with live viewfinder, rolls that develop and a disposable camera", GPL-3.0 (idea source only; GPL).
- benny-18/partycam: Flutter, GPL-3.0, disposable look.
- Others found but irrelevant/spam: ianhb/disposeablecamera (2015, rough), "Oldroll Mod APK" review repos (avoid).
- Not found via GitHub search: any mature open-source Dazz/Huji/Kodak-style Android camera. The commercial apps (Dazz, Huji, etc.) are closed source. That itself is a finding: there is no strong OSS competitor/base to fork.
- Open Camera (SourceForge, GPL-3.0, from my knowledge, unverified here) and Fossify Camera (GPL-3.0, verified) are good "serious camera" references (Camera2 flow, RAW/DNG, focus handling) but GPL, so read-only inspiration.

## Category 2: Film emulation, LUTs, grain, color science

| Project | Lang | License | Stars | Last push |
|---|---|---|---|---|
| andreavolpato/spektrafilm (was "agx-emulsion") | Python | GPL-3.0 | 2683 | 2026-07-14 |
| darktable-org/darktable | C | GPL-3.0 | 13645 | 2026-12-18 |
| aurelienpierreeng/ansel | C | GPL-3.0 | 1070 | 2026-12-17 |
| RawTherapee/RawTherapee | C++ | GPL-3.0 | 4342 | 2026-11-29 |
| CarVac/filmulator-gui | C++ | NOASSERTION (check LICENSE; believed GPL-3, unverified) | 783 | 2026-12-05 |
| GreycLab/gmic | C++ | NOASSERTION (CeCILL family; unverified) | 254 (mirror) | 2026-12-18 |
| JanLohse/spectral_film_lut | Python | MIT | 144 | 2026-12-17 |
| colour-science/colour | Python | BSD-3-Clause | 2720 | 2026-12-17 |
| AcademySoftwareFoundation/OpenColorIO | C++ | BSD-3-Clause | 2164 | 2026-12-11 |
| AcademySoftwareFoundation/OpenImageIO | C++ | Apache-2.0 | 2428 | 2026-12-16 |
| alasdairnewson/film_grain_rendering_gpu | C++/CUDA | null (code from IPOL; license unverified) | 60 | 2020-11-11 |
| mattdesl/glsl-film-grain | GLSL/JS | MIT | 212 | 2016-03-11 |
| patriciogonzalezvivo/lygia | GLSL etc. | NOASSERTION (custom "Prosperity/commercial" style dual license; check) | 3601 | 2026-10-24 |
| sguyader/FilmSim | HaldCLUT presets | CC0-1.0 | 5 | 2017-06-06 |
| MokshC/Film-Emulation-LUTs | LUTs | MPL-2.0 | 0 | 2026-08-21 |
| Mark-Rouleau/Film-Emulations | Python/LUTs | MIT code, CC BY-NC 4.0 LUT content | 1 | 2026-12-17 |
| peterskotte123/filmlab-resolve | Python | GPL-3.0 (built on spektrafilm) | 2 | 2026-10-24 |
| artzox/Film-Standalone | HLSL (ReShade) | NOASSERTION | 10 | 2026-10-14 |
| dddfault/NativeEnhancer-FE | HLSL | MIT | 5 | 2022-09-24 |
| libvips/libvips | C | LGPL-2.1 | 11900 | 2026-12-18 |
| LibRaw/LibRaw | C++ | NOASSERTION (LGPL-2.1 / CDDL-1.0 dual, unverified) | 1652 | 2026-12-15 |

### 2.1 andreavolpato/spektrafilm (HIGH as science, but GPL)
- Renamed from "agx-emulsion" (the old name 404s in the API; the repo is now spektrafilm). "Spectral simulation of analog photography processes", Python, GPL-3.0, 2683 stars, pushed 2026-07-14. Physically based negative/print chain with spectral dye densities, stock datasheets, grain, couplers (README not read; feature list from description and from the derivative repo filmlab-resolve: Vision3 negative to print, push/pull, interlayer effects, bleach bypass, halation, HDR).
- Reuse: GPL-3.0, so NO code in a closed-source app. Concept/measurements-based approach is not copyrightable, but data tables (stock curves) may carry their own terms: check data provenance. Use as an OFFLINE LUT generator/reference: bake its output to 3D LUTs for our own use only after confirming that outputs are not encumbered (legal review needed; generated data from GPL software is usually not GPL, but be careful if bundled data files are copied).
- Usefulness: HIGH to define "ground truth" looks (Portra, Gold, Ultramax, Superia stocks) and compare our real-time shader against it.

### 2.2 JanLohse/spectral_film_lut (HIGH, MIT)
- MIT, Python, pushed 2026-12-17, "Generate LUT for film emulation based on film datasheets." Directly usable (MIT) as an offline LUT bake pipeline for 3D LUTs per stock. Check datasheet-derived data files' own terms (manufacturer datasheets are facts, but verify). Usefulness HIGH for producing our own LUTs with a clear license. (Also forks: tomgillet1976/spectral_film_lut, no license, ignore.)

### 2.3 RawTherapee Film Simulation Collection (Pat David, HaldCLUT) (MEDIUM, license red flag)
- Pat David's collection (rawtherapee.com/shared/HaldCLUT.zip, ~400 MB of "real film" HaldCLUTs; also in G'MIC "Simulate Film", 1100+ CLUTs). A forum post quoting the collection's README states: "RawTherapee Film Simulation Collection 2015-09-20, distributed under Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)" (from a Blackmagic forum quote, so secondary evidence; verify in the zip). Derivative repo Jack4B/Retro-Film-LUTs repeats CC BY-SA 4.0.
- CC BY-SA allows commercial use, but ShareAlike means adaptations of the LUTs (e.g. baked/resampled/merged variants) must be released under CC BY-SA, and attribution is required. Whether shipping LUTs inside an app binary triggers share-alike for the app is legally unsettled; keep LUTs as separate assets with attribution, and get legal advice. Safer: generate own LUTs (2.2) or hand-grade.
- Also note: many of those LUTs are derived from users' own Kodak/Fuji/Lightroom/VSCO-like looks; provenance is mixed. sguyader/FilmSim (CC0-1.0, only 5 stars, pp3 + HaldCLUT presets) has a cleaner license for the repo but its LUT provenance is derived from Pat David's collection (unverified).

### 2.4 Darktable / Ansel / RawTherapee / Filmulator / G'MIC (concept source, GPL)
- darktable (GPL-3.0): filmic rgb, sigmoid, negadoctor (colour negative inversion) modules are the best open documentation of film-like tone mapping; also lut3d module. Read code/docs for algorithm ideas (e.g. filmic/sigmoid curves), do not copy.
- Ansel (GPL-3.0 fork of darktable by A. Pierre): same.
- RawTherapee (GPL-3.0): Film Simulation tool uses HaldCLUT; good for LUT application math (tetrahedral/trilinear interpolation).
- Filmulator (license NOASSERTION; believed GPL-3.0, unverified): simulates film development (diffusion, halation-like tone behaviour) in a RAW editor; algorithm worth reading, license blocks copy.
- G'MIC (CeCILL, GPL-compatible copyleft-ish, unverified): "Simulate film" filters and color presets (1100+). Code reuse blocked for closed apps; CLUT data has own licenses (many CC BY-SA via Pat David).

### 2.5 Film grain
- Newson et al., "Realistic Film Grain Rendering" (IPOL 2017, https://www.ipol.im/pub/art/2017/192/): physically based Boolean-model grain, CPU and GPU (CUDA) implementations. alasdairnewson/film_grain_rendering_gpu: C++/CUDA, license not shown by GitHub (README says IPOL licence; IPOL code is usually under a free license but check; unverified), last push 2020. Too heavy for per-frame live use on mobile as is, but the paper's idea (grain size/variance dependent on luminance, Poisson-like response) can inform a cheap procedural grain shader, and it can pre-generate grain textures/tiles.
- mattdesl/glsl-film-grain (MIT, 2016): small natural-looking GLSL noise grain; trivially portable to GLES. USEFUL as a baseline.
- Other grain-shader sources (Shadertoy snippets, ReShade film shaders such as dddfault/NativeEnhancer-FE MIT, artzox/Film-Standalone unlicensed): ideas only; Shadertoy code is by default CC BY-NC-SA 3.0 unless the author states otherwise (from my knowledge, unverified), so do not paste it.
- "Halation shader": found only ReShade/Resolve variants (Film-Standalone: license NOASSERTION; filmlab-resolve: GPL). Halation is simple enough (threshold bright areas, blur, tint red/orange, add) to implement ourselves.

### 2.6 Color science and infrastructure
- colour-science/colour (BSD-3-Clause, Python): reference for spectral data, color spaces, CAT, LUT IO (offline tooling, ground truth). Usable.
- OpenColorIO (BSD-3-Clause, C++): LUT formats/GPU shader generation (it can emit GLSL for transforms). Heavy for mobile; use as an offline authoring tool, and read its GLSL generation for 3D-LUT sampling correctness.
- OpenImageIO (Apache-2.0): offline tooling, not for the app.
- LUT contents to AVOID: Mark-Rouleau/Film-Emulations (CC BY-NC 4.0 content) and any "free LUT pack" with no license (DocM88/Free-Lut-Pack: license null, DO NOT USE). sjclijie/grmod-origin-luts: CC BY-SA/MIT mixed (Ricoh GR recipes, not Kodak-targeted).
- MokshC/Film-Emulation-LUTs (MPL-2.0): LUTs "made from RawTherapee provided characterizations", i.e. derivative of the CC BY-SA collection; license stacking conflict, verify before using.
- Fuji recipe LUT converters (sohan-shingade/fujiLUT, no license) just convert settings; ignore.

### 2.7 The reference repo: lofilogic/flashback-raw-editor (GPL-3.0)
- GPL-3.0 (verified from API and README), Python (PySide6 UI, wgpu image pipeline with numpy fallback, rawpy/OpenCV/numba topics), 38 stars, pushed 2026-10-27. A RAW editor for the commercial "Flashback One35" camera, with "vibes" (Disposable, Point & Shoot, Rangefinder, Monochrome) implemented as film recipes: colour pipeline + halation + bloom + grain + softness + vignette; README says "not affiliated with Flashback".
- RED FLAG for us: GPL-3.0 means we can study the architecture (docs/ARCHITECTURE.md exists) and re-derive our own implementations, but cannot paste its code, shaders or parameter tables into a closed-source app. Parameter tables/shader constants are copyrightable expression to a degree; clean-room rewrite is the safe route. Also "Flashback" is an existing commercial brand/app (joinflashback.co; Play Store id co.joinflashback.android): our product name "Flashback Camera" may collide with an existing trademark (not a licensing issue, but flag for product).

## Category 3: Android image-processing and computational photography

| Project | Lang | License | Stars | Last push |
|---|---|---|---|---|
| eszdman/PhotonCamera | Java/GLSL/Vulkan | GPL-3.0 | 1163 | 2026-12-18 |
| timothybrooks/hdr-plus | C++ (Halide) | MIT | 673 | 2026-01-13 |
| halide/Halide | C++ | NOASSERTION (MIT-style per my knowledge, unverified) | 6660 | 2026-12-18 |
| android/renderscript-intrinsics-replacement-toolkit | C++/asm | Apache-2.0 | 386 | 2023-10-10, ARCHIVED |
| KhronosGroup/Vulkan-Samples | C++ | Apache-2.0 | 5440 | 2026-12-14 |

- eszdman/PhotonCamera (GPL-3.0): "Android Camera that uses Enhanced image processing"; topics camera2-api, computational-photography, vulkan, gpu-acceleration. Most complete OSS Camera2 RAW pipeline (multi-frame merge, own demosaic/tone map, GLSL/Vulkan-ish shaders). Great reference for the capture-side RAW workflow and for how a still is processed on GPU after capture; GPL, so reference only. Usefulness HIGH as reading material, LOW as reuse.
- timothybrooks/hdr-plus (MIT): Halide implementation of Google's HDR+ burst merge. Reusable license-wise, but Halide AOT-for-Android integration is nontrivial; relevant only if we want burst noise reduction for night/flash shots. MEDIUM-LOW for MVP.
- Halide: language/compiler for fast image pipelines, can generate ARM/Android code AOT (note: GitHub reports NOASSERTION; the LICENSE is believed MIT-style, verify). MEDIUM, only if we outgrow GLSL for the final-photo pipeline.
- renderscript-intrinsics-replacement-toolkit (Apache-2.0, ARCHIVED 2023): CPU NEON replacements for RenderScript blur/LUT3D/colormatrix/convolve intrinsics (`Toolkit.blur`, `lut3d`, `colorMatrix`, from my knowledge). RenderScript is deprecated; this toolkit provides a CPU-side 3D-LUT apply (`lut3d`) usable for the STILL path if a GPU path is not desired. MEDIUM; archived but Apache-2.0 so copyable.
- Vulkan-Samples (Apache-2.0): Vulkan compute reference; relevant only if choosing Vulkan over OpenGL ES. LOW-MEDIUM for MVP.
- Skia/AGSL: Android 13+ `RuntimeShader` (AGSL) can run shader code on Compose/Canvas; google/skia BSD-3-Clause. Could apply a film shader to a bitmap/Compose surface, but not the camera preview texture path directly (unverified details). MEDIUM as the "Compose-native" alternative.
- React Native route (margelo/react-native-vision-camera MIT, Shopify/react-native-skia MIT): "frame processor + Skia shader" is a real real-time filter approach, but adds RN overhead and still-photo path is separate; LOW for a native Kotlin app.

## Category 4: RAW / DNG on Android
- Camera2 `DngCreator` is built into the Android framework (no library needed): writes DNG from `RAW_SENSOR` images plus `CaptureResult`/`CameraCharacteristics`. Exactly what PhotonCamera relies on for RAW.
- LibRaw (dual license LGPL-2.1/CDDL-1.0 believed; GitHub reports NOASSERTION; verify) is the standard RAW decoder; usable via JNI if we ever decode third-party RAWs. Not needed for in-app capture.
- libvips (LGPL-2.1): server-side/offline use, low relevance.
- Open-source Android DNG helper libs: none confirmed in this session (not searched exhaustively; mark as gap).
- The reference repo (flashback-raw-editor) uses rawpy (a LibRaw wrapper) on desktop; irrelevant for Android capture.

## Top 10 most useful (ranked)
1. YahiaAngelo/FilmCamera-Android (MIT): closest functional match (live LUT via OpenGL ES, Kotlin/Compose). Verify quality; small but license-clean reference/possible start.
2. wysaid/android-gpuimage-plus (MIT): mature real-time GL filter engine with CameraX provider, LUT/curve/blend filters.
3. androidx CameraX (CameraEffect/OverlayEffect/SurfaceProcessor) in androidx/androidx (Apache-2.0): preferred capture API, same shader for preview and capture.
4. JanLohse/spectral_film_lut (MIT): offline generator for per-stock 3D LUTs with clean license.
5. andreavolpato/spektrafilm (GPL-3.0, offline/reference only): ground-truth spectral film simulation to calibrate looks.
6. eszdman/PhotonCamera (GPL-3.0, reference only): complete Camera2 RAW + GPU pipeline architecture.
7. google/grafika (Apache-2.0, archived) + natario1/Egloo (MIT): EGL/SurfaceTexture patterns, copyable.
8. androidx/media Transformer effects (Apache-2.0): LUT and GL effect code, relevant for video and as clean GL reference.
9. mattdesl/glsl-film-grain (MIT) + Newson IPOL paper: starting points for grain.
10. colour-science/colour (BSD-3) + OpenColorIO (BSD-3): offline color pipeline/LUT tooling.
Honourable mentions: darktable/Ansel/RawTherapee (algorithm study), android/renderscript-intrinsics-replacement-toolkit (CPU 3D-LUT for still path), Halide.

## License red flags
- GPL-3.0 (cannot be linked or copied into a closed-source commercial app): lofilogic/flashback-raw-editor (the reference repo itself), spektrafilm, darktable, Ansel, RawTherapee, PhotonCamera, FossifyOrg/Camera, filmlab-resolve, diapo, partycam. Study only; clean-room reimplement. Open Camera is GPL-3.0 (from memory, unverified).
- Unclear / NOASSERTION: CameraView (check LICENSE), Filmulator (check), G'MIC (CeCILL, check), LygIA (custom license, check before use), Halide (check), LibRaw (dual LGPL/CDDL, check), Film-Standalone.
- No license (= all rights reserved, cannot reuse): dazz-cam, filmera, lumora, kroma, FilmLab (dwnickerson), Free-Lut-Pack, fujiLUT, film_grain_rendering_gpu (verify via IPOL page), wasabeef/android-gpuimage (GitHub shows none; historically Apache-2.0).
- CC BY-NC (non-commercial): Mark-Rouleau/Film-Emulations LUT content. Do not ship.
- CC BY-SA 4.0 (attribution + share-alike): Pat David RawTherapee/G'MIC HaldCLUT collection and derivatives (Retro-Film-LUTs, likely MokshC LUTs although it declares MPL-2.0, which is inconsistent). Commercial use allowed but share-alike scope on app bundling needs legal review; prefer our own LUTs.
- Shadertoy and many blog snippets default to CC BY-NC-SA: do not paste (unverified general rule).
- FFmpeg (bundled in wysaid full AAR) brings LGPL/GPL obligations; use the "-min" artifact.
- Trademark: "Flashback" is a commercial camera app and brand; "Kodak", "Portra", "Gold", "Ultramax", "Fujifilm Superia" are trademarks. Use evocative names ("Warm Gold 200 look") or get legal review; do not use Kodak/Fuji logos.
- Also: film-stock "look" data derived from manufacturer datasheets is generally factual, but verify datasheet redistribution terms.

## Gaps and unverified items
- GitHub API through `gh` was unavailable; data via Firecrawl github-com provider (same REST fields). No clones or code reading were possible, so shader quality of all candidates is unverified.
- Not covered in depth: Open Camera details, Shadertoy film shaders, real-time performance benchmarks, DNG helper libs, Google "Camera Extensions"/Ultra HDR APIs.
