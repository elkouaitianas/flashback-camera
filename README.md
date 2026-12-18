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

## Anteprima dello shader senza telefono

```bash
python3 tools/shader_preview/render_look.py [immagine.png] [uscita.png]
```

Lo script esegue lo shader del mirino fuori schermo con OpenGL (va bene anche Mesa) e affianca originale ed effetto.
