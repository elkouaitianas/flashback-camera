# Fase 4 — Piano del prototipo Android (approvato il 2026-12-18)

> Stato: **in attesa di approvazione** del product owner. Nessun codice è stato scritto.
> Base: decisioni D-001…D-005, F-001…F-009, P-001 in `DECISIONS.md`.

## Obiettivo

Un'app **installabile sul tuo telefono** che faccia capire l'esperienza reale:
- usa la fotocamera vera, con l'effetto calcolato **davvero** nel mirino;
- scatta foto ad alta risoluzione elaborate con lo stesso effetto;
- percorre tutto il flusso: carica la pellicola → scatta → fine rullino → laboratorio → rullino.

Non è l'app finale. I look sono una **prima approssimazione non tarata**: la taratura avviene nella Fase 5, con le LUT generate da noi.

## Cosa conterrà

| # | Schermata / funzione | Stato nel prototipo |
|---|----------------------|---------------------|
| 1 | Fotocamera (direzione "analogico tattile") | ✅ Funzionante |
| 2 | Mirino con effetto in tempo reale (OpenGL ES) | ✅ Funzionante: curva tonale, colore per preset, grana, vignettatura, morbidezza. Effetti fisici avanzati semplificati |
| 3 | Sei preset ("carica pellicola") | ⚠️ Parametri di prima approssimazione, senza LUT tarate (Fase 5) |
| 4 | Flash (auto/acceso/spento) | ✅ LED reale · ❌ strato "flash usa e getta" e anteprima del flash non ancora |
| 5 | Scatto + contatore meccanico 27 pose | ✅ Funzionante |
| 6 | Foto ad alta risoluzione con lo stesso shader | ✅ Funzionante (percorso B) · ⚠️ ancoraggio cromatico in versione base |
| 7 | Sviluppo a fine rullino + "Sviluppa ora" + laboratorio | ✅ Funzionante, con un'opzione "attesa breve per test" |
| 8 | Rullino (provino a contatto, originale/elaborata, info preset e data) | ✅ Funzionante |
| 9 | Salvataggio in galleria + EXIF + originali privati | ✅ Funzionante |
| 10 | Impostazioni (stile Usa e getta/Libero, attesa, data stampata, originali) | ✅ Funzionante |
| 11 | Controlli extra (esposizione, blocco AE/AF, autoscatto) | ⚠️ Esposizione e autoscatto sì; blocco AE/AF se resta tempo |
| — | Flash simulato con segmentazione, RAW, notifiche, halation completa, nome e grafica definitivi | ❌ Non incluso |

Nell'app ogni funzione simulata o incompleta sarà **segnalata esplicitamente**, con un'etichetta "prototipo" nelle impostazioni.

## Come verifico prima di consegnartelo

- Compilazione e test automatici del motore (parità degli effetti tra mirino e foto a risoluzioni diverse, in unità relative).
- Rendering offscreen degli shader su immagini di prova, confrontati con il riferimento CPU.
- **Non posso provarlo su un telefono vero:** fps, temperatura e coerenza reale li misuriamo sul tuo dispositivo (spike D-001).

## Requisiti operativi

1. **Modello del tuo telefono** (Q-07), per tarare i default e prevedere i limiti (RAW, grandangolo, prestazioni GPU).
2. **Compilazione.** L'ambiente cloud di questa sessione blocca `dl.google.com`, da cui si scarica l'Android SDK. Due strade:
   - aggiungere `dl.google.com` ai siti permessi della sessione (consigliato: posso compilare e testare a ogni passo e mandarti l'APK direttamente qui);
   - in alternativa, compilare con GitHub Actions sul repository, da cui scarichi l'APK.
3. **Installazione:** l'APK di prova va installato permettendo le "origini sconosciute" sul telefono.

## Milestone interne (procedo una alla volta, mostrandoti il risultato di ognuna)

| Milestone | Contenuto |
|-----------|-----------|
| P4.1 | Scheletro del progetto (moduli `:app`, `:camera`, `:filmengine`, `:roll`), mirino CameraX + renderer GLES con un primo effetto → **primo APK** |
| P4.2 | Pipeline film v0 con sei preset, grana e vignettatura in unità relative, test di parità |
| P4.3 | Scatto ad alta risoluzione con lo stesso shader, ancoraggio base, salvataggio + EXIF |
| P4.4 | Rullino, sviluppo, laboratorio, impostazioni, UI "analogico tattile" |

## Stato delle milestone

### P4.1 — Scheletro + mirino con effetto: ✅ completata e verificata dal PO sul telefono (2026-12-18)

**Toolchain:**
- AGP 8.13.2, Gradle 8.14.3 (wrapper), Kotlin 2.3.21
- compileSdk/targetSdk 36, minSdk 26
- CameraX 1.7.0, Compose BOM 2026.06.00

Sono versioni volutamente stabili. AGP 9 e Compose 1.13 richiedono compileSdk 37: aggiornamento da valutare a parte.

**Moduli**

| Modulo | Contenuto | Stato |
|---|---|---|
| `:filmengine` | `FilmLook` (parametri, unità relative all'altezza immagine), `FilmShaders` (GLSL ES 3.00), `FilmRenderer` (GLES 3), `FrameGeometry` (mirino ↔ immagine ↔ buffer), `ToneCurve` (riferimento CPU della curva) | ✅ funziona |
| `:camera` | `FilmViewfinderView` (GLSurfaceView: CameraX Preview → SurfaceTexture OES → shader → schermo), `ViewfinderCamera` (fotocamera posteriore, 4:3) | ✅ compila; ⚠️ non provato su telefono |
| `:roll` | `RollState` (27 pose, contatore) | ✅ solo modello |
| `:app` | Compose: permesso fotocamera, mirino 3:4 con tacche, contatore, interruttore PELLICOLA/ORIGINALE, banner "PROTOTIPO" | ✅ compila |

**Effetto v0 "Usa e getta" (non calibrato), passaggi della pipeline:**
1. linearizzazione sRGB;
2. vignettatura;
3. esposizione;
4. dominante calda;
5. saturazione;
6. curva caratteristica per canale (neri sollevati, alte luci morbide);
7. grana animata, con dimensione relativa all'altezza dell'immagine e più forte nei mezzitoni;
8. dithering.

**Verifiche fatte:**
- `./gradlew test assembleDebug`: build riuscita, 11 test unitari superati (curva, geometria/rotazioni, rullino).
- Lint: nessun errore. Ci sono 9 avvisi: versioni più recenti disponibili, orientamento bloccato in verticale, icona mancante.
- Shader validato con `glslangValidator`.
- Lo **stesso shader** è stato eseguito fuori schermo con Mesa (`tools/shader_preview/render_look.py`) su una carta di prova sintetica. Differenza GPU/CPU della curva ≤ 1,3 LSB (il dithering vale ±1 LSB).

**Non verificato (serve un telefono):**
- orientamento dell'immagine nel mirino (dipende dalla convenzione `rotationDegrees` + matrice della SurfaceTexture);
- fluidità (fps);
- comportamento dopo pausa/ripresa dell'app.

**Simulato o assente in P4.1:**
- nessuno scatto;
- un solo look;
- niente flash né obiettivi;
- l'icona è quella predefinita di Android.

**Nota:** dagli schermi grandi con Android 16 l'orientamento verticale fisso può essere ignorato (su telefono resta valido).

Anteprima su carta di prova sintetica (sinistra originale, destra effetto v0): `docs/prototype/p4.1_look_v0_chart.png`.

### P4.2 — I sei preset nel mirino: ✅ completata, in attesa di verifica sul Galaxy S25

**Decisione:** M-P4.2. Solo parametri regolati a mano; le LUT arrivano dopo.

**Cosa c'è di nuovo**
- **`FilmPresets`:** Usa e getta, Dorato, Ritratto, Vivido, Verde, Anni '90. Ogni preset è solo un insieme di valori di `FilmLook`; il codice del motore resta uno.
- **Pipeline estesa** (un solo corpo shader, `FRAGMENT_BODY`, usato sia dal mirino con texture OES sia, da P4.3, dalla foto con texture 2D):
  - ottica: aberrazione cromatica laterale, morbidezza ai bordi (sfocatura esagonale a 7 campioni, raggio in unità di altezza immagine), vignettatura;
  - emulsione: dominante, saturazione, curva per canale;
  - **punto di aggancio LUT** (D-003): texture 3D identità con intensità 0;
  - laboratorio: viraggio ombre/luci (stile Frontier o Noritsu);
  - grana con dimensione legata alla sensibilità e una quota di grana di colore;
  - dithering.
- **Interfaccia:**
  - striscia dei preset sotto il mirino, con la scelta memorizzata;
  - nome e ISO del preset in alto;
  - anteprima della data in sovrimpressione per Anni '90.

**Verifiche fatte**
- **19 test unitari superati.** Coprono:
  - sei preset con id unici;
  - data in sovrimpressione solo su Anni '90;
  - rampa di grigi monotona e nei limiti per ogni preset;
  - dominante sui grigi moderata (< 0,08);
  - mezzitoni nel mezzo;
  - vignettatura;
  - grana più grossa sulle pellicole più sensibili.
- **Parità GPU/CPU** (`tools/shader_preview/parity_check.py`): 48 campioni per 6 preset, renderizzati con lo shader vero via Mesa e confrontati con `FilmColorReference` (Kotlin). Scarto massimo 0,24 LSB, tolleranza 2 LSB.
- **Correzione fatta grazie ai test:** il test sulla dominante ha bocciato la prima taratura di Dorato (grigi marroni); corretti Dorato e Verde.
- **Lint:** nessun errore.
- **Foglio di confronto** sulla carta sintetica: `docs/prototype/p4.2_presets_chart.png`.

**Correzione 0.2.1:** l'immagine nel mirino era ruotata di 90° (doppia rotazione: la matrice della SurfaceTexture contiene già l'orientamento del sensore). Dettagli in DECISIONS.md.

Orientamento confermato dal PO sul Galaxy S25 con la 0.2.1. Preset giudicati belli dal PO; nessun problema di fluidità segnalato. Mirino ingrandito nella 0.2.2 (margini laterali 4 dp).

**Non verificato (serve il telefono):**
- fluidità con i nuovi effetti (fino a 21 letture di texture per pixel con aberrazione e morbidezza attive);
- resa dei preset su scene reali.

**Approssimato:** la data di Anni '90 nel mirino è disegnata dall'interfaccia, non dallo shader. Nella foto (P4.3) la renderizza la pipeline.

**Non incluso:**
- alone (halation/bloom): richiede un passaggio di sfocatura ampia; da valutare con P4.3;
- flash;
- scatto.

### P4.3 — Scatto con lo stesso shader (PROPOSTA, in attesa di approvazione)

1. **Cattura**
   - `ImageCapture` in modalità qualità massima, nello stesso `UseCaseGroup` con `ViewPort` del mirino: stesso ritaglio del sensore, quindi stessa inquadratura.
   - Allo scatto si bloccano esposizione e bilanciamento del bianco (AE/AWB).
2. **Sviluppo dello scatto**
   - Foto a piena risoluzione elaborata fuori schermo dallo **stesso shader** (`FRAGMENT_2D`), con grana fissa per foto.
   - Nessun limite di qualità dovuto al mirino.
3. **Ancoraggio cromatico (versione base, D-001)**
   - Allo scatto si salva un fotogramma ridotto del mirino, *prima* dell'effetto.
   - Si stima una trasformazione globale (matrice colore + esposizione) che porta la foto sui colori del mirino e la si applica prima dell'effetto.
   - Si disattiva col flash (non ancora presente).
4. **Data in sovrimpressione** (Anni '90): disegnata con le stesse proporzioni relative nel mirino e nella foto.
5. **Salvataggio**
   - JPEG finale nella galleria (album dell'app) con EXIF: data, preset, app.
   - Originale non elaborato nello spazio privato dell'app (F-007).
   - **Provvisorio:** in P4.3 le foto vanno subito in galleria, per poter verificare la coerenza. L'attesa dello sviluppo (F-005) arriva con il rullino in P4.4.
6. **Verifica della coerenza**
   - Schermata di debug "mirino vs foto" che affianca il fotogramma del mirino (con effetto) e la foto finale ridotta.
   - La schermata mostra lo scarto misurato: ΔE2000 medio, luminanza, inquadratura.
   - Obiettivi proposti: ΔE ≤ 2, luminanza ≤ 1/6 di stop, inquadratura ≥ 98%.

### P4.3 — Scatto con lo stesso shader: ✅ completata, in attesa di verifica sul Galaxy S25

**Flusso di uno scatto (`app/Shot.kt`)**
1. **Fotogramma del mirino** (`FilmViewfinderView.snapshot`): l'immagine corrente viene renderizzata fuori schermo alla risoluzione dello stream. Se ne tengono due copie:
   - una **senza effetto**, ridotta a 96 px di larghezza con filtro a media d'area, per l'ancoraggio;
   - una **con effetto**, quella che l'utente ha visto, per il confronto.
2. **Cattura** (`FilmCamera.capture`):
   - blocco AE/AWB via Camera2Interop;
   - `ImageCapture` in qualità massima, circa 12 MP (4080×3060, limite scelto per la memoria), nello stesso `UseCaseGroup` con `ViewPort` 3:4 del mirino;
   - sblocco subito dopo.
3. **Sviluppo** (`PhotoProcessor`, thread e contesto EGL dedicati):
   - si decodifica solo il ritaglio del ViewPort (`BitmapRegionDecoder`);
   - si carica come texture con mipmap;
   - copia ridotta senza effetto → **ancoraggio** (`ColorAnchor`: matrice 3×3 in luce lineare, minimi quadrati regolarizzati verso l'identità, esclusi i campioni saturi o troppo scuri; ripiega su guadagni per canale o identità se la stima è implausibile);
   - **render a piena risoluzione con lo stesso shader** (`FRAGMENT_2D`), a strisce di 256 righe, con grana fissa per foto;
   - data in sovrimpressione (`DateStamp`).
4. **Metriche** (`ConsistencyMetrics`):
   - mirino e foto vengono renderizzati in piccolo senza grana;
   - inquadratura: spostamento migliore, ricerca fino all'8%;
   - ΔE2000 medio;
   - luminanza in stop;
   - si misura anche lo scarto **senza** ancoraggio, per vedere quanto aiuta.
5. **Salvataggio** (`PhotoStore`):
   - JPEG 95 in `Pictures/Rullino`, con EXIF copiati dallo scatto (tempi, ISO, diaframma, focale, data) più preset e software;
   - originale non elaborato in `files/originals/` (privato).

**Interfaccia**
- Otturatore attivo, con vibrazione e lampo nero.
- "SVILUPPO…" durante l'elaborazione.
- Miniatura dell'ultima foto: toccandola si apre **"MIRINO vs FOTO"**, con i due fotogrammi affiancati, le metriche segnate ✓/✗ rispetto agli obiettivi, l'ancoraggio applicato, la risoluzione, il tempo di sviluppo e la posizione del file.
- La data di Anni '90 nel mirino usa ora le stesse frazioni dell'immagine usate nella foto.

**Verifiche fatte**
- **27 test unitari**, tra cui:
  - ΔE2000 confrontato con le coppie di riferimento di Sharma;
  - ancoraggio che recupera una matrice nota;
  - rilevamento dello spostamento di inquadratura;
  - luminanza in stop.
- **Parità GPU/CPU** anche con una matrice di ancoraggio non simmetrica: ≤ 0,24 LSB, quindi nessuna trasposizione.
- **Orientamento del percorso foto** (`tools/shader_preview/orientation_check.py`): bitmap in orientamento sensore → foto dritta, identica al pixel per le rotazioni 0/90/180/270.
- **Build e lint:** nessun errore.

**Non verificato (serve il telefono):**
- comportamento reale di CameraX sull'S25 (risoluzione scelta, `cropRect`, `rotationDegrees` del JPEG, blocco AE/AWB durante la cattura in qualità massima);
- tempi di sviluppo e memoria;
- valori reali delle metriche, in particolare quanto la pipeline foto Samsung differisce dall'anteprima.

**Limiti noti:**
- La data nel mirino è disegnata dall'interfaccia, quindi la sfumatura del bagliore può differire leggermente dalla foto.
- Su Android 8–9 la foto resta nella cartella dell'app invece che in galleria (servirebbe il permesso di archiviazione).
- NR, nitidezza e tonemap non sono ancora allineati via Camera2Interop.
- Nessun alone (halation) e nessun flash.

## Milestone P4.F — Preset "Compatta" ispirato alle foto della fotocamera commerciale Flashback (F-010) — PROPOSTA

Viene prima di P4.4 su richiesta del PO. Si divide in due milestone per tenerle verificabili:
- **P4.F1:** alone e preset;
- **P4.F2:** flash.

### P4.F1 — Alone attorno alle luci + preset "Compatta" (✅ approvata 2026-12-18 · ✅ verificata sull'S25 e accettata dal PO 2026-12-19)

1. **Nuovo stadio "alone" (halation + bloom), uguale nel mirino e nella foto**
   - Le alte luci (in luce lineare, con soglia morbida) vengono estratte da una **copia di lavoro a dimensione relativa fissa**: lato corto di 360 px sia nel mirino sia nella foto. Così raggio e forma dell'alone sono identici nei due percorsi.
   - Sfocatura a piramide (4 livelli, filtro "dual Kawase": pochi passaggi su immagini piccole) e somma pesata dei livelli.
   - **Halation:** alone stretto e rosso-arancio, come la luce che rimbalza nello strato rosso della pellicola.
   - **Bloom:** alone ampio e neutro.
   - Si aggiunge in luce lineare prima della curva della pellicola. Parametri in `FilmLook` (intensità, soglia, raggio, tinta); 0 per i preset che non lo usano.
   - Costo nel mirino: qualche passaggio su immagini da circa 360×480 per fotogramma. Va misurato sull'S25.
2. **Ottica da compatta economica**
   - Vignettatura forte e angoli "spalmati" (sfocatura che cresce verso i bordi, più marcata in direzione radiale).
   - Frange di colore.
   - Nuovo: leggera **distorsione a barilotto**, in unità relative.
3. **Colore**
   - Curva con contrasto deciso nei mezzitoni, bianchi cremosi con alte luci morbide, ombre leggermente fredde/violacee, pelle calda.
   - **Verdi spenti:** è una correzione selettiva per tinta, che la pipeline parametrica non sa fare. La si ottiene attivando lo **slot LUT** già pronto (D-003) con una **LUT 17³ generata dal nostro codice** (procedurale, niente file di terzi).
4. **Grana** fine e visibile, con un po' di grana di colore.
5. **Preset:** **settimo preset** "Compatta" (nome provvisorio, nessun riferimento al marchio), affiancato ai sei di F-003.
6. **Taratura:** a occhio, confrontando con le foto di riferimento del PO.
   - Le foto restano fuori dal repository e servono solo come riferimento visivo.
   - Si confronta su carta sintetica, su foto di prova con licenza libera e sui tuoi scatti di prova dall'S25.
7. **Verifiche**
   - Test unitari: parametri, LUT procedurale (identità quando neutra, continuità), conservazione dell'energia dell'alone.
   - Parità GPU/CPU dove possibile.
   - Fogli di confronto fuori schermo.
   - Metriche mirino/foto sul telefono con il nuovo preset.

**Fuori da P4.F1:** infiltrazioni di luce (casuali per natura: nel mirino non si vedrebbero, quindi vanno discusse a parte) e flash.

### P4.F2 — Flash "usa e getta" (F-008, F-008a) — ✅ approvata 2026-12-19 · implementata, verifica sul telefono in corso

1. **Controllo flash** (F-004): pulsante AUTO / SÌ / NO nella barra in basso.
   - Proposta: AUTO di default, scelta ricordata.
   - Solo fotocamera posteriore: il flash con lo schermo per la frontale verrà con la frontale.
2. **Scatto col LED reale.** Usa il flash di CameraX (con il suo pre-lampo).
   - Con il flash il nostro blocco di esposizione e bilanciamento allo scatto si disattiva, perché va in conflitto con il pre-lampo.
   - Se il flash è scattato davvero si legge dall'EXIF della foto; in AUTO è l'unico modo di saperlo. Da verificare sull'S25.
3. **Mappa del flash (F-008a, opzione A)**, cioè quanta della luce di ogni punto viene dal flash:
   - Si usano il fotogramma del mirino allo scatto (senza flash) e la foto (con flash), ridotti, linearizzati e allineati come per le metriche.
   - In ogni punto si guarda il rapporto foto / mirino. Le zone che il flash non raggiunge hanno tutte lo stesso rapporto: è la differenza di esposizione tra i due scatti, stimata in modo robusto sui valori bassi.
   - La quota del flash è quanto ogni punto supera quel rapporto di base (da 0 a 1). Poi la mappa viene ammorbidita.
   - Il fotogramma del mirino sale da 96 a circa 192 px di larghezza, per una mappa più fine.
4. **Strato "flash da usa e getta"** sulla foto, nello shader e prima della pellicola, guidato dalla mappa:
   - lo sfondo, dove la luce è ambiente, scende di circa 1,5 stop;
   - il soggetto diventa più chiaro, piatto e neutro (contrasto tra luce del flash e luce calda dell'ambiente);
   - un leggero punto caldo al centro.
   - Parametri unici per tutti i preset, da tarare a occhio.
5. **Anteprima nel mirino**, solo con flash SÌ e dichiaratamente approssimata:
   - centro schiarito e bordi scuriti con la stessa formula, usando una mappa generica al posto di quella reale;
   - in AUTO non si può sapere in anticipo se il flash scatterà: nessuna anteprima, solo un'icona.
6. **Confronto MIRINO vs FOTO** con il flash:
   - ancoraggio disattivato e metriche "non applicabili";
   - in più si mostra la mappa del flash, per il controllo visivo.
7. **Verifiche:**
   - test unitari della mappa su coppie sintetiche: ritrova la quota del flash nota; insensibile al rapporto di esposizione; senza flash dà mappa ≈ 0; regge un piccolo spostamento;
   - fogli fuori schermo dello strato;
   - prove sull'S25: persona a 1–2 m al buio e in casa, oggetto vicino, gruppo, scatto mosso, AUTO di giorno (non deve scattare).

**Fuori da P4.F2:** occhi rossi, flash frontale con lo schermo, infiltrazioni di luce.

**Rischi:**
- il telefono potrebbe esporre la foto col flash in modo che lo sfondo resti chiaro (lo strato lo compensa);
- se il pre-lampo cambia molto l'esposizione, la stima del rapporto di base è più delicata;
- se l'EXIF non segnala il flash in AUTO, ripiego: la mappa stessa dice se c'è luce di flash.

#### P4.F1 — Stato (0.4.0-p4.f1)

**Funziona (verificato fuori dal telefono):**
- **Alone (`FilmGlow`).** 9 passaggi su una copia alta 480 px, sia nel mirino sia nella foto:
  - estrazione delle alte luci 2×2;
  - piramide "dual filter" a 4 livelli;
  - halation dal livello 2 e bloom dal livello 4.
  - Le immagini intermedie sono in virgola mobile (RGBA16F). Se la GPU non le supporta, si passa a 8 bit.
  - **Scelta di dettaglio presa durante l'implementazione:** l'halation compare solo dove l'alone supera la luce locale, e il bloom sposta energia invece di aggiungerla. Così un'area chiara uniforme, come un cielo, non prende una dominante rossa. Il raggio è un solo parametro (`glowRadius`) per entrambi; l'halation resta più stretta perché si ferma al livello 2.
- **Distorsione a barilotto** normalizzata: gli angoli restano al loro posto.
- **Slot LUT attivo.** `ProceduralLut`, 17³, generata dal nostro codice: abbassa la saturazione dei verdi e li sposta verso l'oliva. È neutra sui grigi e non tocca la pelle.
- **Preset "Compatta"** (ISO 400), settimo nella lista.

**Verifiche:**

| Verifica | Risultato |
|---|---|
| Test unitari filmengine + roll | 34, tutti passati: LUT identità/continuità/grigi/verdi; 7 preset; pelle invariata; solo Compatta usa alone/distorsione/LUT |
| Parità GPU/CPU con la LUT | max 0,69 LSB (tolleranza 2) |
| Campo uniforme con e senza alone | differenza 0 LSB |
| Mirino (1080×1440, senza mipmap) vs foto (3060×4080, con mipmap) su scena notturna sintetica | ΔE2000 medio 0,41, p99 1,57, 0,69 nelle zone d'alone |
| Orientamento | OK sulle 4 rotazioni |
| GLSL (glslangValidator) | OK |
| Lint | 0 errori |

- Foglio dei preset (carta sintetica): `docs/prototype/p4.f1_presets_chart.png`.
- Taratura a occhio anche su foto di dominio pubblico/CC0 di scikit-image (astronaut, rocket, coffee, chelsea), non salvate nel repository.

**Da verificare sull'S25:**
- fluidità del mirino con l'alone;
- metriche "MIRINO vs FOTO" con Compatta;
- il giudizio del PO sulla resa rispetto ai riferimenti.

**Verifica sull'S25 (2026-12-19), bagno con luce artificiale calda, preset Compatta:**

| Misura | Valore |
|---|---|
| ΔE2000 medio | 2,15 ✗ (obiettivo ≤ 2) |
| ΔE senza ancoraggio | 2,22 |
| Luminanza | −0,06 stop ✓ |
| Inquadratura | 98,96% ✓ |
| Sviluppo | 979 ms |
| Risoluzione | 3060×4080 |

- Il PO ha accettato il risultato.
- Lo scarto colore è dello stesso tipo già visto in P4.3 con luce artificiale (Ritratto, 2,27). Lo attribuiamo all'elaborazione locale del telefono sulla foto, non all'alone: fuori dal telefono l'alone pesa ΔE 0,41. Resta tra i possibili miglioramenti dell'ancoraggio.
- Sviluppo: +120–380 ms rispetto a P4.3, per alone, LUT e distorsione.

#### P4.F2 — Stato (0.5.0-p4.f2)

**Implementato:**
- **Pulsante ⚡ AUTO / SÌ / NO** in alto accanto al contatore. AUTO è il predefinito; la scelta viene ricordata.
- **Flash reale** tramite CameraX, con il suo pre-lampo.
- **Mappa del flash** (`FlashMap`). Confronta il fotogramma del mirino allo scatto (192 px, senza effetto) con la foto ridotta, sempre senza effetto: rapporto di luminanza lineare, rapporto di base preso al 15° percentile, due sfocature leggere.
- **Strato flash** nello shader, sulla luce che arriva alla pellicola (prima dell'alone, quindi un soggetto illuminato può anche brillare):
  - ambiente −1,5 stop e più caldo;
  - soggetto +0,3 stop, con punto caldo centrale.
- Con il flash: ancoraggio spento, metriche "non applicabili"; nella schermata di confronto compaiono la mappa e la quota di luce dovuta al flash.
- Se l'EXIF non dice nulla, decide la mappa.
- Se manca il fotogramma del mirino, si usa la mappa generica.

**Scelte di dettaglio prese durante l'implementazione:**
1. **AUTO:** leggo dall'anteprima se l'esposizione automatica chiede il flash (`CONTROL_AE_STATE_FLASH_REQUIRED`, la stessa informazione che usa CameraX). Così, in AUTO:
   - quando il flash non scatterà, il blocco di esposizione resta attivo come prima;
   - quando scatterà, il mirino mostra l'anteprima approssimata con l'icona "⚡ flash".

   Se l'S25 non riporta questo stato, in AUTO il flash non scatta né per noi né per CameraX: va verificato.
2. **La mappa è relativa.** Con soli rapporti di luminanza non si distingue "il flash schiarisce tutto un po'" da "la foto è più esposta". La quota del flash è quindi misurata rispetto alle zone meno illuminate dal flash. Per l'effetto (soggetto contro sfondo) va bene; se tutto l'inquadrato è vicino al flash, l'effetto risulta più leggero. I test verificano proprio questa definizione.
3. **Anteprima generica:** +1 stop sulla parte "flash" solo nel mirino, perché lì il soggetto non è ancora illuminato.

**Verifiche:**

| Verifica | Risultato |
|---|---|
| Test unitari (filmengine + roll) | 40, tutti passati |
| Nuovi test della mappa su coppia sintetica | ricostruzione (errore medio < 0,08); indipendenza dal rapporto di esposizione (< 0,04); senza flash nessun rilevamento; spostamento di 2 px (< 0,12); orientamento della texture |
| Parità GPU/CPU, orientamento, alone, GLSL | OK |
| Lint | 0 errori |

- Foglio: `docs/prototype/p4.f2_flash_sheet.png`.

**Da verificare sull'S25:**
- che il flash scatti in SÌ e in AUTO al buio, e non in AUTO di giorno;
- che l'EXIF lo segnali;
- la qualità della mappa: persona a 1–2 m, oggetto vicino, gruppo, scatto mosso;
- il giudizio del PO sulla resa;
- i tempi di sviluppo.

**Prima prova sull'S25 (2026-12-20), preset Usa e getta, 5 scatti:**

| Scena | Flash | Risultato |
|---|---|---|
| Mobile con cornici | no | ΔE 24,78, luminanza −0,65 stop, inquadratura 85,94% (spostamento 8,8 px): mirino e foto inquadrano zone diverse, probabilmente il telefono si è mosso. **L'ancoraggio è stato applicato lo stesso** (B 0,43) e ha falsato il colore: va escluso quando l'inquadratura non torna |
| Tavola con persone, stanza illuminata | no (AUTO corretto) | ΔE 2,81, luminanza −0,03, inquadratura 98,96% |
| Persona al buio (2 scatti) | sì (EXIF) | mappa plausibile (persona, tavolo e sedia chiari; muro lontano scuro), luce dal flash 63–65% |
| Bicchiere, stanza poco illuminata (luce della TV) | no | ΔE 3,25, luminanza +0,09, inquadratura 99,22% |

**Problemi osservati negli scatti col flash:**
1. **Velo lattiginoso, poco contrasto, sfondo non abbastanza scuro.** Il telefono espone a lungo e alza le ombre, quindi la stanza resta visibile. La mappa attribuisce al flash gran parte dell'immagine, e lo strato abbassa poco l'ambiente.
2. **Mosso con immagini doppie** (secondo scatto): l'esposizione lunga col flash somma il lampo e la luce ambiente mossa.
3. Un vero usa e getta ha tempo fisso (~1/100 s) e la luce ambiente quasi non conta: il fondo cade nel nero e il soggetto resta nitido.

**Senza flash:** ΔE oltre l'obiettivo in 2 scene su 2 con luce artificiale mista (2,81 e 3,25). Conferma il limite già visto (elaborazione locale del telefono).

**Da decidere (F-008b):** come ottenere esposizione e fondo "da usa e getta" negli scatti col flash.

**F-008b approvata (opzione A con ripiego) e implementata in 0.5.1-p4.f2:**
- Scatto col flash con esposizione manuale: **1/100 s**. ISO tale che la luce ambiente stia 1,5 stop sotto l'esposizione automatica del mirino, al massimo **ISO 800**: al buio il fondo cade nel nero e il soggetto lo illumina il LED.
- LED acceso come torcia sui fotogrammi del mirino e sulla foto (le opzioni Camera2 per singolo scatto non si cambiano senza ricollegare la camera). La foto parte dopo **3 fotogrammi consecutivi** che confermano AE spento, tempo corretto e LED acceso (massimo 1,5 s).
- Se manca qualcosa (esposizione manuale non supportata, nessun flash, luce ambiente non misurata, conferma mancata): **ripiego** sul flash automatico del telefono con **−1,5 EV** di compensazione.
- Con il tempo fisso lo strato "usa e getta" non scurisce più l'ambiente (lo ha già fatto la camera): restano la tinta calda e il guadagno sul soggetto.
- La schermata di confronto mostra "Esposizione flash": tempo fisso o ripiego (con il motivo), tempo e ISO letti dai metadati della foto.
- **Correzione ancoraggio:** se mirino e foto non coincidono (sovrapposizione < 95%), l'ancoraggio non viene applicato ("non applicato: il mirino e la foto non inquadrano la stessa scena").

Verifiche fatte: build, lint senza errori, 80 test unitari. **Da verificare sull'S25:** che compaia "tempo fisso con LED"; resa del fondo e del soggetto a 1–2 m; potenza della torcia; assenza di immagini doppie; ritardo dello scatto.


**Prova sull'S25 della 0.5.1 (2026-12-20), 4 scatti col flash:**
- Tutti gli scatti hanno usato il **tempo fisso con LED** (1/100 s, ISO 802, cioè il massimo di 800 arrotondato dal telefono). Il ripiego non è mai servito.
- **Fondo:** molto più scuro della 0.5.0. Anche in una stanza illuminata (finestra e luce accesa nel mirino) l'ambiente cade quasi nel nero.
- **Soggetto:** a 0,5–1,5 m è ben illuminato dalla torcia, con colori caldi e pelle naturale. Le immagini doppie della 0.5.0 sono sparite.
- **Mappa del flash:** pulita (soggetto bianco, fondo nero), luce dal flash 79–88%.
- **Restano:**
  - oggetti molto vicini (bordo del tavolo) un po' bruciati;
  - alcune foto morbide, forse per la messa a fuoco ravvicinata o il movimento della mano, da capire;
  - l'ISO tocca sempre il tetto, quindi in queste scene il tetto decide l'esposizione.
- Da raccogliere: giudizio del PO sulla resa e sul ritardo dello scatto (~0,3–1 s con la torcia).

**Esito:** P4.F2 **accettata dal PO** il 2026-12-20.

## P4.4 — Rullino, laboratorio, impostazioni, interfaccia — ✅ approvata (2026-12-20), con Room e WorkManager

Riferimenti: F-001, F-005, F-006, F-007, F-009. Divisa in tre sotto-milestone verificabili una alla volta.

### P4.4a — Rullino e laboratorio
- **Rullino salvato sul telefono:** preset (= pellicola), stile, stato (in uso / in laboratorio / sviluppato), fotogrammi con data, ora, preset, flash e percorsi dei file. Sopravvive alla chiusura dell'app.
- **27 scatti** (F-006). Contatore che scala; in "Usa e getta" il preset è bloccato finché il rullino non è finito.
- **Foto nascoste fino allo sviluppo** (F-005, F-007): ogni foto viene sviluppata subito dopo lo scatto, come oggi, ma resta privata.
- **"Sviluppa ora"** chiude il rullino in anticipo. Al rullino finito o chiuso parte il **laboratorio**: default 1 ora (immediato / 1 h / 24 h nelle impostazioni). Alla fine arrivano la notifica e la pubblicazione in galleria, nell'album dell'app.
- **Schermata Rullino** semplice: rullino in corso (solo fotogrammi numerati, senza immagini), rullini in laboratorio (tempo rimanente), rullini sviluppati (foto). Da una foto: confronto originale / elaborata e, nel prototipo, la scheda delle metriche.
- **Stile "Libero"** (solo come interruttore provvisorio, il primo avvio arriva in P4.4b): foto subito in galleria, preset cambiabile.
- **Scelte tecniche proposte:**
  - **Room** (Apache 2.0) per il rullino. Alternativa: un file JSON per rullino con `org.json`, già in Android, senza dipendenze ma con più codice a mano.
  - **WorkManager** (Apache 2.0) per la fine del laboratorio anche ad app chiusa (notifica + pubblicazione). Alternativa: `AlarmManager` di Android, senza dipendenze ma da gestire a mano su riavvio e risparmio energetico.
  - Permesso notifiche (Android 13+) chiesto alla prima chiusura di un rullino.
- **Test:** unitari sulle regole del rullino e sui tempi del laboratorio; sull'S25: rullino breve (impostazione di prova da 3 scatti), app chiusa durante il laboratorio, notifica, foto in galleria con EXIF.

### P4.4b — Impostazioni e primo avvio
- Primo avvio: scelta dello stile "Usa e getta" / "Libero" (F-006).
- Impostazioni: stile, durata del laboratorio, data stampata, conservazione degli originali (sempre / eliminali dopo N giorni / mai, F-007), sezione "prototipo" (metriche, rullino di prova corto).

### P4.4c — Interfaccia "analogico tattile" (F-009)
- Contatore meccanico a cifre, scheda del rullino caricato, otturatore riconoscibile, suono e vibrazione.
- Rullino come provino a contatto (perforazioni, numeri di fotogramma), stato "in laboratorio" animato.
- Palette e caratteri propri. Eventuali caratteri solo con licenza permissiva (es. SIL OFL), da verificare prima.
- Si parte dai mockup C (`docs/mockups/ui_directions/`), che ti mostrerei aggiornati prima di implementarli.

**Fuori da P4.4** (da pianificare dopo): controlli extra di F-004 (fotocamera frontale, grandangolo, tocco per mettere a fuoco, compensazione, autoscatto), ri-sviluppo con preset aggiornati.

### P4.4a — stato: implementata (0.6.0-p4.4a), da verificare sull'S25

**Funziona (build, lint senza errori, test unitari):**
- **Rullino salvato in Room:** sopravvive alla chiusura dell'app. Contatore dal database, 27 scatti (3 con il rullino di prova).
- **"Usa e getta":**
  - pellicola bloccata dal primo scatto;
  - foto private fino allo sviluppo (niente miniatura dell'ultima foto);
  - "SVILUPPA ORA" con conferma;
  - a rullino finito parte il laboratorio.
- **Laboratorio:** WorkManager alla scadenza pubblica le foto in galleria e manda la notifica. Il permesso viene chiesto alla prima chiusura di un rullino. All'apertura dell'app, i rullini già scaduti vengono sviluppati comunque.
- **"Libero":** foto subito in galleria, pellicola sempre cambiabile; a rullino finito ne parte uno nuovo.
- **Schermata RULLINI:**
  - in macchina: fotogrammi numerati, pieni se scattati;
  - in laboratorio: tempo rimanente e orario;
  - sviluppati: miniature.
  Toccando una foto si apre il fotogramma: sviluppata, originale, dati di scatto e note del prototipo (metriche o flash, ancoraggio, tempo di sviluppo).
- **Impostazioni provvisorie (⚙):** stile, durata del laboratorio (immediato / 1 h / 24 h), rullino di prova da 3 scatti.

**Scelte di dettaglio:**
- La copia privata della foto sviluppata viene cancellata dopo la pubblicazione: la foto resta quella in galleria. L'originale resta privato (F-007).
- Database senza esportazione dello schema: va bene per il prototipo, serve prima della pubblicazione.
- Le note del fotogramma sostituiscono, dopo lo sviluppo, la schermata di confronto dell'ultima foto (che in "Usa e getta" svelerebbe la foto).
- Dipendenze aggiunte, tutte Apache 2.0: Room 2.8.5, WorkManager 2.11.2, plugin KSP 2.3.16 (solo in compilazione).

**Non ancora verificato:** comportamento sul telefono (notifica ad app chiusa, foto in galleria con EXIF, tempi). Non ci sono test automatici del database (richiederebbero un emulatore o un'altra dipendenza).

**Da verificare sull'S25:**
1. Rullino di prova (⚙ → 3 scatti, laboratorio immediato): dopo 3 scatti le foto devono comparire in galleria e in RULLINI.
2. Laboratorio di 1 ora con l'app chiusa: notifica e foto in galleria.
3. "SVILUPPA ORA" a metà rullino.
4. Pellicola bloccata dopo il primo scatto in "Usa e getta".
5. Stile "Libero".

**Verifica indipendente (agente verificatore, 2026-12-20) e correzioni (0.6.1-p4.4a):**

L'agente ha aggiunto 24 test di accettazione. Ha trovato questi difetti, tutti corretti:
1. **Alto:** cambiando lo stile in "Libero" a metà di un rullino "Usa e getta", l'ultima foto diventava visibile. Ora vale lo stile del rullino caricato, non l'impostazione.
2. Uno scatto finito subito dopo "Sviluppa ora" finiva in un rullino già chiuso e non veniva mai pubblicato. Ora va nel rullino caricato (o in uno nuovo). Durante la chiusura otturatore, pellicole e ⚙ sono disattivati.
3. Nessun limite di capacità nel database: un rullino rimasto pieno poteva ricevere il 28° scatto. Ora il rullino si chiude da solo con l'ultimo scatto, e all'apertura dell'app un rullino pieno rimasto aperto viene chiuso.
4. Cambiare pellicola durante il primo scatto mescolava le pellicole. Ora il primo fotogramma decide la pellicola del rullino.
5. Uno sviluppo "immediato" fallito non veniva ripreso fino al riavvio dell'app. Ora riprova WorkManager dopo un minuto.
6. Una foto privata mancante veniva contata nella notifica. Ora si contano solo le foto davvero in galleria.
7. Minori: il worker non trattava la cancellazione come un errore da ripetere; la memoria della foto ora viene liberata anche in caso di errore.

Resta, accettato per ora: se l'app si chiude proprio tra la copia in galleria e l'aggiornamento del database, una foto può comparire due volte. È un caso raro, da rivedere prima della pubblicazione.

Test: 78, tutti superati (2 schermate, 4 di accettazione dell'app, 37 del motore, 35 del rullino).

---

## F-011 · Nuove pellicole: passo 2, fogli di confronto offline (in corso)

Il metodo A è approvato (F-011) e la lista delle 6 pellicole pure (F-011a). L'app non è ancora toccata: il mirino usa ancora i vecchi preset.

**Cosa c'è:**
- `filmengine/.../FilmStock.kt` e `FilmModel.kt`: il modello di pellicola, scritto da zero (D-002) in quattro fasi.
  1. Scena: linearizzazione e recupero delle alte luci schiacciate dal telefono, calcolato sulla luminanza.
  2. Negativo: tre strati con sensibilità sovrapposte, ciascuno con la propria curva (piede, tratto lineare, spalla), più l'effetto tra gli strati.
  3. Stampa: curva a S per canale, con il grigio medio bilanciato dal laboratorio e il bianco carta garantito.
  4. Carattere: in Oklab, croma e correzioni per singola tinta, con adattamento al gamut che non sposta la tinta.

  Il modello viene "cotto" in una LUT 3D 33³, la stessa che useranno mirino e foto.
- `FilmStocks.kt`: prima bozza di Usa e getta, Oro, Ritratto, Diapositiva, Notte, Bianco e nero.
- `FilmModelTest` (11 test):
  - rampa di grigi monotona;
  - grigio medio, bianco e nero ai valori previsti; neri mai slavati (≤ 0,10);
  - bianco e nero senza colore, ma che separa i colori per luminosità;
  - uscita sempre nel gamut;
  - le correzioni per tinta non toccano i grigi;
  - ogni pellicola ha la dominante prevista nelle ombre;
  - pellicole tra loro diverse in modo visibile;
  - LUT fedele al modello.
- Strumento dei fogli di confronto:
  - `LookSheetExportTest` esporta le LUT in formato `.cube`, solo se gli si passa `-Plookdev.out`;
  - `tools/lookdev/contact_sheet.py` le applica con la stessa interpolazione trilineare della GPU e genera la pagina HTML.
- Foto di prova CC0 o di pubblico dominio in `tools/lookdev/photos/`, con licenze in `LICENSES.md`, più una tavola di prova generata dal codice. Le foto dell'S25 del PO andranno in un repository privato separato, mai in questo, che è pubblico.
- Prima bozza dei fogli: `docs/lookdev/f011_bozza1.html`.

**Cosa manca e dove si vedrà:**
- grana dipendente dalla luminanza, alone (Notte), vignettatura e ottica: si vedranno nello shader, al passo 3;
- riduzione dell'elaborazione Samsung allo scatto: da verificare sull'S25, al passo 3.

Comandi:
```bash
./gradlew :filmengine:testDebugUnitTest --tests '*LookSheetExportTest*' -Plookdev.out=build/lookdev
python3 tools/lookdev/contact_sheet.py build/lookdev tools/lookdev/photos
```

**Bozza 2 (2026-12-23).** Il PO ha caricato 10 foto dell'S25 nel repository privato `rullino-foto-prova`: scene di sera, ritratti, neve, cielo. I fogli generati su queste foto restano fuori dal repository e vengono mandati solo in chat. Due correzioni:
- **Velo sulle scene notturne.** Il nero di base e lo scarto tra i piedi delle curve dei tre strati coloravano le grandi aree scure (verde in Usa e getta, marrone in Oro). I neri sono più bassi e lo scarto è più piccolo; la dominante nelle ombre resta, più discreta.
- **Foto ruotate.** Lo script rispetta l'orientamento EXIF.

Bozza con le foto libere: `docs/lookdev/f011_bozza2.html`.

**Bozza 3 (2026-12-23).** Il PO vede poche differenze tra le pellicole. Le ho allontanate molto:
- **Usa e getta:** incrocio forte di colori (ombre ciano-verdi, luci gialle), contrasto alto, rossi e gialli accesi, verdi e cieli verso il turchese.
- **Oro:** tutto dorato, cieli verso un ciano tenue, verdi verso l'oliva.
- **Ritratto:** chiara, morbida, pastello, pelle color pesca.
- **Diapositiva:** contrasto molto alto, neri d'inchiostro, colori densi.
- **Notte:** dominante turchese-blu, con le luci delle lampade che restano arancioni.
- **Bianco e nero:** risposta "filtro rosso" (cieli scuri, pelle chiara), contrasto forte.

Due correzioni nel modello:
- la dominante di una pellicola è data dal bilanciamento del laboratorio (`labTint`), perché `balance` viene in gran parte neutralizzato sul grigio medio;
- la saturazione e le correzioni per tinta non toccano i grigi, né la dominante grigia della pellicola (soglia di croma Oklab 0,025).

Il test sulle differenze tra pellicole ora chiede uno scarto medio di almeno 0,06, prima era 0,03. Bozza con le foto libere: `docs/lookdev/f011_bozza3.html`.

**Bozza 4 (2026-12-23), F-011b.** Ritratto esce ed entra **Digitale 2000**:
- bianco freddo e pulito, colori lucidi (blu e rossi saturi, verdi tendenti al giallo, pelle leggermente rosata), neri puliti;
- alte luci che bruciano di colpo: ciò che supera il `clipPoint` (0,9) diventa bianco puro, invece della spalla morbida della pellicola.

Nuovo test `digitalClipsHighlightsWhileFilmRollsThemOff`. Bozza con le foto libere: `docs/lookdev/f011_bozza4.html`.

---

## F-011 · passo 3 (approvato, M-F011.3)

1. **Shader.**
   - Restano: ottica, linearizzazione, ancoraggio, vignettatura, flash e alone, nella luce lineare.
   - Poi una **LUT 3D unica** (il modello di pellicola, 33³ in RGB16F), che sostituisce saturazione, curva, LUT procedurale e split-tone.
   - Poi la grana, che dipende dalla luminanza e dal tipo di pellicola, e il dither.
   - Per Digitale 2000: nitidezza artificiale e rumore digitale (cromatico, nelle ombre), in unità relative all'altezza dell'immagine, così mirino e foto restano coerenti.
2. **Preset.**
   - Le 6 pellicole sono: modello colore (`FilmStock`) più effetti spaziali (grana, vignettatura, ottica, alone, nitidezza).
   - Escono i 7 vecchi preset, `ProceduralLut` e la vecchia curva.
   - Un rullino con un preset rimosso continua con Usa e getta.
3. **Elaborazione Samsung.**
   - Interruttore "normale / ridotta" nelle impostazioni del prototipo: nitidezza e riduzione del rumore al minimo, via Camera2 su mirino e scatto.
   - Lo schermo di confronto mostra cosa il telefono ha davvero applicato.
   - Si decide dopo la prova sull'S25.
4. **Data stampata.** Opzione globale "Data sulla foto" nelle impostazioni, valida per ogni pellicola.
5. **Verifica.**
   - Test unitari: layout della texture e LUT uguale al modello.
   - Parità GPU/CPU aggiornata (`tools/shader_preview`).
   - Agente verificatore.
   - APK 0.7.0 per l'S25.
6. **Prove sull'S25.**
   - Le 6 pellicole nel mirino e in foto, coerenti tra loro.
   - Fluidità del mirino.
   - Interruttore Samsung A/B.
   - Data stampata.
   - Si possono unire alle prove ancora aperte di P4.4a.

### Passo 3 implementato (0.7.0-f011), in attesa di verifica sull'S25

**Motore.**
- Il colore dello shader è ora la LUT del modello di pellicola: `FilmLuts` tiene una cache per pellicola, e l'app la prepara all'avvio in background. La texture è RGB16F 49³ (portata da 33³ dopo la verifica, per seguire meglio il modello nei colori saturi).
- `FilmLook` contiene la pellicola (`stock`) e solo gli effetti spaziali:
  - ottica;
  - nitidezza artificiale, con raggio relativo all'altezza dell'immagine;
  - alone e bloom;
  - grana, con `grainShadowBias`: 0 = grana da pellicola nei toni medi, 1 = rumore digitale nelle ombre.
- Rimossi: `ProceduralLut`, la vecchia curva, saturazione e split-tone, e i 7 vecchi preset.
- `FilmPresets.byId` fa ripiegare i preset rimossi su Usa e getta. `nameOf` mostra ancora il vecchio nome sui rullini scattati prima. L'errore l'ha trovato lo screenshot automatico: un rullino "Dorato" compariva come "Usa e getta".

**Fotocamera.**
- `FilmCamera.reducedProcessing` chiede, via Camera2, la nitidezza e la riduzione del rumore più leggere che il telefono dichiara (OFF se c'è). Vale per mirino e scatto; al cambio la fotocamera viene ricollegata.
- Ogni foto riporta cosa il telefono dice di aver applicato (riga "Elaborazione del telefono" nel confronto e nelle note del fotogramma).

**Impostazioni (⚙).** "Data sulla foto" (tutte le pellicole) ed "Elaborazione telefono: normale / ridotta".

**Verifiche.**
- 215 risultati di test (con quelli del verificatore), 0 falliti.
- Parità GPU/CPU: scarto massimo 0,38 su 255, per tutte e 6 le pellicole e il caso con ancoraggio.
- Screenshot Roborazzi invariato.
- Lint: 0 errori.

**Verifica indipendente (agente verificatore).** Ha confermato l'integrazione e la coerenza mirino/foto. Ha aggiunto 30 test di accettazione e trovato un difetto vero nel modello di pellicola:
- Nei blu e viola molto saturi c'era un salto brusco di tinta e luminosità (fino a 42 livelli su 255): una riga visibile in un cielo sfumato. La vignettatura, in quei colori, schiariva gli angoli invece di scurirli.
- Causa: il riporto dei colori fuori gamma tagliava di netto.
- Correzione:
  - compressione morbida verso il grigio di pari luminanza, che parte al 60% della distanza dal bordo di gamma;
  - le spinte di colore si attenuano vicino al bianco;
  - il cielo di Diapositiva è un po' meno scurito;
  - LUT 49³.
- Ora i test di ordine dei toni e della vignettatura passano, misurati in luminosità percepita (Oklab L): la luma Rec.709 sottostima i blu saturi. La LUT segue il modello entro 3 livelli nel 99% dei colori.
- Altre correzioni: la fotocamera interrogata per l'elaborazione ridotta è ora la stessa che viene collegata; uno strumento di anteprima del flash puntava a un preset rimosso.

**Caso noto.** Un rullino caricato con un preset rimosso, che contiene già foto, mostra il vecchio nome nella schermata Rullini, ma in fotocamera appare come Usa e getta e i nuovi scatti usano Usa e getta. Un vecchio rullino "Anni '90" perde la data, che ora è un'impostazione (spenta di default). Non aggiungo una migrazione: riguarda solo i rullini di prova già sul telefono.

**Prove sull'S25 (da fare).**
1. Le 6 pellicole nel mirino e nella foto: sono coerenti tra loro?
2. Il mirino resta fluido? Il primo cambio di pellicola ha scatti?
3. Elaborazione ridotta contro normale: cosa riporta la riga "Elaborazione del telefono"? Si vede una differenza?
4. La data sulla foto, attivata, compare nel mirino e nella foto.
5. Notte di sera: aloni attorno alle luci. Digitale 2000: nitidezza e rumore.
