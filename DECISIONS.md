# DECISIONS — Registro delle decisioni

> Regola: una decisione entra in "Approvate" **solo dopo la conferma esplicita del product owner**. Le raccomandazioni di Claude restano "In discussione" finché non vengono approvate.

## Approvate

Nessuna decisione approvata.

## In discussione

### D-001 — Architettura per mirino in tempo reale + foto finale di alta qualità
- **Stato:** IN ATTESA DI DECISIONE (presentata il 2026-12-18).
- **Alternative:** vedi `TECHNICAL_RESEARCH.md` §4.
  - A: effetto CameraX unico (la foto è uno snapshot del flusso di preview);
  - **B: doppio percorso, stesso shader (CameraX + renderer OpenGL ES proprio)** ← raccomandata;
  - C: Camera2 completo + GLES;
  - D: B con estensione futura al RAW.
- **Raccomandazione:** B, progettata per evolvere in D, con **ancoraggio cromatico** della foto al frame del mirino e criterio di coerenza misurabile (ΔE2000 medio ≤ 2).
- **Approfondimento (2026-12-18, richiesto dal PO):** `docs/research/consistency_deep_dive.md`.
  - Otto fonti di differenza tra mirino e foto. Cinque sono eliminabili. Tre (rumore e nitidezza, tone mapping, multi-frame del produttore) dipendono dal telefono e vanno misurate.
  - Il flash resta incoerente per natura in tutte le architetture.
  - Camera2 (C) non risolve le differenze dell'ISP.
- **Motivazione:** è l'unica opzione che rispetta sia il requisito "foto di qualità" (P2) sia la coerenza preview/foto (P1) con una complessità sostenibile. A è stata verificata come inadatta: lo snapshot ha la risoluzione del flusso preview e non è supportato con un processore personalizzato (sorgente androidx). C ha costi di complessità e frammentazione sproporzionati per un MVP.

## Alternative scartate (proposte, da confermare insieme a D-001)

| Alternativa | Motivo |
|-------------|--------|
| Flutter come base | Il plugin camera non permette shader sulla texture della camera: servirebbe comunque un motore nativo |
| React Native + VisionCamera | La foto non passa dallo shader; prestazioni Android non confermate |
| Vulkan (per la v1) | Complessità molto alta (NDK, AHardwareBuffer) senza vantaggi misurabili per il nostro carico |
| Filament | Renderer di scene 3D, non adatto a una pipeline di immagini 2D |
| RenderScript | Deprecato da Android 12 |
| Media3Effect per la camera | Ancora in alpha (1.0.0-alpha04, 2025) |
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
| Q-09 | Ancoraggio cromatico della foto al mirino: sì o no? Soglie di accettazione (ΔE2000 ≤ 2, luminanza ≤ 1/6 stop, inquadratura ≥ 98%) | Con D-001 |
| Q-08 | Hai scansioni di rullini veri (o coppie pellicola/digitale) per tarare i look? | Prima della Fase 5 |

## Note di processo

- 2026-12-18: il PO ha chiesto di approfondire la **coerenza mirino/foto** prima di decidere D-001. Aggiunto `docs/research/consistency_deep_dive.md`.

- 2026-12-18: Fase 1 completata.
  - Il repository principale era vuoto. Sono stati aggiunti **solo documenti** (nessun codice applicativo): `PRODUCT_VISION.md`, `TECHNICAL_RESEARCH.md`, `DECISIONS.md` e `docs/research/` (i report di dettaglio delle tre ricerche delegate).
