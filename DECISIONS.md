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
- **Non incluso in questa decisione:** rappresentazione del look (Q-03), percorso RAW nell'MVP (Q-04).

### D-002 — Licenza del codice dell'app ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** codice **proprietario** (tutti i diritti riservati), per ora. Si potrà rivalutare in futuro un'apertura (open source o licenza permissiva).
- **Regole che ne derivano:**
  1. **Nessun codice, shader, LUT o tabella di parametri** proveniente da progetti GPL, AGPL, CC BY-NC o senza licenza entra nel repository: flashback-raw-editor, spektrafilm, darktable, RawTherapee, PhotonCamera, Open Camera, i cloni "dazz-cam" ecc.
  2. Quei progetti si possono **studiare** (idee, ordine degli stadi, documentazione) e **reimplementare da zero** ("clean-room").
  3. Gli strumenti GPL si possono usare **offline, fuori dall'app**, come riferimento visivo. Ad esempio spektrafilm come "ground truth" per tarare i look. I loro output non vengono inclusi nell'app senza una verifica legale.
  4. Dipendenze ammesse: licenze permissive (Apache-2.0, MIT, BSD), verificate e annotate prima dell'aggiunta. Esempi: CameraX/AndroidX, Egloo, spectral_film_lut (tool offline).
  5. Asset CC BY-SA (es. le HaldCLUT di Pat David) esclusi finché non c'è una verifica legale.
- **Motivazione:** mantiene aperte tutte le strade (commerciale, open source o permissiva in futuro). Il vantaggio pratico della GPL sarebbe piccolo: il codice di riferimento è Python/WGSL desktop, quindi va riscritto comunque, e le sue LUT sono il look di un altro prodotto.
- **Alternative scartate:** open source GPL-3.0 (scelta difficile da invertire, complica un modello commerciale); licenza permissiva subito (stessi vincoli della proprietaria e nessun vantaggio immediato).

### D-003 — Rappresentazione del look delle pellicole ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **soluzione ibrida shader + LUT 3D**.
  - **Shader (parametri regolabili):** effetti fisici (ottica, halation, bloom, grana, vignettatura, flash) e curva tonale e d'esposizione.
  - **LUT 3D compatta** (33³, ~100 KB per preset): solo il "carattere" cromatico (spostamenti di tinta selettivi, crossover tra canali).
  - **LUT generate da noi offline** con una pipeline Python riproducibile, basata su dipendenze permissive (es. colour-science BSD-3, spectral_film_lut MIT). Taratura visiva usando spektrafilm solo come riferimento esterno (D-002).
  - La stessa pipeline offline produrrà le immagini dimostrative della Fase 5.
- **Motivazione:** combina la fedeltà cromatica di una LUT (incarnati, verdi, blu) con la modulabilità di uno shader parametrico (slider, adattamento all'esposizione). Le LUT sono un nostro asset, coerente con D-002.
- **Alternative scartate:** solo shader parametrico (difficile ottenere spostamenti di tinta credibili); solo LUT (scatola nera poco modulabile, e gli effetti fisici vanno comunque calcolati a parte).
- **Costo aggiuntivo stimato:** ~1–2 settimane-persona per la catena di generazione delle LUT.

### D-004 — Percorso RAW ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **RAW dopo l'MVP.**
  - L'MVP sviluppa la foto dal JPEG/YUV di `ImageCapture`, con l'ancoraggio cromatico (D-001).
  - Il motore (`:filmengine`) viene progettato con un **ingresso astratto** (sorgente immagine + metadati), così il RAW (CameraX `OUTPUT_FORMAT_RAW_JPEG`) si aggiunge in una milestone successiva senza ristrutturazioni.
  - Lo spike sul dispositivo verifica comunque se il RAW è disponibile sul telefono di test e quanto migliora il risultato.
- **Motivazione:** il RAW non è disponibile su molti telefoni per le app di terze parti. Richiede uno sviluppo del RAW proprio (+3–5 settimane-persona) e peggiora le scene notturne senza fusione multi-frame. Il mirino resta comunque sul flusso video.
- **Alternative scartate:** RAW nell'MVP come opzione "pro" (allunga l'MVP e raddoppia la pipeline da tarare); solo RAW (escluderebbe molti dispositivi).

### D-005 — Framework dell'interfaccia ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **Jetpack Compose** per tutta la UI. Il mirino OpenGL è integrato tramite una superficie dedicata (`SurfaceView` / `AndroidExternalSurface`), con i componenti `camera-compose` di CameraX dove utili (gesti di zoom e messa a fuoco).
- **Motivazione:** standard attuale per le nuove app Android, componenti camera stabili in CameraX 1.7, animazioni semplici (contatore, rullino, sviluppo). La UI è indipendente dal motore fotografico.
- **Alternativa scartata:** View XML (legacy, più verboso, animazioni più laboriose).

## Stack tecnologico approvato (riepilogo D-001…D-005)

Kotlin · Jetpack Compose · CameraX 1.7 (+ Camera2Interop) · OpenGL ES 3 (renderer proprio, stesso shader per mirino e foto, ancoraggio cromatico) · look ibrido shader + LUT 3D generate da noi · codice proprietario, clean-room · RAW dopo l'MVP.

## Approvate — Fase 3 (funzionalità)

### F-001 — Modello d'esperienza ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **C — rullino flessibile.**
  - La metafora del rullino è il cuore dell'app: si "carica" una pellicola, c'è il contatore degli scatti, lo sviluppo è animato.
  - I vincoli (limite di scatti, attesa prima dello sviluppo, cambio di pellicola a metà rullino) sono **impostazioni regolabili**, non obblighi.
  - Il rullino è un'entità del database locale e la pellicola è una sua proprietà.
- **Proposte collegate, ancora da confermare in decisioni successive:**
  - scelta di stile al primo avvio ("Usa e getta": 27 scatti, una pellicola, attesa breve / "Libero": foto subito, pellicola cambiabile);
  - stile di default "Usa e getta" con un'attesa di qualche ora (durata da definire);
  - niente funzioni social nell'MVP.
- **Motivazione:** il modello A è affollatissimo su Android; il modello B puro genera frustrazione e abbandono (Gudak, Dispo, Lapse); il mercato converge su vincoli opzionali (Flashback One35, NOMO PRO, Patchy, WorthWait). Fonte: `docs/research/research_competitors.md`.
- **Alternative scartate:** A, fotocamera libera (nessuna identità, mercato saturo); B, usa e getta puro (vincoli obbligatori = abbandono).

### F-002 — Struttura dei preset ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **preset curati, costruiti a strati.**
  - L'utente sceglie **un solo preset**.
  - Internamente ogni preset è composto da strati: **pellicola** (curva, LUT di carattere, grana) + **ottica/corpo** (vignettatura, morbidezza, aberrazione, distorsione) + **laboratorio** (scansione stile Frontier/Noritsu, neri, nitidezza) + sovrimpressioni opzionali (data).
  - Il **flash è un controllo separato**, valido per qualsiasi preset.
  - Gli strati restano predisposti per una futura combinazione libera pellicola × fotocamera (funzione avanzata o a pagamento).
- **Motivazione:** una sola scelta per l'utente; nessun doppione nel catalogo; credibilità fisica (separazione delle cause da `research_film_aesthetics.md`); evoluzione verso la combinazione libera senza riscritture.
- **Alternative scartate:** preset monolitici (duplicazioni, nessuna evoluzione); pellicola × fotocamera già nell'MVP (due scelte per l'utente, 15+ combinazioni da tarare).

### F-003 — Set di preset dell'MVP ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **sei preset**, con nomi descrittivi provvisori (nomi commerciali da decidere in Q-05).

| # | Preset | Pellicola (ispirazione) | Ottica / corpo | Laboratorio |
|---|---|---|---|---|
| 1 | Usa e getta | consumer ISO 800 (calda, grana grossa) | plastica: vignettatura forte, angoli morbidi, CA, barilotto | Frontier-like |
| 2 | Dorato | famiglia Gold 200 | compatta leggera | Noritsu-like |
| 3 | Ritratto | famiglia Portra 400 | ottica pulita | Noritsu-like |
| 4 | Vivido | famiglia Ultramax 400 | compatta | Frontier-like |
| 5 | Verde | famiglia Superia 400 | compatta | Frontier-like |
| 6 | Anni '90 | consumer leggermente invecchiata | compatta point-and-shoot | Frontier-like + data stampata attiva |

- **Motivazione:** copre tutti i look dell'elenco iniziale senza doppioni ("Flash Party" = Usa e getta + flash; "Warm Summer" = Dorato). È coerente con le immagini richieste nella Fase 5. Taratura stimata in 2–4 settimane, già inclusa nell'MVP.
- **Rimandati:** bianco e nero; slider "età / pellicola scaduta" valido per tutti i preset.
- **Alternativa scartata:** quattro preset (avrebbe lasciato fuori Ultramax e Anni '90).

### F-004 — Controlli della fotocamera ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **essenziali + extra discreti.**
  - **Essenziali (visibili):** pulsante di scatto; flash (auto/acceso/spento); fotocamera frontale/posteriore; zoom; tocco per mettere a fuoco.
  - **Extra (gesti o menu compatto):** compensazione dell'esposizione (scorrere su/giù sul mirino); blocco di esposizione e messa a fuoco (pressione prolungata); autoscatto 3 s / 10 s.
  - **Automatismi invisibili:** leggera sottoesposizione per proteggere le alte luci; blocco AE/AWB allo scatto (richiesto dall'ancoraggio, D-001).
- **Alternative scartate:** solo essenziali (mancano controlli usati spesso); controlli manuali ISO/tempo/WB (contro l'identità del prodotto; eventualmente con il RAW, dopo l'MVP).
- **Zoom:** deciso in F-006 (obiettivi fissi).

### F-005 — Sviluppo nello stile "Usa e getta" ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **sviluppo a fine rullino.**
  - Le foto si sbloccano quando il rullino è finito.
  - Il pulsante **"Sviluppa ora"** chiude il rullino in anticipo.
  - Dopo la chiusura c'è un tempo "in laboratorio" con animazione: default 1 ora, regolabile tra immediato, 1 ora e 24 ore.
  - Nello stile "Libero" le foto sono immediate.
- **Implicazione tecnica:** l'elaborazione ad alta risoluzione può avvenire in background subito dopo lo scatto, con le foto nascoste fino allo sviluppo. L'attesa "narrativa" assorbe quindi i tempi di elaborazione (D-001). Serve una notifica locale a sviluppo pronto.
- **Alternative scartate:** ogni foto con la propria attesa (si perde il senso del rullino); orario fisso stile Dispo (rigido, aggirato con annunci e abbonamenti).

### F-006 — Regole dello stile "Usa e getta" + zoom ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:**
  - **27 scatti** per rullino.
  - **Pellicola non cambiabile** a metà rullino (nello stile "Libero" sì).
  - **Flash automatico** di default.
  - **Data stampata disattivata**, tranne nel preset Anni '90; attivabile su qualsiasi preset.
  - **Notifica** a sviluppo pronto.
  - **Scelta dello stile** ("Usa e getta" / "Libero") al primo avvio, modificabile nelle impostazioni.
  - **Nessuna funzione social** nell'MVP; solo condivisione standard di Android.
  - **Zoom (chiude Q-10):** obiettivi fissi; principale + grandangolo se disponibile; niente zoom digitale continuo; frontale fisso.
- **Motivazione:** fedeltà all'esperienza usa e getta (ottica fissa ~30 mm, rullino da 27), qualità (niente zoom digitale prima dell'effetto), nessun obbligo frustrante.
- **Alternative scartate:** 24 o 36 scatti; cambio pellicola libero; flash sempre acceso; data sempre attiva; zoom digitale libero.

### F-007 — Rullino e salvataggio ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **foto finali in galleria, originali privati.**
  - Prima dello sviluppo le foto restano private e nascoste, anche alla galleria.
  - Allo sviluppo la foto finale va nella galleria del telefono (MediaStore), in un album dedicato all'app.
  - L'**originale** (prima dell'effetto film) resta nello spazio privato dell'app. Nel rullino è disponibile il confronto originale/elaborata e in futuro il ri-sviluppo con preset aggiornati.
  - Un'impostazione permette di non conservare gli originali o di eliminarli automaticamente dopo un certo tempo.
  - EXIF della foto finale: data e ora, dati di scatto, nome del preset, nome dell'app. Nel rullino ogni foto mostra preset, data e ora.
- **Costo:** ~3–5 MB in più per foto (~100 MB per rullino da 27), gestibile con l'impostazione di pulizia.
- **Alternative scartate:** solo foto finali (niente confronto né ri-sviluppo); tutto in galleria (doppioni).

### F-008 — Flash ✅ (chiude Q-06)
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **flash combinato.**
  - **LED reale** quando serve; per la fotocamera frontale, flash con lo schermo (supportato da CameraX).
  - Sulle foto con flash si applica uno **strato "flash da usa e getta"**: punto caldo sul soggetto, caduta dello sfondo, contrasto di temperatura flash/ambiente.
  - Separazione soggetto/sfondo: ~~segmentazione della persona~~ → **coppia senza flash / con flash** (F-008a, 2026-12-19).
  - Con il flash attivo, il mirino mostra un'**anteprima approssimata** dello strato flash.
  - **Ancoraggio cromatico disattivato** sugli scatti con flash (D-001).
- **Costo:** ~1–1,5 settimane-persona; il realismo va verificato con le immagini della Fase 5.
- **Alternative scartate:** solo flash reale (risultato debole e dipendente dal telefono, nessuna anteprima); solo flash simulato (non crea luce al buio, rischio di effetto finto).

### F-008a — Flash: come distinguere ciò che il flash illumina dallo sfondo — ✅ APPROVATA (2026-12-19): opzione A
F-008 indicava la segmentazione della persona (ML Kit, termini da verificare). Verifica fatta e alternative:

| Opzione | Licenza / dati | Pro | Contro |
|---|---|---|---|
| **A. Coppia "senza flash / con flash"** (fotogramma del mirino allo scatto + foto col flash; la differenza è la luce del flash) | Nessuna dipendenza | Fisicamente corretta; funziona su persone, gruppi, animali, oggetti; niente dati a terzi | Anteprima nel mirino solo generica; se soggetto o telefono si muovono la mappa è meno precisa (è comunque morbida, a bassa risoluzione) |
| **B. MediaPipe Selfie Segmenter** | Codice Apache 2.0; modello dichiarato Apache 2.0 sul model card (da riconfermare prima di adottarlo) | Maschera anche nel mirino (circa 34 ms su Pixel 6) | Solo persone; qualche MB in più; bordi da curare |
| **C. ML Kit Selfie Segmentation** | Termini Google APIs, closed source, nessun reverse engineering; **invia metriche d'uso a Google** (da dichiarare agli utenti) | Come B, integrazione semplice | Solo persone; dipendenza chiusa; obblighi di informativa |

Fonti:
- ML Kit: developers.google.com/ml-kit/terms (14/05/2025);
- MediaPipe: developers.google.com/edge/mediapipe/solutions/vision/image_segmenter.

Raccomandazione di Claude: **A**. Se il mirino dovesse risultare troppo approssimativo, si può aggiungere B più avanti. **Decisione del PO: A.** Modifica F-008: niente segmentazione della persona, si usa la coppia senza flash / con flash. B resta un possibile aggiunta futura per l'anteprima.

### F-008b — Flash: esposizione degli scatti col flash — ✅ APPROVATA (2026-12-20): opzione A con ripiego
Problema emerso dalla prima prova sull'S25 (0.5.0): col flash il telefono espone a lungo e alza le ombre. Il risultato è velato, il fondo resta visibile e c'è mosso con immagini doppie.

| Opzione | Pro | Contro |
|---|---|---|
| **A. Tempo fisso corto** (~1/100 s, ISO scelto, LED) | Fondo scuro e soggetto nitido già nella foto, come un usa e getta | Richiede l'esposizione manuale (non tutti i telefoni); il LED del telefono è molto più debole di un vero flash |
| **B. Compensazione −1,5 EV** col flash automatico del telefono | Funziona su quasi tutti i telefoni | Il telefono decide comunque tempi e ombre; risultato meno controllabile |

**Decisione del PO: A**, con **ripiego automatico su B** quando il telefono non supporta o non conferma l'esposizione manuale. Il PO ha chiesto se questo è un problema per una futura pubblicazione sul Play Store per altri telefoni. Risposta: il comportamento varia da telefono a telefono. Per questo servono il controllo delle capacità, la verifica dai metadati a ogni scatto e il ripiego, già nel prototipo; prima della pubblicazione serviranno prove su più telefoni.

Dettaglio tecnico (scelto in implementazione): CameraX 1.7 permette impostazioni Camera2 solo-foto, ma fissate quando si collega la camera. Cambiarle a ogni scatto (in AUTO il flash si decide al momento) richiederebbe di ricollegare la camera, con un ritardo di scatto. Quindi il LED è acceso come torcia per pochi fotogrammi, con l'esposizione manuale, e la foto parte solo quando i metadati confermano tempo e LED. Se la torcia risultasse troppo debole, la variante con impulso singolo (solo in SÌ, ricollegando la camera) è il passo successivo da discutere.

### F-011 — Rifare da capo i preset — ✅ APPROVATA (2026-12-23): metodo A
Motivo: il PO trova brutti i preset attuali, per quattro difetti: colori finti, immagini slavate e piatte, aspetto troppo digitale, preset tutti uguali. Vanno rifatti tutti, lista compresa.

**Metodo A.** Il motore attuale usa guadagni, saturazione globale e velature additive. Al suo posto entra un modello di pellicola in due stadi:
- **negativo**: curve di densità diverse per ogni strato, con piede e spalla, più l'interazione tra gli strati;
- **stampa o scansione di laboratorio**.

Il modello genera una LUT 3D che mirino e foto usano allo stesso modo, quindi la coerenza resta (D-001).

Restano invariati, in shader:
- grana, che diventa dipendente dalla luminanza;
- alone;
- vignettatura;
- ottica.

In più, si prova a ridurre l'elaborazione del Samsung allo scatto (nitidezza, riduzione del rumore, mappatura dei toni). Quanto si riesca davvero va verificato sull'S25.

Piano, con approvazione a ogni passo:
1. nuova lista dei preset;
2. fogli di confronto offline;
3. integrazione nell'app e prova sull'S25.

Le alternative B (ritocco dei parametri a mano) e C (calibrazione su scatti a pellicola) sono state scartate. C resta possibile in seguito, per rifinire (Q-08).

### F-011a — Nuova lista dei preset — ✅ APPROVATA (2026-12-23)
Proposta: 6 pellicole molto diverse tra loro, ciascuna con un uso chiaro. I nomi sono provvisori e descrittivi: nessun marchio (P-001).
1. **Usa e getta** (800): la firma dell'app. Pensata per il flash, con ombre verde-ciano, colori pieni, grana grossa e ottica morbida con vignettatura.
2. **Oro** (200): pellicola amatoriale calda. Pelle dorata, gialli e rossi forti, blu contenuti, sole del pomeriggio.
3. **Ritratto** (400): contrasto morbido, toni pastello, pelle fedele, alte luci che non bruciano, grana fine.
4. **Diapositiva** (100): neri profondi, contrasto alto, colori saturi, cieli blu intensi. Per paesaggi in pieno sole.
5. **Notte** (800, bilanciata per luce artificiale): fredda alla luce del giorno, con aloni rossi attorno alle luci. Per sere e interni.
6. **Bianco e nero** (400): grana marcata, neri pieni, toni medi ricchi.

Cambiamenti rispetto ad oggi:
- escono Vivido, Verde, Anni '90 e Compatta;
- la data stampata diventa un'opzione attivabile su ogni pellicola, invece che una caratteristica di Anni '90;
- l'alone e l'ottica economica di Compatta restano disponibili come elementi da usare dentro le nuove pellicole.

### F-011b — "Digitale 2000" al posto di Ritratto — ✅ APPROVATA (2026-12-23)
Il PO ha chiesto quale preset desse l'effetto di una foto da fotocamera digitale. Nessuno dei sei lo dava, così ha chiesto di aggiungerlo al posto di quello che convinceva meno a Claude: Ritratto, troppo vicino al difetto "slavato".

"Digitale 2000" (nome provvisorio) imita una compatta digitale dei primi anni 2000 e non una pellicola:
- bilanciamento del bianco freddo e pulito;
- contrasto e colori lucidi;
- neri puliti;
- alte luci che bruciano di colpo, grazie al nuovo parametro `clipPoint` del modello.

Nitidezza artificiale, rumore digitale e flash duro andranno nello shader al passo 3. La data stampata resta un'opzione, come per tutte le pellicole (F-011a).

L'effetto della macchina Flashback, cioè pellicola economica più flash, resta il compito di Usa e getta. Il nome "Flashback" non si usa: è un marchio.

### M-F011.3 — Passo 3: le nuove pellicole nell'app — ✅ APPROVATA (2026-12-23): tutte e quattro le scelte
Il PO ha chiesto di passare al passo 3. Prima di implementarlo, Claude propone come farlo. Il piano è in `docs/PROTOTYPE_PLAN.md`, sezione "F-011 · passo 3 (proposta)".

Decisioni approvate:
- i vecchi preset e le parti del motore che sostituiscono vengono rimossi, senza convivenza;
- la riduzione dell'elaborazione Samsung diventa un interruttore A/B nelle impostazioni del prototipo, e si decide dopo la prova;
- la data stampata diventa un'impostazione globale;
- nitidezza artificiale e rumore digitale di Digitale 2000 vengono resi nello shader.

### F-009 — Direzione visiva dell'interfaccia ✅
- **Stato:** APPROVATA dal product owner il 2026-12-18, dopo aver visto i mockup (`docs/mockups/ui_directions/`).
- **Decisione:** **C — Analogico tattile.**
  - Mirino grande (quasi a tutto schermo) con angoli da inquadratura.
  - Contatore meccanico a cifre; scheda del rullino caricato con la sua bobina; otturatore ben riconoscibile; gesto opzionale di avanzamento.
  - Rullino come provino a contatto (perforazioni, numeri di fotogramma) e stato "in laboratorio" con tempo rimanente.
  - Suono e vibrazione dell'otturatore.
  - Palette e caratteri retrò ma propri, lontani dal giallo e rosso di Kodak (rischio di imitare l'identità visiva di un marchio). Quelli dei mockup sono provvisori.
- **Alternative scartate:** A scheuomorfica (il mirino piccolo nasconde l'anteprima fedele); B minimale (poca identità). Elementi di A (busta del laboratorio) restano ispirazione possibile.

### P-001 — Nome del prodotto ✅ (chiude Q-02 e Q-05 per ora)
- **Stato:** APPROVATA dal product owner il 2026-12-18.
- **Decisione:** **nome provvisorio** per prototipo e sviluppo; nome definitivo prima della pubblicazione, dopo le ricerche sui marchi (UE/USA) e la verifica sugli store.
  - Nome in codice dell'app: **"Rullino (provvisorio)"**. Il repository resta `flashback-camera` (uso interno).
  - Anche i preset mantengono i nomi descrittivi provvisori (Usa e getta, Dorato, Ritratto, Vivido, Verde, Anni '90). I nomi commerciali si decidono insieme al nome dell'app.
  - Nota tecnica: l'identificativo del pacchetto Android (`applicationId`) non si può cambiare dopo la prima pubblicazione su Play Store, quindi va fissato insieme al nome definitivo.
- **Motivo:** "Flashback" coincide con un prodotto commerciale dello stesso settore (Flashback One35 e la sua app). Il nome compare in pochi punti del codice, quindi cambiarlo dopo costa poco.

### M-P4 — Piano del prototipo (Fase 4) — ✅ APPROVATA (2026-12-18)
- **Decisione:** il prototipo segue `docs/PROTOTYPE_PLAN.md`: quattro milestone (P4.1 → P4.4), ciascuna verificata e mostrata prima di passare alla successiva.

### M-P4.2 — Preset del mirino: prima i parametri — ✅ APPROVATA (2026-12-18)
- **Decisione:** in P4.2 i sei preset sono solo **valori regolati a mano** del motore parametrico (curva, dominante, saturazione, viraggio ombre/luci, grana, vignettatura, ottica leggera).
  - Le LUT (D-003) arrivano dopo, con la Fase 5 e con le eventuali scansioni reali (Q-08).
  - Il punto di aggancio per la LUT è già nella pipeline, con intensità 0.
- **Motivo:** milestone più breve, preset giudicabili subito sul telefono; senza scansioni reali una calibrazione via LUT sarebbe comunque approssimativa.

### M-P4.3 — Scatto con lo stesso shader — ✅ APPROVATA (2026-12-18)
- **Decisione:** piano P4.3 di `docs/PROTOTYPE_PLAN.md`:
  - cattura con ViewPort comune e blocco AE/AWB;
  - foto a piena risoluzione elaborata dallo stesso shader;
  - ancoraggio cromatico base;
  - data in sovrimpressione con proporzioni relative;
  - salvataggio in galleria con EXIF, originale privato;
  - schermata di confronto mirino/foto con le metriche.
- **Provvisorio approvato:** in P4.3 le foto vanno subito in galleria; l'attesa dello sviluppo (F-005) arriva in P4.4.

### F-010 / M-P4.F1 — Preset "Compatta" (alone, ottica economica, LUT procedurale) — ✅ APPROVATA (2026-12-18)
- **Richiesta del PO:** un filtro con la resa delle foto della fotocamera commerciale vista su Instagram.
- **Approvato:** piano P4.F1 in `docs/PROTOTYPE_PLAN.md`:
  - nuovo stadio "alone" (halation + bloom) uguale in mirino e foto;
  - distorsione a barilotto;
  - **slot LUT attivato** con una LUT 17³ generata dal nostro codice (verdi spenti);
  - **settimo preset "Compatta"** (nome provvisorio), che modifica F-003 (da sei a sette preset).
- **Vincoli:**
  - D-002 clean-room, niente codice né LUT di terzi;
  - nessun nome o marchio della fotocamera commerciale (P-001 / Q-11);
  - le foto di Instagram sono di terzi: solo riferimento visivo, mai nel repository né come dati di taratura.
- **Esclusi:** infiltrazioni di luce (da discutere a parte); flash → P4.F2 (da dettagliare).

### M-P4.4 — Rullino, laboratorio, impostazioni, interfaccia — ✅ APPROVATA (2026-12-20)
Piano proposto in `docs/PROTOTYPE_PLAN.md` (sezione P4.4): tre sotto-milestone (P4.4a rullino e laboratorio, P4.4b impostazioni e primo avvio, P4.4c interfaccia "analogico tattile"). Approvate anche le due nuove dipendenze Apache 2.0: **Room** (rullini) e **WorkManager** (fine del laboratorio ad app chiusa). Si parte da P4.4a.

### T-001 — Test automatici e verifica indipendente — ✅ APPROVATA (2026-12-20)
- **Robolectric** (MIT): fa girare il codice Android in test sul computer di sviluppo. Usato per database, laboratorio con WorkManager e pubblicazione.
- **Roborazzi** (Apache 2.0): immagini delle schermate Compose, salvate in `app/src/test/screenshots`. `verifyRoborazziDebug` fallisce se una schermata cambia senza volerlo.
- Entrambe sono dipendenze **solo di test**, non finiscono nell'app. Insieme a loro: `androidx.test`, `work-testing` e `compose-ui-test` (Apache 2.0).
- **Agente verificatore:** a ogni milestone un agente separato legge solo i requisiti approvati, controlla codice e test e scrive un rapporto. Non conosce le scelte di chi ha scritto il codice. Una volta per milestone.
- Per scaricare i file grandi di Maven Central, la rete della sessione ora permette anche `gcp.mirrors.maven.org`, il mirror ufficiale di Maven Central.
- **Non coperto:** fotocamera, flash e GPU reali. Restano le prove sull'S25. Il collegamento diretto del telefono (opzione 3) non è stato scelto per ora.

## In discussione

(nessuna)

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
| Riuso diretto del codice di flashback-raw-editor | Python/WGSL desktop, licenza GPL-3.0 (vedi D-002) |

## Questioni aperte

| ID | Questione | Quando |
|----|-----------|--------|
| Q-11 | Nome definitivo dell'app e dei preset (ricerca marchi UE/USA, verifica store) | Prima della pubblicazione |
| Q-08 | Hai scansioni di rullini veri (o coppie pellicola/digitale) per tarare i look? | Prima della Fase 5 |

## Note di processo

- 2026-12-18: **P-001 approvata** (nome provvisorio). Q-02 e Q-05 confluite in Q-11. Fine della Fase 3 per le decisioni necessarie al prototipo; restano aperti impostazioni di dettaglio e monetizzazione (non bloccanti). Proposto il piano della Fase 4 (`docs/PROTOTYPE_PLAN.md`).
- 2026-12-18: verificato che l'ambiente cloud blocca `dl.google.com` (Android SDK); da risolvere prima della Fase 4.
- 2026-12-18: **M-P4 approvata.** `dl.google.com` aggiunto all'ambiente cloud (approvato dal PO). Inizio milestone P4.1.
- 2026-12-18: **P4.1 completata** (vedi `docs/PROTOTYPE_PLAN.md`, "Stato delle milestone"). Primo APK di debug consegnato. In attesa della verifica sul telefono prima di P4.2.
- 2026-12-18: il PO ha installato l'APK P4.1: **il mirino funziona** (l'orientamento non era stato verificato: vedi correzione sotto). Modello del telefono ancora da indicare (Q-07).
- 2026-12-18: **Q-07 risolta:** dispositivo di test **Samsung Galaxy S25**. M-P4.2 approvata (prima i parametri); inizio P4.2.
- 2026-12-18: **P4.2 completata** (sei preset, parità GPU/CPU ≤ 0,24 LSB). In attesa della verifica sul Galaxy S25 prima di P4.3.
- 2026-12-18: **Bug segnalato dal PO:** l'immagine nel mirino era ruotata rispetto al telefono.
  - Causa (verificata nel sorgente androidx, `PreviewTransformation.getRemainingRotationDegrees()` e `SurfaceRequest.TransformationInfo.hasCameraTransform()`): collegata direttamente alla fotocamera, la matrice della SurfaceTexture ruota già il buffer nell'orientamento naturale del telefono. Lo shader applicava di nuovo `rotationDegrees` e ruotava due volte.
  - Correzione: `FrameGeometry` separa la rotazione totale (formato della foto) da quella che resta allo shader (solo la rotazione del display). Aggiunto un test. APK 0.2.1.
- 2026-12-18: il PO conferma sul Galaxy S25 che con l'APK 0.2.1 **l'immagine nel mirino è dritta**.
- 2026-12-18: il PO giudica **belli i sei preset** sul Galaxy S25; nessun problema di fluidità segnalato. Richiesta: mirino leggermente più grande. Margini laterali del mirino ridotti da 16 a 4 dp (circa +7% per lato, +15% di area); le altre righe mantengono il margine. APK 0.2.2.
- 2026-12-18: **P4.3 completata** (scatto con lo stesso shader, ancoraggio base, metriche, salvataggio). Dipendenze aggiunte, entrambe Apache-2.0: `kotlinx-coroutines-android` 1.9.0 (già presente in modo indiretto) e `androidx.exifinterface` 1.4.2. In attesa della verifica sul Galaxy S25 prima di P4.4.
- 2026-12-18: **prima misura reale P4.3 sul Galaxy S25** (interno, luce fluorescente, preset Ritratto):
  - inquadratura 100% (spostamento 0,0);
  - luminanza −0,00 stop ✓;
  - ΔE2000 2,27 ✗ (obiettivo ≤ 2), contro 4,30 senza ancoraggio;
  - ancoraggio con diagonale R 1,00 G 0,99 B 1,11 su 2995 campioni;
  - foto 3060×4080, sviluppo in 603 ms.
  - Lo scatto funziona end-to-end; orientamento, ritaglio ed esposizione sono coerenti.
- 2026-12-18: **altre misure P4.3** (S25):

  | Scena | Preset | ΔE2000 | Senza ancoraggio | Luminanza (stop) | Inquadratura | Sviluppo |
  |---|---|---|---|---|---|---|
  | Interno, luce fluorescente | Ritratto | 2,27 ✗ | 4,30 | −0,00 | 100% | 603 ms |
  | Stanza, poca luce | Dorato | 1,95 ✓ | 2,27 | −0,07 | 98,96% | 860 ms |
  | Ritratto, luce mista | Anni '90 | 1,78 ✓ | 2,34 | −0,00 | 98,96% | 690 ms |

  - Media ΔE 2,00; l'ancoraggio riduce sempre lo scarto.
  - La data di Anni '90 è impressa correttamente nella foto.
- 2026-12-20: **T-001 approvata** (Robolectric, Roborazzi, agente verificatore).

- 2026-12-20: **P4.4a implementata** (0.6.0-p4.4a): rullino in Room, laboratorio con WorkManager e notifica, schermata Rullini, impostazioni provvisorie. Da verificare sull'S25.

- 2026-12-20: **P4.4 approvata** (tre sotto-milestone, Room e WorkManager). Inizio di P4.4a.

- 2026-12-20: **P4.F2 verificata sull'S25 (0.5.1) e accettata dal PO.** Tutti gli scatti col flash a tempo fisso con LED (1/100 s, ISO 802), nessun ripiego, fondo scuro, niente immagini doppie. Restano note minori: oggetti molto vicini bruciati e qualche foto morbida da capire. Il PO considera accettabili il ritardo dello scatto e la scritta "⚡ flash" nel mirino.

- 2026-12-20: **F-008b approvata** (opzione A, tempo fisso col LED, con ripiego automatico su B, compensazione −1,5 EV). Implementata in 0.5.1-p4.f2 insieme alla correzione dell'ancoraggio sugli scatti mossi. Da provare sull'S25.

- 2026-12-19: **P4.F2 implementata** (0.5.0-p4.f2): flash AUTO/SÌ/NO, mappa del flash dalla coppia senza/con flash, strato "usa e getta", anteprima approssimata. Manca la prova sull'S25. Scelte di dettaglio in `docs/PROTOTYPE_PLAN.md`:
  - AUTO legge dall'anteprima se l'esposizione chiede il flash;
  - la mappa è relativa;
  - +1 stop sul soggetto, solo nell'anteprima.

- 2026-12-19: **P4.F2 approvata** (piano in `docs/PROTOTYPE_PLAN.md`, AUTO predefinito).

- 2026-12-19: **F-008a approvata** (opzione A: coppia senza flash / con flash, nessuna libreria di segmentazione).

- 2026-12-19: **P4.F1 verificata sull'S25 e accettata dal PO**:
  - Compatta, luce artificiale calda: ΔE 2,15 (2,22 senza ancoraggio), luminanza −0,06 stop, inquadratura 98,96%, sviluppo 979 ms;
  - lo scarto colore è lo stesso tipo di P4.3 (elaborazione locale del telefono).

- 2026-12-18: **P4.F1 implementata** (0.4.0-p4.f1): alone multi-passaggio, distorsione, LUT procedurale, preset "Compatta". Verifiche fuori dal telefono superate (vedi `docs/PROTOTYPE_PLAN.md`); manca la prova sull'S25.
  - Scelta di dettaglio: l'halation si aggiunge solo attorno alle luci e il bloom sposta energia, così le zone chiare uniformi non prendono dominanti.

- 2026-12-18: **P4.F1 approvata** (preset "Compatta", alone, LUT procedurale; settimo preset). Inizio implementazione.

- 2026-12-18: il PO ha condiviso foto pubbliche (Instagram, di terzi) scattate con la fotocamera commerciale "Flashback" e chiede un filtro con quella resa. Aperta la discussione **F-010** (vedi "In discussione").

- 2026-12-18: **F-009 approvata** (direzione visiva analogico tattile).

- 2026-12-18: creati i mockup delle tre direzioni UI per F-009.

- 2026-12-18: **F-008 approvata** (flash combinato). Q-06 risolta.

- 2026-12-18: **F-007 approvata** (foto finali in galleria, originali privati).

- 2026-12-18: **F-006 approvata** (regole dello stile "Usa e getta"; obiettivi fissi). Q-10 risolta.

- 2026-12-18: **F-005 approvata** (sviluppo a fine rullino, "Sviluppa ora", laboratorio 1 h regolabile).

- 2026-12-18: **F-004 approvata** (controlli essenziali + extra discreti). Il comportamento dello zoom resta aperto (Q-10).

- 2026-12-18: **F-003 approvata** (sei preset).

- 2026-12-18: **F-002 approvata** (preset curati a strati, flash come controllo separato).

- 2026-12-18: **F-001 approvata** (rullino flessibile). Le proposte di dettaglio (stile al primo avvio, default, attesa, niente social) restano da confermare.

- 2026-12-18: il PO ha chiesto di approfondire le **app concorrenti** prima di decidere F-001. Aggiunto `docs/research/research_competitors.md`.

- 2026-12-18: **D-005 approvata** (Jetpack Compose). Fine della discussione tecnologica di base (Fase 2); inizio della Fase 3.

- 2026-12-18: **D-004 approvata** (RAW dopo l'MVP, ingresso astratto nel motore). Q-04 risolta.

- 2026-12-18: **D-003 approvata** (look ibrido shader + LUT generate da noi). Q-03 risolta.

- 2026-12-18: **D-002 approvata** (codice proprietario, reimplementazione clean-room). Q-01 risolta.

- 2026-12-18: **D-001 approvata** (B + ancoraggio cromatico). Q-09 risolta e incorporata in D-001.

- 2026-12-18: il PO ha chiesto di approfondire la **coerenza mirino/foto** prima di decidere D-001. Aggiunto `docs/research/consistency_deep_dive.md`.

- 2026-12-18: Fase 1 completata.
  - Il repository principale era vuoto. Sono stati aggiunti **solo documenti** (nessun codice applicativo): `PRODUCT_VISION.md`, `TECHNICAL_RESEARCH.md`, `DECISIONS.md` e `docs/research/` (i report di dettaglio delle tre ricerche delegate).

- 2026-12-23: il PO trova brutti i preset (colori finti, slavati, troppo digitali, tutti uguali) e chiede di rifarli da capo. Aperta F-011; prima decisione: il metodo.
- 2026-12-23: il PO approva il metodo A per F-011. Proposta F-011a (lista dei preset).
- 2026-12-23: il PO approva la lista F-011a (6 pellicole, data come opzione).
- 2026-12-23: il PO approva il passo 2 di F-011 (fogli offline), con foto libere più sue. Le sue foto vanno in un repository privato separato, perché questo repository è pubblico. Prima bozza: `docs/lookdev/f011_bozza1.html`.
- 2026-12-23: il PO trova le pellicole poco diverse (bozza 3, differenze molto più marcate) e chiede il parere di Claude. Approvata F-011b: "Digitale 2000" al posto di Ritratto.
- 2026-12-23: il PO approva il passo 3 di F-011 (M-F011.3).
