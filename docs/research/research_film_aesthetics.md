# Flashback Camera - Film / Disposable Aesthetics Research and Image-Processing Spec

Evidence tags: [V] = verified from a source fetched in this session; [K] = established domain knowledge / community consensus, not verified here; [E] = engineering starting value to be tuned by eye (not a measurement). All numeric pipeline parameters in section 5 are [E].

## 0. Verification summary (what the searches actually showed)

| Claim | Status | Source |
|---|---|---|
| Kodak current datasheets (Portra 400 E-4050, Gold 200 E-7022, Ultramax 400) no longer publish RMS granularity; they use "Print Grain Index" (diffuse print illumination), explicitly NOT comparable to RMS | [V] | https://www.freestylephoto.com/static/pdf/product_pdf/kodak/e4050_Kodak_Portra_400.pdf ; https://www.kodakprofessional.com/sites/default/files/wysiwyg/pro/resources/E7022%20Gold%20tech%20sheet.pdf ; https://manualzz.com/doc/2672126/kodak-ultra-max-400-datasheet |
| Portra 400 datasheet gives diffuse-density guidance for skin (forehead ~1.08-1.18 light skin, ~0.93-1.03 dark skin) | [V] | E-4050 link above |
| Older (2007) Gold 100/200 sheet had RMS curves; numbers not seen in snippets | [V partial] | https://www.macodirect.de/media/pdf/84/ea/4e/KG2001P_Datenblatt_d.pdf |
| Fuji Superia X-TRA 400 has "4th Color Layer" and "Super Fine-Sigma grain" | [V] | Fuji Japan bulletin via https://archive.org/download/manualsonline-id-53ae5aa5-2c2a-af64-4959-c7d919fe73bf/53ae5aa5-2c2a-af64-4959-c7d919fe73bf.pdf |
| Fujifilm regional pages cite "RMS 8" for X-TRA 400 but text looks attached to slide films: treat as UNVERIFIED | [V] | https://www.fujifilm.com/uk/en/consumer/films/negative-and-reversal |
| FunSaver: ~30 mm f/10 plastic lens (reported as two aspherical plastic elements), ~1/100 s, fixed focus, flash on/off only, film mostly ISO 800 ("Kodak MAX"); some listings say Gold 400 inside. The M38 is a different camera (31 mm f/10, ~1/120) | [V, conflicting] | https://www.digitalcameraworld.com/reviews/kodak-funsaver-single-use-camera-review ; https://www.uniquephoto.com/community/qa/what-are-the-kodak-funsavers-shutter-speed-aperture-and-focal-length ; https://www.adorama.com/kkfs35l.html |
| FUN SAVER is a Kodak Alaris mark (per Justia records); KODAK word mark (Eastman Kodak Co.); Alaris holds perpetual license for still film and sub-brands. PORTRA/GOLD/ULTRAMAX registrations NOT confirmed in results | [V partial] | https://trademark.justia.com/owners/kodak-alaris-inc-2732791 ; https://trademarks.justia.com/owners/eastman-kodak-company-2486945/page2 ; https://www.kodak.com/en/company/page/brand-licensing |
| VSCO film pages carry a nominative-use disclaimer ("marks owned by respective holders, used for descriptive purposes only"); VSCO codes map to stocks (e.g. KP2 = Portra 160NC, IH5 = Ilford HP5); "KP4" not found | [V] | https://www.vsco.co/features/film-filters |
| Dehancer advertises "Kodak Portra 400" etc. by name in its App Store listing; disclaimer not seen | [V] | https://apps.apple.com/zm/app/id6443648413?l=en-gb |
| Frontier vs Noritsu scanner look | NOT verified by search; section 3 is community knowledge [K] | - |
| Dazz Cam / Huji / FiMO / NOMO / Lapse / RNI naming | NOT verified (search returned nothing); marked [K] | - |

Important correction for the team: the brief's idea of citing "RMS granularity from datasheets" cannot be done for current Kodak stocks. Historic values (older sheets, e.g. Portra 400NC/VC ~ RMS 4-5 at the old scale, Gold 200 ~ 4-5-ish, Ultramax/Gold 400 ~ 5-6-ish, Superia 400-class ~ 4-5-ish with Fuji's different Sigma-based scale) are [K] and low confidence; use them only for ranking (200 < 400 < 800), not as absolute inputs.

## 1. Per-stock / per-camera look

Legend: H = hue shift tendency, S = saturation, C = contrast.

| Item | Color rendition | Curve / latitude | Shadows | Skin | WB behaviour | Grain | Notes |
|---|---|---|---|---|---|---|---|
| Kodak FunSaver-type disposable (800 or 400 film inside) [V specs, K look] | Warm, slightly magenta-yellow bias; saturated reds/yellows; greens yellowish-olive; blues slightly cyan/teal when lab-corrected | Short, steep S; very forgiving highlights (negative), but fixed exposure -> frequent under-exposure indoors/shade; flash scenes bright centre, dark BG | Under-exposed frames: noisy, green/blue cast, crushed + grainy; lab "lifts" to milky grey | Flash makes skin pale/pinkish, shiny, flat | Daylight-balanced film; tungsten rooms -> orange; flash (~5500K) fixes only subject | Strong, visible, ISO 800 class; coarse in shadows | Lens/flash dominate the signature (see 2, 3) |
| Kodak Gold 200 [K] | Warm golden cast across the whole frame; yellows/oranges rich, greens warm/yellowish, blues slightly muted/teal, reds strong | Moderate contrast, high saturation; good latitude, shoulder soft | Slightly warm/neutral-lifted; mild cyan-ish in deep shadow when scanned | Warm, healthy, slightly orange-yellow | Daylight balanced; "golden hour everywhere" | Fine-medium (ISO 200) | Datasheet: E-7022 [V link]; Print Grain Index not RMS [V] |
| Kodak Portra 400 [K, partly V] | Natural, muted-pastel; skin hue-accurate, slightly peachy-warm; greens muted olive, blues soft | Low-medium contrast, very wide latitude, very smooth highlight roll-off, tolerates +2 stops | Lifted, soft; neutral-warm; little color crossover | Best-in-class: smooth, low-saturation peach | Daylight; handles mixed light better | Finest grain of the 400 class (datasheet claims it) [V snippet] | Skin density guidance in E-4050 [V] |
| Kodak Ultramax 400 [K] | Punchy: saturated reds/yellows/blues, warm bias, slightly magenta-red skin push | Higher contrast, consumer "pop" | Dense, grainier shadows; slight cool/green in under-exposure | Warm, can look a bit red | Daylight | Medium (consumer 400) | Sold as the 'consumer 400' sibling of Gold |
| Fujifilm Superia 400 / X-TRA 400 [V 4th layer; K look] | Cooler/greener: green and cyan emphasised, blues vivid, reds slightly cool-pink/magenta, "Fuji green" shadows; 4th (cyan-sensitive) layer improves accuracy of cyan-teal and some red/orange and gives greens/teals a distinct separation | Medium contrast, good latitude | Green/cyan tinted shadows (film + Frontier scan) | Slightly pink/cool, sometimes magenta-ish | Daylight; fluorescent -> notably green | Fine for 400 ("Super Fine-Sigma") [V] | Treat "RMS 8" claim as unverified [V] |
| Kodak ColorPlus 200 [K] | Like a warmer, lower-grade Gold: strong warm/yellow bias, saturated reds, muddier greens | Medium, slightly lower quality | Lifted-warm | Warm | Daylight | Medium | Optional preset; budget look |
| 90s/2000s point-and-shoot, direct flash [K] | Depends on film + minilab; auto-correction produces neutral-warm skin, slightly over-exposed subject | Compressive: subject overexposed by flash, background falls 2-4 stops | Black/very dark BG with noisy lift | Pale, flat, shiny, often red-eye | Mixed flash/ambient -> orange/green background, white-ish subject | Medium | Date stamp (below) |
| Lomography LC-A / cross-process [K] | LC-A: strong vignette, deep saturated colors, high contrast, magenta/green leaks. Cross-process (E-6 in C-41 etc.): extreme contrast, color crossover (yellow-green highlights, magenta/blue shadows) | Very steep | Heavily colored, crushed | Unnatural | - | Medium-coarse | Out of scope for the six requested presets; optional "Cross" mode |

## 2. Date stamp
- 90s cameras with data-back (and lab-imprinted prints) printed an orange/red-orange 7-segment date ("'98 12 24" style) at lower-right [K]. The glow is slightly soft (light source from LED/film exposure, not sharp text); bright core, colored halo.
- Render in the final image, not the viewfinder? Recommended: optional toggle, bottom-right, ~3-4% of image height, color ~#FF7A1A with soft bloom, blend as add/screen with 85-90% opacity.

## 3. Causes separated

### (a) Film emulsion physics
- Characteristic curve (density vs log exposure): toe, straight-line, shoulder; color negative has long latitude (~ -2 to +4 stops usable), soft shoulder => highlights never hard-clip like digital [K].
- Per-layer curves are not identical => crossover: shadows tint one way, highlights another (typical Kodak: warm highlights, slightly cool/cyan shadows; Fuji: green/cyan shadows) [K].
- Dye spectral absorption + inter-layer inhibition (DIR couplers) => hue shifts and saturation roll-off in highlights/shadows [K].
- Grain: arises from silver halide crystals/dye clouds; it is in the density domain: noise amplitude is highest in midtones/shadows of the negative, which become the shadows of the print for a negative scan; underexposed shots show far more grain. Size grows with ISO (200 < 400 < 800) [K]. Print Grain Index replaces RMS in current Kodak sheets [V].
- Halation: color negative stocks DO have an anti-halation layer (rem-jet on motion-picture stock is removed in processing; still negatives use anti-halation dye layers). Halation glow is minimal in consumer films, extreme in CineStill 800T (remjet removed) [K]. Consumer presets should therefore have only a faint red/orange bloom around very strong specular sources, mostly from lens flare + scanner softness, not true halation.

### (b) Lens / optics (disposable plastic meniscus/aspheric lens ~30 mm f/10 [V])
- Vignetting/light falloff ~0.5-1.5 stops corner [K]; corners soft and color-fringed.
- Barrel distortion (mild, ~1-3%), lateral chromatic aberration visible at edges, general softness (low MTF), veiling flare with bright lights, deep depth of field (f/10 fixed focus ~1-3 m to infinity) [K].

### (c) Camera body
- Fixed ~1/100 s, f/10 => exposure set by film speed only; underexposure indoors, overexposure outdoors in bright sun on 800 film [V specs].
- Direct flash: inverse-square falloff, bright subject at 1-3 m, dark background, flat frontal lighting, shiny skin, specular hotspots, red-eye; fixed output [V no variable output].
- Viewfinder-parallax framing quirks (not simulated).

### (d) Development, scan, print
- Minilab scanner + software apply auto color/density correction (neutral-balancing per frame), contrast curve, sharpening (edge halos), JPEG [K].
- Fuji Frontier (SP-3000 etc.): punchier, slightly cooler, green/cyan shadows, more contrast; Noritsu (HS-1800): neutral-warm, more natural, wider apparent latitude, higher shadow detail, finer grain rendition [K, not verified; widely repeated by film community].
- Scanner/lab sharpening gives a characteristic edge-halo and grain emphasis; lifted blacks come from negative base density + scan curve, not from the film itself.

### (e) Aging / expired film
- Expired stock: lower contrast, base fog (milky/lifted), color shifts (magenta/green; individual layers fade at different rates), increased grain [K]. Provide an "Age" slider (see spec).

## 4. What cannot be simulated well from phone output
| Limitation | Why | Mitigation |
|---|---|---|
| Clipped highlights already lost in YUV/JPEG | film's soft shoulder needs scene-referred highlights above white | capture with AE biased -0.3 to -0.7 EV or use RAW/DNG or Camera2 ZSL manual exposure; shoulder can only "roll off" what exists |
| Phone HDR / local tone mapping flattens contrast, halos | the sensor pipeline has already done tone mapping | disable HDR/night mode where possible (Camera2 TONEMAP/EDGE/NR modes), or prefer RAW |
| Heavy denoise erases texture, so synthetic grain looks fake over plastic-smooth surfaces | NR happens before app gets frames | request NOISE_REDUCTION_MODE_OFF/MINIMAL where supported; add grain at lower amplitude |
| Flash falloff: phone torch is weak, continuous, different geometry | not a xenon flash, no 1/inverse-square shape at distance | simulate with depth-ish heuristics (center-weighted brightness mask + background darkening) or use flash/torch for pre-flash; true depth would need ToF/Depth API |
| Real film response in extreme under-exposure (shadow crossover) | sensor noise differs from film grain | noise-aware grain; do not over-lift |
| Real lens flare/ghosting | scene dependent | cheap approximate blooms only |
| Preview vs final parity | preview uses downscaled YUV, final uses full-res | share the same GPU shader/LUT parameters on both paths; verify with test charts |

## 5. Processing spec (all values [E], tune visually)

### Shared pipeline (recommended order)
1. Linearize: sRGB EOTF -> linear (working space linear Rec.709/sRGB primaries; use log-ish tone curve only inside the film curve step).
2. Exposure offset + latitude: pre-gain (stops), apply soft knee compress above 1.0 (extends highlight shoulder).
3. Optional lens stage: barrel distortion, CA, blur, vignette (in linear light).
4. Film curve per channel (parametric or 1D LUT per channel): toe/shoulder; crossover offsets.
5. Color matrix (3x3) for hue/saturation tendencies + a mild hue-selective HSL tweak (3D LUT 33^3 for look, stored as one asset per stock).
6. Split-tone: shadows tint (color + strength), highlights tint.
7. Halation/bloom: threshold at ~0.8-0.9, blur radius, tint, add.
8. Grain: luminance-dependent, applied in density-like (gamma/log) space, tied to image height (not pixel count).
9. Scan look: slight sharpening/halo, black lift, JPEG/dither.
10. Overlays: date stamp, light leak (optional).

### Preset parameter table
| Param | Disposable | Gold 200 | Portra 400 | Ultramax 400 | Superia 400 | Vintage 90s flash |
|---|---|---|---|---|---|---|
| Exposure offset (stops) | -0.3 | +0.2 | +0.4 | 0 | 0 | +0.3 subject / -1.5 BG |
| Toe | strong | medium | soft | medium | medium | strong |
| Shoulder | soft, early | soft | very soft/long | medium | medium | soft |
| Black lift (0-255) | 12-18 | 8-12 | 10-14 | 6-10 | 8-12 | 14-20 |
| Contrast (S-curve strength 0-1) | 0.55 | 0.45 | 0.30 | 0.55 | 0.45 | 0.60 |
| Saturation (x) | 1.15 | 1.15 | 0.88 | 1.25 | 1.12 | 1.00 |
| Warm bias (white balance shift, K) | +400 | +600 | +250 | +400 | -150 (cooler) | +300 |
| Hue tendencies | reds->orange +4 deg; greens->yellow +8; blues->cyan -6 | yellows ->orange +5; greens->yellow +10 | skin ->peach +3; greens muted, ->olive +6 | reds ->red-magenta -3; blues deeper | greens ->cyan/teal -8; reds ->magenta -4 | skin pale; BG orange/green |
| Shadow tint | teal/green, 6% | neutral-warm, 3% | warm-neutral, 2% | cyan, 4% | green-cyan, 7% | blue-green, 8% |
| Highlight tint | warm yellow, 6% | warm yellow-orange, 8% | warm peach, 4% | warm, 5% | neutral/slightly cool, 3% | warm, 5% |
| Grain amplitude (sigma, 0-255, at mid-gray) | 11 | 5 | 4 | 8 | 6 | 9 |
| Grain size (px, % of image height) | 0.18% | 0.12% | 0.10% | 0.15% | 0.12% | 0.16% |
| Grain luminance dependence | peak at shadows+mids, ~50% at highlights | same | same | same | same | same |
| Vignette at corner (stops) | -1.3 | -0.3 | -0.2 | -0.5 | -0.4 | -1.0 |
| Halation | faint orange, radius 1.2% of width, strength 0.10 | faint, 0.8%, 0.05 | very faint, 0.8%, 0.04 | faint, 1.0%, 0.06 | faint red-orange, 0.8%, 0.05 | red-orange, 1.5%, 0.12 |
| Bloom | low | low | medium-soft | low | low | medium |
| CA (px per 1000 px width, corner) | 2.5 | 0.4 | 0.3 | 0.6 | 0.5 | 1.5 |
| Sharpness: blur sigma (% image width) | 0.20% | 0.10% | 0.08% | 0.10% | 0.10% | 0.15% |
| Barrel distortion | 2% | 0 | 0 | 0 | 0 | 1% |
| Scanner look | Frontier-ish | Noritsu-ish | Noritsu-ish | Frontier-ish | Frontier-ish | Mixed |
| Date stamp | optional | optional | off | optional | optional | on by default |
| Aging (0-1 slider effects) | all | all | all | all | all | all |

### Aging slider (0..1) [E]
- black lift +0..+20 levels; contrast -0..-25%; saturation -0..-20%; random channel-offset fog 0..4% (magenta or green); grain +0..+40%.

### Flash simulation [E]
- Center-weighted radial mask (gaussian, sigma ~0.45 of half-diagonal) boosting subject +0.5..+1 EV, background -1..-2 EV; add specular shine on skin by clipping highlights through the film shoulder (not hard clip); add warm/cool split (flash daylight white on subject, tungsten orange on background via WB difference); optional red-eye is a separate toggle (not recommended by default).
- Cannot be physically correct without depth; optionally use the face/segmentation mask (ML Kit) for subject vs background.

## 6. Trademark considerations (not legal advice; consult a trademark attorney before release)
- KODAK is a registered word mark (Eastman Kodak Co.) [V partial]; Kodak Alaris holds the license for still film brands and owns marks like FUN SAVER [V partial]. PORTRA, GOLD, ULTRAMAX, EKTAR, TRI-X etc. are used by Kodak Alaris as film brand names; assume registered, registration status not verified in this session [K].
- "Fujifilm" and "Superia" are Fujifilm marks [K, not verified here].
- Use in an app/preset name creates risk of implying endorsement or being confused with the film; nominative/descriptive use is defended by many (VSCO disclaims "descriptive purposes only" [V]) but is not a safe harbour, especially in an app store listing. Dehancer uses names openly [V]; Dazz, Huji, FiMO, NOMO, Lapse, RNI naming practices: [K] they largely use invented names (e.g. "D Classic", "Huji 100", "Instax-like") or generic descriptors; RNI uses descriptive pack names; unverified.
- Safest: do NOT use KODAK/PORTRA/GOLD/ULTRAMAX/FUNSAVER/FUJIFILM/SUPERIA as preset names, in app name, icon, or store keywords. Do not use Kodak yellow/red trade dress or the Fun Saver box design.

### Three naming strategies
| Strategy | Description | Disposable | Gold 200 | Portra 400 | Ultramax 400 | Superia 400 | Vintage 90s flash |
|---|---|---|---|---|---|---|---|
| A. Evocative original names | Own brand identity; no reference to real stocks | "Snap '98" | "Honey 200" | "Soft Skin 400" | "Pop 400" | "Evergreen 400" | "Flashbulb" |
| B. Code system (VSCO-like) | Letter-number codes, internal mapping documented privately | "FB-D1" | "FB-G2" | "FB-P4" | "FB-U4" | "FB-S4" | "FB-F9" |
| C. Descriptive with disclaimer | Use generic descriptors; mention inspiration only in a footnote | "Single-Use Flash" | "Golden Warm 200" | "Portrait Soft 400" | "Vivid 400" | "Cool Green 400" | "Compact Flash 90s" |
Recommended: A + a footnote "Inspired by the look of classic consumer color-negative film. Brand names belong to their respective owners." Avoid C's literal brand words and avoid claiming "emulates Kodak X".

## 7. Open questions for the product owner
1. Reference quality: do you have scans from real rolls (minilab) to calibrate against? That would beat any datasheet.
2. Do you want RAW/DNG capture as a premium path (best highlight handling) vs YUV-only?
3. Date stamp: on by default for the 90s preset only?
4. Naming strategy A/B/C?
