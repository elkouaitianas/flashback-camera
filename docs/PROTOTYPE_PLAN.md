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
