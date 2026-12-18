# DECISIONS — Registro delle decisioni

> Regola: una decisione entra in "Approvate" **solo dopo la conferma esplicita del product owner**. Le raccomandazioni di Claude restano "In discussione" finché non vengono approvate.

## Approvate

### D-001 — Architettura per mirino in tempo reale + foto finale di alta qualità ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **Architettura B — "doppio percorso, stesso shader"**, progettata per poter evolvere nella variante RAW (D), **con ancoraggio cromatico** della foto al frame del mirino.
  - **Mirino:** CameraX `Preview` → `SurfaceTexture` → renderer **OpenGL ES 3** proprio → pipeline film → schermo.
  - **Foto:** CameraX `ImageCapture` senza effetto, a piena qualità → la stessa pipeline GLES offscreen → file.
  - **Ancoraggio:** all'istante dello scatto si conserva un frame del mirino ridotto (prima dell'effetto). Si stima una trasformazione globale dei colori che porta la foto a somigliargli e la si applica alla foto a piena risoluzione prima dell'effetto. Si disattiva quando scatta il flash.
  - **Coerenza garantita da:** `ViewPort`/`UseCaseGroup` (stessa inquadratura), blocco AE/AWB allo scatto, parametri degli effetti in unità relative all'immagine, uscita sRGB esplicita, modalità NR/EDGE/tonemap allineate via `Camera2Interop` dove il dispositivo lo consente.
  - **Stack implicato:** Kotlin, CameraX 1.7 (+ Camera2Interop), OpenGL ES 3.
- **Motivazione:** è l'unica opzione che rispetta sia la qualità della foto (P2) sia la coerenza preview/foto (P1) con una complessità sostenibile. Dettagli: `TECHNICAL_RESEARCH.md` §4 e `docs/research/consistency_deep_dive.md`.
- **Da verificare nello spike sul dispositivo:** soglie di coerenza **proposte** (ΔE2000 medio ≤ 2, luminanza ≤ 1/6 stop, inquadratura ≥ 98%). Verranno confermate o riviste con i dati misurati.
- **Non incluso in questa decisione:** UI in Jetpack Compose (raccomandata, da confermare), rappresentazione del look (Q-03), percorso RAW nell'MVP (Q-04).

## In discussione

Nessuna. Prossima questione da discutere: Q-01.

## Alternative scartate (con D-001, 2026-12-18)

| Alternativa | Motivo |
|-------------|--------|
| Flutter come base | Il plugin camera non permette shader sulla texture della camera: servirebbe comunque un motore nativo |
| React Native + VisionCamera | La foto non passa dallo shader; prestazioni Android non confermate |
| Vulkan (per la v1) | Complessità molto alta (NDK, AHardwareBuffer) senza vantaggi misurabili per il nostro carico |
| Filament | Renderer di scene 3D, non adatto a una pipeline di immagini 2D |
| RenderScript | Deprecato da Android 12 |
| Media3Effect per la camera | Ancora in alpha (1.0.0-alpha04, 2025) |
| Architettura A (foto = snapshot del mirino) | Foto a risoluzione e qualità video; snapshot non supportato con un processore personalizzato |
| Architettura C (Camera2 completo) per l'MVP | Complessità 3–5× superiore senza risolvere le differenze dell'ISP; resta un'opzione se B mostra limiti |
| Riuso diretto del codice di flashback-raw-editor | Python/WGSL desktop, licenza GPL-3.0 (vedi Q-01) |

## Questioni aperte

| ID | Questione | Quando |
|----|-----------|--------|
| Q-01 | **Licenza del prodotto.** Closed-source o commerciale (quindi nessun codice GPL) oppure open source GPL (quindi riuso possibile di flashback-raw-editor, spektrafilm ecc.)? | Presto: condiziona le fonti utilizzabili |
| Q-02 | **Nome del prodotto.** "Flashback Camera" collide con il prodotto commerciale Flashback (joinflashback.co, fotocamera One35 + app Android/iOS). Serve un nome diverso? | Prima di qualunque pubblicazione |
| Q-03 | Rappresentazione del look: shader parametrico, LUT 3D o ibrida (`TECHNICAL_RESEARCH.md` §7.2) | Dopo D-001 |
| Q-04 | Percorso RAW: incluso nell'MVP o in una milestone successiva? | Dopo D-001 |
| Q-05 | Strategia di naming dei preset (evocativi, codici, descrittivi) | Fase 3 |
| Q-06 | Flash reale, simulato o combinato | Fase 3 |
| Q-07 | Dispositivi di test disponibili (modello del tuo smartphone) | Prima dello spike |
| Q-08 | Hai scansioni di rullini veri (o coppie pellicola/digitale) per tarare i look? | Prima della Fase 5 |

## Note di processo

- 2026-12-18: **D-001 approvata** (B + ancoraggio cromatico). Q-09 risolta e incorporata in D-001.

- 2026-12-18: il PO ha chiesto di approfondire la **coerenza mirino/foto** prima di decidere D-001. Aggiunto `docs/research/consistency_deep_dive.md`.

- 2026-12-18: Fase 1 completata.
  - Il repository principale era vuoto. Sono stati aggiunti **solo documenti** (nessun codice applicativo): `PRODUCT_VISION.md`, `TECHNICAL_RESEARCH.md`, `DECISIONS.md` e `docs/research/` (i report di dettaglio delle tre ricerche delegate).
