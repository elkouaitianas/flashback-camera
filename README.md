# flashback-camera (nome provvisorio dell'app: "Rullino")

App fotocamera Android con resa analogica visibile **dal vivo nel mirino** e foto finale coerente con l'anteprima.

- Visione: [PRODUCT_VISION.md](PRODUCT_VISION.md)
- Decisioni: [DECISIONS.md](DECISIONS.md)
- Ricerca tecnica: [TECHNICAL_RESEARCH.md](TECHNICAL_RESEARCH.md)
- Prototipo e stato delle milestone: [docs/PROTOTYPE_PLAN.md](docs/PROTOTYPE_PLAN.md)

## Build

Requisiti: JDK 17+ e Android SDK (platform 36). Il percorso dell'SDK va in `local.properties` (`sdk.dir=...`) oppure in `ANDROID_HOME`.

```bash
./gradlew test assembleDebug
```

L'APK viene generato in `app/build/outputs/apk/debug/app-debug.apk`.

## Anteprima e verifica dello shader senza telefono

I parametri dei preset si esportano dai test Kotlin, che sono l'unica fonte. Per eseguirli:

```bash
./gradlew :filmengine:testDebugUnitTest
```

Per controllare la parità GPU/CPU:

```bash
python3 tools/shader_preview/parity_check.py
```

Per generare il foglio di confronto dei preset:

```bash
python3 tools/shader_preview/render_look.py [immagine.png] [uscita.png]
```

Per controllare l'orientamento del percorso foto:

```bash
python3 tools/shader_preview/orientation_check.py
```

Per controllare l'alone (P4.F1): nessun effetto su campi uniformi e stesso risultato tra mirino e foto:

```bash
python3 tools/shader_preview/glow_check.py
```

Per vedere lo strato flash (P4.F2) su una coppia sintetica con e senza flash, con la mappa calcolata dal codice Kotlin:

```bash
python3 tools/shader_preview/flash_sheet.py [uscita.png] [id_preset ...]
```

Gli script eseguono lo shader dell'app fuori schermo con OpenGL; va bene anche Mesa. Servono `moderngl`, `numpy` e `Pillow`.
