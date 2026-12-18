# Fase 4 — Piano del prototipo Android (proposta, NON approvata)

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
