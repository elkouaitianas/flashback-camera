# TECHNICAL RESEARCH — Fase 1: Product Discovery e analisi tecnologica

> Stato: **analisi completata, nessuna decisione approvata**.
> Data: 2026-12-18.
> I report di dettaglio delle ricerche delegate, con fonti e URL, sono in [`docs/research/`](docs/research/):
> - `research_android_stack.md`: CameraX, Camera2, GPU, cross-platform, coerenza preview/foto, performance.
> - `research_oss_repos.md`: progetti open source e licenze.
> - `research_film_aesthetics.md`: estetica delle pellicole, cause fisiche, parametri, marchi.
>
> Legenda dell'affidabilità: **[V]** verificato su fonte primaria in questa sessione (documentazione ufficiale o sorgente androidx). **[K]** conoscenza tecnica consolidata, non riverificata. **[?]** da verificare sul dispositivo.

---

## 1. Stato attuale dei repository

### 1.1 `elkouaitianas/flashback-camera` (repository principale)

| Voce | Stato |
|------|-------|
| Contenuto | **Vuoto**: creato il 2026-12-18, 0 commit, nessun branch, nessun file. [V] |
| Linguaggi / framework | Nessuno |
| Componenti implementati | Nessuno |
| Dipendenze | Nessuna |

**Conseguenza:** non c'è codice esistente da rispettare o migrare. Ogni scelta architetturale è libera, e quindi va presa esplicitamente. Non c'è nulla da "non sovrascrivere". L'unica modifica fatta al repository sono questi documenti (vedi `DECISIONS.md`).

### 1.2 `lofilogic/flashback-raw-editor` (riferimento estetico e tecnologico)

**Che cos'è [V].** "LoFi Logic" è un **editor RAW desktop** (macOS, Windows, Linux) per i file della fotocamera fisica **Flashback One35** (V1 e V2) di joinflashback.co. Accetta anche RAW generici e, in via sperimentale, JPEG. Versione 1.7.2 del 2026-10-27, 38 stelle. Il README dichiara: *"Not affiliated with Flashback"*.

| Voce | Dettaglio |
|------|-----------|
| Linguaggio | Python 3 |
| UI | PySide6 (Qt 6) |
| GPU | `wgpu` (WebGPU nativo) con **compute shader WGSL**, uno per stadio; ogni stadio ha un equivalente numpy/OpenCV usato come fallback e come riferimento nei test |
| Dipendenze | colour-science, rawpy (LibRaw), OpenCV, numpy, scipy, Pillow, ExifRead |
| Licenza | **GPL-3.0** |
| Asset | 6 LUT `.cube` (~5,6 MB ciascuna, quindi probabilmente 65³) tramite **Git LFS**, non scaricabili da questa sessione; 4 tile di grana PNG 512×512; font Inter e JetBrains Mono |

**Pipeline [V, da `docs/ARCHITECTURE.md` e dal codice].**

```
RAW → develop half-size (binning 2×2) → recupero alte luci ("inpaint opposed")
    → matrice camera→ACEScg  ==> intermedio LINEARE ACEScg (in cache)
    → halation (applicata UNA volta al caricamento, 3 scale: disco + 2 code esponenziali, tinta rosso-arancio)
render per frame:
    → esposizione · WB · tint · push/pull           (guadagno lineare)
    → vignettatura (coseno, bordi leggermente freddi) → bloom (a 1/4 di risoluzione) → riduzione rumore cromatico (Lab, bilaterale)
    → codifica ACEScct (log) → LUT 3D tetraedrica   ("il look", creato in DaVinci Resolve)
    → aberrazione cromatica (16 campioni spettrali) → morbidezza ai bordi → softness → grana → sharpen   (sRGB display)
```

**Soluzioni rilevanti per noi.**

1. **Separazione "modello fisico" e "look".** Gli effetti fisici (halation, bloom, vignettatura, CA) sono procedurali. Il carattere cromatico della pellicola sta tutto in una LUT 3D applicata in spazio logaritmico (ACEScct). È un'architettura solida e la ritroviamo nelle raccomandazioni.
2. **Effetti in luce lineare prima della LUT, effetti "di stampa e scansione" dopo.** È l'ordine fisicamente corretto. Ad esempio la vignettatura precede il bloom, così i bordi scuriti brillano meno.
3. **Push/pull "controbilanciato".** Un'esposizione applicata prima della LUT e annullata dopo sposta il punto di lavoro sulla curva (piede o spalla) senza cambiare la luminosità finale. È un'idea elegante per simulare sovra e sottoesposizione della pellicola.
4. **Effetti spaziali scalati sul lato lungo** (`WORKING_LONG_EDGE = 2072`). È esattamente il principio necessario alla coerenza tra preview e foto (vedi §8).
5. **Ingresso JPEG.** Il progetto prova a "togliere" il tone mapping dello smartphone con una curva inversa fatta a mano, e ammette che *"RAW files still look better"*. È lo stesso problema che avremo noi con i frame YUV/JPEG di Android.
6. **Grana tramite tile pre-generate** (4 tile 512² con flip casuali), con peso dipendente dalla luminanza e un "highlight bias". È economica e adatta al tempo reale.

**Cosa NON è riutilizzabile direttamente.**

| Aspetto | Motivo |
|---------|--------|
| Codice (Python, WGSL) | **Licenza GPL-3.0.** Copiare codice, shader o tabelle di parametri obbliga a distribuire l'app sotto GPL-3.0. Per un'app commerciale closed-source è incompatibile. → Questione aperta Q-01. |
| Shader WGSL | Sono compute shader per WebGPU desktop. Su Android useremmo GLSL ES (fragment shader) o Vulkan. Gli algoritmi sono semplici e si reimplementano "clean-room" in poche centinaia di righe. |
| Pipeline in float32 | Su mobile, in tempo reale, servono texture RGBA8 o RGBA16F e passaggi fusi. Il progetto è dichiaratamente "CPU-bound" e pensato per desktop. |
| Halation calcolata una volta | Nel mirino va ricalcolata ogni frame, quindi va resa più economica (a risoluzione ridotta). |
| LUT | Generate in Resolve a partire dai RAW della One35, con ingresso ACEScct. I nostri frame (YUV già processato) hanno statistiche diverse e le LUT andrebbero rifatte. In più sono distribuite sotto GPL e sono "il look" di un altro prodotto. |
| Matrici colore e recupero alte luci | Specifiche del sensore One35. |

**Giudizio.** È un ottimo **riferimento concettuale**: ordine degli stadi, spazi colore, struttura dei parametri, test di parità GPU/CPU. Non è una base di codice da riusare. La strategia consigliata è **reimplementazione clean-room**: leggiamo l'architettura e scriviamo il nostro codice da zero.

---

## 2. Visione del prodotto

Vedi [`PRODUCT_VISION.md`](PRODUCT_VISION.md). In sintesi tecnica, il requisito che guida tutta l'architettura è questo:

> **R1** — L'effetto deve essere calcolato in tempo reale sul flusso del mirino (≥ 30 fps, idealmente 60) e la foto finale deve essere prodotta **dallo stesso modello di elaborazione**, ma a partire da una cattura ad alta qualità.

---

## 3. Analisi delle tecnologie

### 3.1 Linguaggio e UI

| Tecnologia | Pro | Contro | Verdetto |
|------------|-----|--------|----------|
| **Kotlin** | Linguaggio ufficiale Android. Coroutine per la pipeline asincrona. Tutte le API camera e grafiche hanno esempi in Kotlin. Interoperabile con Java e C++. | — | **Scelta naturale** |
| Java | Funziona con tutte le API | Più verboso. Le API moderne (Compose, coroutine) sono pensate per Kotlin. | Nessun vantaggio |
| **Jetpack Compose** | UI dichiarativa moderna. Esistono `camera-compose` e `CameraXViewfinder` stabili in CameraX 1.7 [V]. Le animazioni (contatore, rullino) sono semplici da realizzare. | Il viewfinder GL personalizzato si integra tramite `AndroidExternalSurface` o `SurfaceView`: va fatto con cura. | **Consigliato per la UI** |
| Views (XML) | Maturo | Legacy per i nuovi progetti | Sconsigliato |

### 3.2 Accesso alla fotocamera

| | **CameraX** (1.7.0 stabile, nov 2026 [V]) | **Camera2** |
|---|---|---|
| Cos'è | Libreria Jetpack sopra Camera2 (dalla 1.6 basata su CameraPipe [V]) | API di sistema di basso livello |
| Complessità | Bassa o media | Alta (stimata 3–5× in codice e matrice di test [K]) |
| Frammentazione | Gestisce lei i "quirk" dei produttori | Tutta a carico nostro (livelli LEGACY, LIMITED, FULL, LEVEL_3) |
| Controlli manuali | Tramite `Camera2Interop`: NR, EDGE, tonemap, ISO, tempo, WB [V] | Completi |
| RAW/DNG | `OUTPUT_FORMAT_RAW` e `RAW_JPEG` dalla 1.5 [V]; dipende dal dispositivo | `RAW_SENSOR` + `DngCreator` |
| Effetti GPU | API `CameraEffect` / `SurfaceProcessor` (dalla 1.3) [V] | Si collega una `Surface` del nostro renderer |
| Zoom, focus, flash, esposizione | Pronti (`CameraControl`, tap-to-focus in camera-compose) | Da implementare |
| **Verdetto** | **Base consigliata** | Da usare solo se CameraX + Camera2Interop si rivelano insufficienti |

### 3.3 Elaborazione GPU

| Tecnologia | Pro | Contro | Verdetto |
|------------|-----|--------|----------|
| **OpenGL ES 3.0+** | Ingresso camera diretto (`SurfaceTexture` → `samplerExternalOES`, zero copie). Texture 3D per le LUT. Supportata da tutti i dispositivi. Vastissima letteratura. Google la dichiara "ancora supportata" e su molti dispositivi nuovi gira sopra ANGLE/Vulkan [V]. | Non è più in sviluppo attivo [V]. Ha meno controllo di Vulkan. | **Consigliata** |
| Vulkan | API "preferita" da Google per i nuovi lavori, soprattutto giochi [V]. Controllo fine e compute. | Ingresso camera tramite `AHardwareBuffer` + conversione YCbCr, tutto in NDK/C++. Complessità molto alta. Il vantaggio per 3–6 pass full-screen è minimo [K]. | Rimandata (eventuale v2) |
| Filament | Ottimo motore PBR 3D | È un renderer di scene 3D, non una pipeline di immagini 2D: aggiunge peso senza benefici [K] | Scartata |
| AGSL / RuntimeShader (API 33+) | Shader integrati in Compose | Si applica al contenuto disegnato da View o Compose, non al flusso camera. Niente texture 3D [K]. | Solo effetti UI (es. galleria) |
| RenderScript | — | Deprecato da Android 12 [V] | Scartato |
| CPU (C++/NEON, toolkit RenderScript) | Utile come fallback | Troppo lento per il tempo reale | Eventuale fallback per la foto |

### 3.4 Framework cross-platform

| Tecnologia | Effetti GPU in tempo reale sul mirino? | Verdetto |
|------------|----------------------------------------|----------|
| **Flutter** | No, nativamente. Il plugin camera espone una texture senza hook per shader. `FragmentProgram` lavora su contenuto disegnato da Flutter, non sulla texture OES della camera. Serve un **plugin nativo** Android (Kotlin + GL) che faccia tutto il lavoro [V/K]. | Il "cuore" resta nativo: Flutter servirebbe solo come guscio UI, aggiungendo un livello di complessità |
| **React Native** (VisionCamera v4/v5 + Skia) | Sì, con frame processor Skia. Però la **foto non passa dallo shader** e va rielaborata a parte. Le performance Android e lo zero-copy non sono confermati [?]. | Sconsigliato per una camera "foto-centrica" |
| Kotlin Multiplatform | Condivide solo la logica. Camera e GPU restano per piattaforma. | Da valutare solo se in futuro serve iOS |

**Conclusione §3.** Per il requisito R1 tutte le strade passano da **codice Android nativo**: camera + OpenGL ES. I framework cross-platform aggiungerebbero solo un livello. Lo stack naturale è **Kotlin + Compose + CameraX + OpenGL ES 3**.

---

## 4. Confronto delle possibili architetture (preview + foto finale)

È il cuore della prima decisione. Il problema è che **il mirino e la foto sono due flussi diversi.**

- Il mirino è un flusso video: circa 1080p, 30–60 fps, elaborato dall'ISP con i parametri "preview".
- La foto è una cattura singola: piena risoluzione (12–50 MP), elaborata dall'ISP con i parametri "still". Questi includono più riduzione del rumore, eventuale HDR multi-frame e uno sharpening diverso.

### Verifica chiave fatta in questa sessione [V, sorgente androidx]

CameraX offre una scorciatoia: un `CameraEffect` con target `PREVIEW | IMAGE_CAPTURE` applica lo stesso `SurfaceProcessor` a mirino e foto. Leggendo il codice sorgente:

- con questo meccanismo la foto è uno **snapshot del flusso condiviso con la preview** (dal Javadoc di `CameraEffect`), quindi ha la **risoluzione e la qualità del flusso video**, non del sensore;
- per un `SurfaceProcessor` **personalizzato** (cioè il nostro shader) lo snapshot **non è nemmeno supportato**: `SurfaceProcessorWithExecutor.snapshot()` restituisce *"Snapshot not supported by external SurfaceProcessor"*;
- niente RAW, niente Ultra HDR, niente ZSL su questo percorso.

È la "trappola" in cui cadono molte app filtro: preview bella, foto a risoluzione video.

### Le alternative

**Architettura A — "Effetto CameraX unico" (snapshot del mirino)**
- Come funziona: un solo shader su un flusso condiviso. La foto è il frame del mirino.
- ✅ Coerenza preview/foto perfetta per costruzione. Implementazione più semplice.
- ❌ Foto a ~1080p–4K equivalenti al video, con ISP "video", senza RAW. Con shader personalizzato serve comunque una cattura manuale del frame dal nostro renderer.
- Adatta a: prototipo rapido, non al prodotto (viola P2).

**Architettura B — "Doppio percorso, stesso shader" (CameraX + renderer OpenGL ES proprio)** ⭐ *consigliata*
- **Mirino:** CameraX `Preview` → `SurfaceTexture` → il **nostro renderer GLES** applica la pipeline film in tempo reale → schermo.
- **Foto:** CameraX `ImageCapture` *senza effetto*, a piena qualità (12 MP binned o più) → decodifica in memoria (JPEG o YUV) → **la stessa pipeline GLES** in un contesto offscreen alla risoluzione piena → JPEG o HEIC con EXIF.
- La coerenza si ottiene con: stesso codice shader, parametri identici, effetti spaziali in unità normalizzate e ISP allineato via `Camera2Interop` (NR, EDGE e tonemap uguali tra preview e still, dove il dispositivo lo consente).
- ✅ Foto di qualità fotografica. RAW possibile in futuro. Controllo totale del look. Complessità media.
- ❌ Le differenze ISP tra preview e still non si annullano mai del tutto (vedi §8). La foto richiede 0,3–1,5 s di elaborazione [?], gestibile con un'elaborazione asincrona e la metafora dello "sviluppo".

**Architettura C — "Camera2 completo + GLES"**
- È come B, ma con Camera2 diretto: un'unica sessione con stream di preview e stream still/RAW, richieste per-frame e reprocessing.
- ✅ Massimo controllo, potenziale qualitativo più alto (ad esempio template ISP identici, RAW nativo).
- ❌ Complessità 3–5× superiore, tutta la frammentazione dei dispositivi a nostro carico, time-to-prototype molto più lungo.
- Adatta a: un'evoluzione successiva, se B mostra limiti.

**Architettura D — "B oggi, RAW domani" (ibrida evolutiva)**
- Si parte con B. In una milestone successiva si aggiunge un percorso **RAW → sviluppo proprio** (CameraX `OUTPUT_FORMAT_RAW_JPEG`), che è il modo in cui lavora flashback-raw-editor e garantisce il massimo controllo del tono.
- Non è un'alternativa a B ma la sua **estensione naturale**: la cito perché impatta sul disegno dei moduli fin dall'inizio (la pipeline deve accettare ingressi diversi).

> **Approfondimento sulla coerenza:** `docs/research/consistency_deep_dive.md` (otto fonti di differenza, tecnica di "ancoraggio cromatico", metriche di accettazione).

**Scartate:** Vulkan (complessità senza beneficio per il nostro carico), Filament, Flutter o React Native come cuore, Media3Effect (in alpha dal 2025 [V]).

| Criterio | A | **B** | C | D |
|----------|---|-------|---|---|
| Qualità foto finale | ★★ | ★★★★ | ★★★★★ | ★★★★★ |
| Coerenza preview/foto | ★★★★★ | ★★★★ | ★★★★ | ★★★★ |
| Fluidità mirino | ★★★★ | ★★★★ | ★★★★ | ★★★★ |
| Complessità | Bassa | Media | Alta | Media → alta |
| Rischio frammentazione | Basso | Basso o medio | Alto | Medio |
| Tempo per un prototipo | ~1 settimana | ~2–3 settimane | ~5–6 settimane | come B |

---

## 5. Repository open source interessanti

Il dettaglio completo, con oltre 40 progetti, è in `docs/research/research_oss_repos.md`. **Non esiste un'app Android open source matura dello stesso tipo** (Dazz/Huji-like): i pochi progetti esistenti sono piccoli e recenti.

| Progetto | Licenza | Utilità per noi |
|----------|---------|-----------------|
| [YahiaAngelo/FilmCamera-Android](https://github.com/YahiaAngelo/FilmCamera-Android) | MIT | Kotlin + Compose + LUT in GLES live: il concetto più vicino al nostro. Piccolo (4★), qualità da verificare. Riferimento. |
| [wysaid/android-gpuimage-plus](https://github.com/wysaid/android-gpuimage-plus) | MIT | Motore di filtri GLES in C++ maturo, con provider CameraX. Utile da studiare; come dipendenza è vincolante (8 bit, DSL proprietario). |
| [androidx/androidx](https://github.com/androidx/androidx) (CameraX) | Apache-2.0 | La base: `DefaultSurfaceProcessor` e `OpenGlRenderer` sono un ottimo esempio di renderer GLES per la camera. |
| [google/grafika](https://github.com/google/grafika) · [natario1/Egloo](https://github.com/natario1/Egloo) | Apache-2.0 · MIT | Pattern EGL/SurfaceTexture copiabili. |
| [androidx/media](https://github.com/androidx/media) | Apache-2.0 | Implementazioni GL pulite di LUT 3D ed effetti. |
| [JanLohse/spectral_film_lut](https://github.com/JanLohse/spectral_film_lut) | MIT | **Genera LUT di emulazione pellicola dai datasheet**: è la via con la licenza più pulita per avere LUT nostre. |
| [andreavolpato/spektrafilm](https://github.com/andreavolpato/spektrafilm) (ex agx-emulsion) | GPL-3.0 | Simulazione spettrale della pellicola, lo stato dell'arte open. **Solo come riferimento offline** ("ground truth" per tarare i nostri look). |
| darktable · RawTherapee · Ansel · Filmulator | GPL-3.0 | Studio degli algoritmi (filmic, sigmoid, negadoctor). Niente copia di codice. |
| [eszdman/PhotonCamera](https://github.com/eszdman/PhotonCamera) | GPL-3.0 | Il riferimento più completo per Camera2 + RAW + pipeline GPU su Android. Solo lettura. |
| [mattdesl/glsl-film-grain](https://github.com/mattdesl/glsl-film-grain) · Newson et al. (IPOL 2017) | MIT · da verificare | Punti di partenza per la grana. |
| [colour-science/colour](https://github.com/colour-science/colour) · OpenColorIO | BSD-3 | Strumenti offline per generare e verificare LUT. |
| Pat David Film Simulation (HaldCLUT) | CC BY-SA 4.0 (da verificare) | ~300 LUT "di pellicole reali". Il vincolo share-alike va chiarito legalmente prima di includerle nell'app. |

**Allarmi licenze.**
- **GPL:** flashback-raw-editor, spektrafilm, darktable, RawTherapee, PhotonCamera, Open Camera, Fossify Camera.
- **Senza licenza** (tutti i diritti riservati): molti piccoli cloni "dazz-cam".
- **CC BY-NC:** alcuni pacchetti di LUT, non utilizzabili commercialmente.
- **FFmpeg** è incluso nella build completa di gpuimage-plus: usare la variante `-min`.

---

## 6. Pipeline fotografica consigliata (bozza, legata all'Architettura B)

```
                ┌──────────────────────── PARAMETRI PRESET (uguali per entrambi i percorsi) ───────────────────────┐
                │  curva film · matrice colore · LUT 3D · grana · vignettatura · halation · CA · blur · flash     │
                └───────────────┬───────────────────────────────────────────────────────────┬─────────────────────┘
MIRINO (≥30 fps)                ▼                                       FOTO (asincrona)      ▼
CameraX Preview (YUV, ~1080p)                                          CameraX ImageCapture (JPEG/YUV, 12 MP+)
  → SurfaceTexture (OES, zero-copy)                                      → decodifica in memoria → texture GL
  → [GLES] linearizza → pipeline film → sRGB                             → [GLES offscreen, stessa pipeline, tiling se > MAX_TEXTURE_SIZE]
  → schermo (SurfaceView)                                                → JPEG/HEIC + EXIF (preset, data, parametri)
                                                                         → rullino (MediaStore) + originale opzionale
```

**Fasi interne della "pipeline film"**, nell'ordine fisico suggerito da tutte e tre le ricerche e coerente con flashback-raw-editor:

1. **Linearizzazione** (sRGB → lineare) e normalizzazione dell'esposizione.
2. **Ottica:** distorsione a barile, aberrazione cromatica laterale, morbidezza ai bordi, vignettatura (in luce lineare).
3. **Halation e bloom:** soglia sulle alte luci, blur a ½ o ¼ di risoluzione, tinta rosso-arancio, somma additiva.
4. **Emulsione:** codifica log, poi curva caratteristica per canale (piede, spalla, crossover), poi matrice e **LUT 3D** (33³) per gli spostamenti di tinta selettivi.
5. **Scansione e stampa:** sollevamento dei neri, split-toning, nitidezza della "scansione".
6. **Grana:** nel dominio della densità, dipendente dalla luminanza, dimensionata **in % dell'altezza immagine**.
7. **Sovrimpressioni:** data stampata, eventuali light leak.
8. Codifica sRGB e **dithering** (evita il banding).

---

## 7. Possibili implementazioni degli effetti

### 7.1 Tabella per tecnica

| Tecnica | Tempo reale sul mirino? | Su foto ad alta risoluzione? | Costo GPU (1080p) [K/?] | Difficoltà | Compromessi |
|---------|------------------------|------------------------------|-------------------------|------------|-------------|
| **LUT 3D** (33³, texture 3D, trilineare HW) | ✅ | ✅ | molto basso (1 fetch) | Bassa | La precisione dipende dalla dimensione. L'interpolazione tetraedrica è più fedele ma costa ~4 fetch. |
| **LUT 1D / curve RGB** | ✅ | ✅ | trascurabile | Bassa | Non modella le interazioni tra canali |
| **Curva caratteristica parametrica** (piede/spalla per canale) | ✅ | ✅ | trascurabile | Media | Richiede taratura |
| **Matrice colore 3×3 / color grading** | ✅ | ✅ | trascurabile | Bassa | Solo trasformazioni lineari |
| **Grana** (tile pre-generate o rumore procedurale) | ✅ | ✅ | basso | Media | Il realismo dipende da dimensione, luminanza e "clumping". Sulla foto va generata alla scala corretta. |
| **Vignettatura** | ✅ | ✅ | trascurabile | Bassa | — |
| **Halation** | ✅ (a ½–¼ di risoluzione) | ✅ | medio (blur) | Media | Nel mirino è una versione a risoluzione ridotta: il raggio va normalizzato |
| **Bloom** | ✅ (piramide mip) | ✅ | medio | Media | Come sopra |
| **Aberrazione cromatica** | ✅ (3–4 campioni) | ✅ (8–16 campioni) | basso | Bassa | Nel mirino servono meno campioni: differenza minima |
| **Light leak** | ✅ (texture/gradienti animati) | ✅ | basso | Bassa | Rischio "effetto decorativo": va usato con parsimonia |
| **Simulazione flash** | ⚠️ parziale | ✅ | basso | Alta | Vedi §7.3 |
| **Distorsione ottica** | ✅ | ✅ | basso | Bassa | Cambia l'inquadratura: va applicata identica in preview e foto |
| **Blur / morbidezza** | ✅ | ✅ | basso o medio | Bassa | Sigma in % della larghezza |
| **Rumore e texture analogiche** (polvere, graffi) | ✅ | ✅ | basso | Bassa | Opzionale, rischio kitsch |

**Budget stimato [?]:** pipeline completa a 1080p ≈ 4–8 ms/frame su GPU di fascia media (Mali-G57/G68, Adreno 6xx). È compatibile con 30 fps sostenuti, mentre 60 fps vanno verificati. Il limite principale è la banda di memoria, quindi vanno preferiti RGBA8 e passaggi fusi.

### 7.2 Come rappresentare il "carattere" di una pellicola (prossima decisione dopo l'architettura)

- **Soluzione A: solo shader parametrico** (curve, matrice, split-toning). Ogni parametro è leggibile e modificabile e non servono asset, ma è difficile replicare spostamenti di tinta complessi (es. pelle o verdi Fuji).
- **Soluzione B: solo LUT 3D** (come flashback-raw-editor). Massima fedeltà cromatica e look "chiusi" creati con strumenti professionali, ma è una scatola nera, poco modulabile (es. slider "età" o "esposizione") e serve una LUT per preset.
- **Soluzione C: ibrida** ⭐. Gli effetti fisici e il tono restano parametrici nello shader, il carattere cromatico va in una LUT 3D compatta (33³, ~100 KB) **generata da noi offline** (pipeline Python riproducibile: colour-science o spectral_film_lut con licenza MIT, tarata visivamente con spektrafilm come riferimento). Questa soluzione servirà anche a produrre le immagini della Fase 5.

### 7.3 Flash

Il LED dello smartphone non è un flash allo xeno: è più debole, più freddo o verde, e in modalità "torcia" è continuo. L'aspetto "flash da usa e getta" nasce da:
- soggetto vicino sovraesposto e piatto;
- sfondo che crolla di 2–4 stop (legge dell'inverso del quadrato);
- riflessi speculari sulla pelle, occhi rossi;
- contrasto di temperatura tra soggetto (luce del flash) e sfondo (luce ambiente calda).

Le opzioni sono tre:
1. **Flash reale** del telefono più un look dedicato. È il più autentico ma dipende dal dispositivo e il preview non lo mostra in anticipo.
2. **Flash simulato:** maschera centrale più compressione dello sfondo, eventualmente con la segmentazione persona (ML Kit Selfie Segmentation) per separare soggetto e sfondo.
3. **Combinazione:** flash reale più look "flash" applicato in post.

Va discusso in Fase 3. È anche il punto in cui **preview e foto divergono inevitabilmente**, perché il flash scatta solo al momento della foto.

### 7.4 Cosa NON si può simulare bene da un JPEG/YUV dello smartphone

- **Alte luci bruciate:** sono già perse, quindi la "spalla" morbida della pellicola non ha dati su cui lavorare. Mitigazione: compensazione d'esposizione di −0,3/−0,7 EV, oppure RAW (Architettura D).
- **HDR e tone mapping del telefono:** appiattiscono il contrasto. Mitigazione: chiedere via Camera2Interop tonemap e NR meno aggressivi, dove il dispositivo lo consente.
- **Riduzione rumore aggressiva:** produce superfici "di plastica" su cui la grana sintetica sembra finta. Mitigazione: NR più leggera e grana tarata.

### 7.5 Estetica delle pellicole (sintesi)

Il dettaglio completo è in `docs/research/research_film_aesthetics.md`, con una tabella di parametri iniziali per ogni preset.

| Look | Colore | Contrasto e ombre | Pelle e grana |
|------|--------|-------------------|---------------|
| Usa e getta (ISO 800, f/10, 1/100 s, flash) | caldo, verdi oliva | curva corta e ripida; sottoesposte → ombre verdi o blu "lattiginose" | pelle pallida e lucida col flash; grana grossa |
| Gold 200 | dominante dorata, gialli e aranci ricchi, blu attenuati | contrasto moderato, spalla morbida | pelle calda; grana fine o media |
| Portra 400 | pastelli tenui, incarnati fedeli | contrasto basso, latitudine enorme, alte luci morbidissime | la miglior resa della pelle; grana fine |
| Ultramax 400 | rossi, gialli e blu saturi | contrasto più alto | pelle calda o rossastra; grana media |
| Superia 400 | verdi e ciano, blu vividi, rossi tendenti al magenta | ombre verde-ciano | pelle fredda o rosata; grana fine per un 400 |

**Separazione delle cause** (fondamentale per la credibilità):
- (a) **emulsione:** curva, crossover tra canali, grana;
- (b) **ottica:** vignettatura, angoli morbidi, aberrazione cromatica, distorsione;
- (c) **corpo macchina:** esposizione fissa e flash diretto;
- (d) **laboratorio e scansione:** correzione automatica, curva dello scanner (Frontier vs Noritsu), neri sollevati;
- (e) **invecchiamento:** velo, perdita di contrasto, derive cromatiche.

Ogni preset deve combinare questi cinque livelli: è proprio ciò che rende un preset una "vera pipeline fotografica".

**Nota sulle fonti:** gli attuali datasheet Kodak usano il "Print Grain Index", non l'RMS granularity. I valori di grana saranno quindi relativi (200 più fine di 400, 400 più fine di 800), non assoluti.

### 7.6 Marchi e nomi dei preset (sintesi)

Kodak e Fun Saver sono marchi registrati. Portra, Gold, Ultramax, Fujifilm e Superia vanno trattati come registrati. Strategie possibili:

| Strategia | Disposable | Gold 200 | Portra 400 | Ultramax 400 | Superia 400 | Vintage Flash |
|-----------|-----------|----------|------------|--------------|-------------|---------------|
| A. Nomi evocativi | Snap '98 | Honey 200 | Soft Skin 400 | Pop 400 | Evergreen 400 | Flashbulb |
| B. Codici | FB-D1 | FB-G2 | FB-P4 | FB-U4 | FB-S4 | FB-F9 |
| C. Descrittivi | Single-Use Flash | Golden Warm 200 | Portrait Soft 400 | Vivid 400 | Cool Green 400 | Compact Flash 90s |

Non si tratta di consulenza legale: prima della pubblicazione serve una verifica con un esperto di marchi. Da discutere in Fase 3.

---

## 8. Rischi e criticità

| # | Rischio | Impatto | Mitigazione |
|---|---------|---------|-------------|
| R-01 | **Nome "Flashback Camera" già usato** da un prodotto commerciale dello stesso settore (fotocamera One35 + app su Play Store) | Alto (marchio, store, confusione) | Decidere presto un nome alternativo (Q-02) |
| R-02 | **Licenza GPL** del repository di riferimento e di molti progetti utili | Alto se il prodotto è closed-source | Reimplementazione clean-room, oppure decisione esplicita di pubblicare sotto GPL (Q-01) |
| R-03 | **Divergenza ISP preview/still** (NR, sharpening, HDR multi-frame, tone mapping diversi) | Medio-alto: "nel mirino era diverso" | Camera2Interop per allineare le modalità, test su più dispositivi, eventuale percorso RAW, compensazione per dispositivo |
| R-04 | Effetti spaziali dipendenti dalla risoluzione (grana, halation, blur) | Medio | Tutti i parametri in unità normalizzate; test automatici di parità preview/foto (come i test GPU/CPU di flashback-raw-editor) |
| R-05 | **Spazi colore**: YUV BT.601/709, range pieno o limitato, frame P3 su alcuni dispositivi | Medio | Pipeline sRGB SDR esplicita, profilo ICC nel file, test su più produttori [?] |
| R-06 | Prestazioni e surriscaldamento su fascia media | Medio | Blur a risoluzione ridotta, 30 fps, API thermal headroom per degradare la qualità del mirino (mai quella della foto) |
| R-07 | Memoria per foto da 50 MP (~200 MB in RGBA8) | Medio | Default 12 MP binned, tiling, elaborazione in coda |
| R-08 | Frammentazione: dispositivi senza RAW o senza i controlli richiesti | Medio | Funzioni opzionali con fallback |
| R-09 | Driver GLES che passano ad ANGLE (2026–2028) [V] | Basso o medio | Test con ANGLE attivo fin dall'inizio |
| R-10 | Look "kitsch" e poco credibili | Alto per il prodotto | Fase 5 con immagini di test reali e confronto con scansioni vere |
| R-11 | Marchi Kodak/Fuji nei nomi dei preset | Medio | Strategia di naming (§7.6) |

---

## 9. Stima indicativa della complessità

Le stime sono in settimane-persona per uno sviluppatore Android esperto, con l'Architettura B. Sono **indicative** e vanno ridiscusse per milestone.

| Blocco | Stima |
|--------|-------|
| Spike tecnico (verifiche [?] su 2–3 dispositivi: fps, ISP, memoria) | 0,5–1 |
| Base camera (CameraX, permessi, zoom, focus, flash, cambio camera) | 1–1,5 |
| Renderer GLES del mirino + pipeline film v1 (LUT, curva, grana, vignettatura) | 2–3 |
| Percorso foto ad alta risoluzione + coerenza + salvataggio, EXIF, MediaStore | 2–3 |
| Halation, bloom, CA, distorsione, flash | 1,5–2 |
| Authoring dei preset (tool offline LUT + taratura, 5–8 preset) | 2–4 (lavoro creativo, molto iterativo) |
| UI/UX (camera, selettore preset, rullino, impostazioni, esperienza usa e getta) | 2–3 |
| Test multi-dispositivo, performance, rifinitura | 2–3 |
| **Totale MVP** | **≈ 13–20 settimane-persona** |
| Opzionali: percorso RAW (D), video, sviluppo ritardato, iOS | da stimare |

Il prototipo installabile della Fase 4 (camera reale + 1–2 effetti reali + UI navigabile) è una frazione di questo: indicativamente 2–3 settimane-persona.

---

## 10. Architettura consigliata

> ✅ **Approvata** il 2026-12-18 (D-001…D-005 in `DECISIONS.md`): stack confermato; RAW rimandato dopo l'MVP; look ibrido shader + LUT.

**Kotlin + Jetpack Compose (UI) + CameraX 1.7 (+ Camera2Interop) + renderer OpenGL ES 3 proprio, con Architettura B "doppio percorso, stesso shader"**, progettata per estendersi al RAW (D).

Moduli proposti, da confermare dopo l'approvazione:

```
:app            UI Compose (camera, rullino, impostazioni), navigazione
:camera         wrapper CameraX: preview, capture, controlli, Camera2Interop
:filmengine     pipeline film in GLES: shader, preset, LUT; nessuna dipendenza da Android UI → testabile offscreen
:roll           rullino: MediaStore, metadati, database locale
tools/          (fuori dall'app) pipeline Python per generare LUT e immagini dimostrative (Fase 5)
```

Il punto chiave è che `:filmengine` è **un solo motore** usato da mirino, foto e tool di test. La coerenza diventa così una proprietà dell'architettura, non qualcosa da rincorrere.

### Verifiche da fare in uno spike prima di consolidare (dopo la tua approvazione)

1. fps e temperatura del renderer su un dispositivo Mali e uno Adreno di fascia media, con e senza ANGLE;
2. differenza visiva tra frame di preview e foto ImageCapture con le stesse impostazioni (R-03);
3. tempi e memoria della pipeline foto a 12 MP e 50 MP;
4. se i parametri NR, EDGE e tonemap richiesti via Camera2Interop vengono rispettati dai dispositivi.

Per questo spike servirà uno smartphone Android reale: il tuo.
