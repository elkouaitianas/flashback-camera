# PRODUCT VISION — Flashback Camera (nome provvisorio)

> Stato: **bozza di discovery**. Nessuna funzionalità è ancora approvata. Le decisioni approvate sono in [`DECISIONS.md`](DECISIONS.md).
> Ultimo aggiornamento: 2026-12-18.

## 1. In una frase

Una fotocamera Android che **vede già come una pellicola**: l'effetto analogico è visibile nel mirino in tempo reale e la foto finale è ad alta qualità, coerente con quello che si è visto prima dello scatto.

## 2. Il problema

Le app "vintage" esistenti rientrano in due categorie:

1. **Filtri in post-produzione** (si scatta "pulito" e si applica il look dopo). Si perde il piacere di comporre guardando il risultato.
2. **Camere "giocattolo"** con preview filtrata ma foto finale di bassa qualità: spesso è uno screenshot del mirino, a risoluzione video. Oppure la preview e il risultato non coincidono.

Il nostro obiettivo è chiudere questo divario: **preview fedele + file finale di qualità fotografica**.

## 3. Principi di prodotto (proposti)

| # | Principio | Conseguenza pratica |
|---|-----------|---------------------|
| P1 | **WYSIWYG analogico** | Lo stesso codice di elaborazione (shader) gira sulla preview e sulla foto finale. |
| P2 | **Qualità prima dell'effetto** | La foto finale parte dalla cattura a piena qualità del sensore, non da uno snapshot del mirino. |
| P3 | **Credibilità, non decorazione** | Ogni look è un modello "pellicola + ottica + scansione", non un insieme di slider casuali. |
| P4 | **Semplicità da usa e getta** | Pochi controlli, decisioni rapide, esperienza fisica e giocosa. |
| P5 | **Identità propria** | Il prodotto si ispira a Kodak e Fuji ma non li imita né usa i loro marchi (vedi rischi). |

## 4. Esperienza di riferimento

1. Apro l'app: sono subito nel mirino.
2. Inquadro e vedo già colori, grana e vignettatura della "pellicola" scelta.
3. Scatto. Feedback fisico: suono, vibrazione, avanzamento del contatore.
4. Ottengo la foto con il look selezionato. Lo "sviluppo" immediato o ritardato è ancora da decidere.
5. Consulto il rullino.

## 5. Utenti target (ipotesi da validare)

- **Nostalgici e appassionati di film photography**: vogliono il look senza il costo della pellicola (oggi un rullino più lo sviluppo costa circa 25–35 €).
- **Social/party**: feste, viaggi, serate con flash. Vogliono un risultato immediatamente "instagrammabile".
- **Fotografi amatoriali**: apprezzano coerenza e qualità e magari vogliono il RAW.

## 6. Ambito delle funzionalità

Le funzionalità **non sono ancora state discusse**: lo faremo nella Fase 3. L'elenco di partenza è quello del brief (camera, preset, rullino, esperienza disposable). In [`TECHNICAL_RESEARCH.md`](TECHNICAL_RESEARCH.md) §7 e §8 sono annotate le implicazioni tecniche di alcune funzioni (flash, data stampata, sviluppo ritardato).

## 7. Questioni di identità aperte

- **Nome del prodotto.** "Flashback" è già il marchio di un prodotto commerciale nello stesso settore: la fotocamera Flashback One35 e la relativa app "Flashback Camera" su App Store e Play Store (joinflashback.co). Il repository di riferimento è proprio un editor per i RAW di quella fotocamera. Va valutato prima di qualunque pubblicazione. → Questione aperta Q-02 in `DECISIONS.md`.
- **Nomi dei preset.** Kodak, Portra, Gold, Ultramax, Fujifilm, Superia e FunSaver sono marchi di terzi. Le alternative proposte sono in `TECHNICAL_RESEARCH.md` §7.6.
