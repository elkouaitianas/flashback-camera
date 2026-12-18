# Approfondimento — Coerenza tra mirino e foto finale

> Richiesto dal product owner prima di decidere D-001. Data: 2026-12-18.
> Legenda: **[V]** verificato su fonte primaria (sorgente androidx), **[K]** conoscenza tecnica consolidata, **[?]** da misurare sul dispositivo.

## 1. La domanda

Nell'Architettura B il mirino e la foto passano dallo **stesso effetto**, ma partono da **due immagini diverse prodotte dal telefono**: il flusso video del mirino e lo scatto singolo. Quanto possono differire, perché, e cosa possiamo fare?

Il principio guida è che noi controlliamo al 100% quello che facciamo noi (l'effetto). Le differenze nascono a monte, nel processore d'immagine del telefono (ISP), e a valle, nel display.

```
 sensore ─► ISP (video) ─► frame mirino ─┐                ┌─► schermo
                                          ├─► EFFETTO FILM ┤
 sensore ─► ISP (foto)  ─► scatto ───────┘   (identico)   └─► file JPEG ─► galleria
          ▲ differenze a monte                              ▲ differenze a valle
```

## 2. Le otto fonti di differenza

| # | Fonte | Cosa succede | Quanto si vede | Controllabile? | Rimedio |
|---|-------|--------------|----------------|----------------|---------|
| 1 | **Inquadratura** | Il mirino è spesso 16:9 e la foto 4:3; la stabilizzazione video ritaglia; la correzione della distorsione può cambiare il campo | Alto se ignorato | ✅ Sì | `ViewPort` + `UseCaseGroup`: CameraX mappa mirino e foto **sulla stessa area del sensore** [V]. Stessa proporzione per entrambi; stabilizzazione del mirino disattivata; stessa `DISTORTION_CORRECTION_MODE` |
| 2 | **Esposizione e bilanciamento del bianco** | Gli automatismi (AE/AWB) possono ricalcolare al momento dello scatto | Medio | ✅ Quasi sempre | **Blocco AE/AWB** nell'istante dello scatto, così la foto usa gli stessi valori del mirino [K] |
| 3 | **Riduzione rumore e nitidezza** | Per la foto l'ISP usa una NR più forte e uno sharpening diverso dal video | Medio sulla texture, basso sui colori | ⚠️ In parte | Richiedere le stesse modalità `NOISE_REDUCTION_MODE` e `EDGE_MODE` su entrambi via `Camera2Interop` [K]; il rispetto dipende dal produttore [?] |
| 4 | **Curva tonale e HDR del telefono** | La foto può avere un tone mapping locale o HDR più aggressivo: ombre aperte, contrasto più piatto | **Alto**, è la differenza più visibile | ⚠️ In parte | `TONEMAP_MODE` coerente via `Camera2Interop`; niente Extensions/HDR; **ancoraggio cromatico** (§4) |
| 5 | **Multi-frame del produttore** | Alcuni telefoni fondono più frame per la foto | Variabile | ⚠️ Dipende dal dispositivo | Per le app di terze parti senza Extensions di solito la foto è a frame singolo [?]; da misurare sui tuoi dispositivi |
| 6 | **Effetti dipendenti dalla risoluzione** (grana, alone, sfocature, aberrazione cromatica) | Se fossero espressi in pixel, sulla foto a 12 MP sarebbero 3 volte più piccoli che nel mirino a 1080p | Alto se ignorato | ✅ Sì, è codice nostro | Tutti i parametri in **unità relative all'altezza dell'immagine**; sfocature a piramide; test automatici di parità |
| 7 | **Colore del display** | Il mirino è disegnato sullo schermo (spesso P3), la foto è un file sRGB mostrato dalla galleria | Basso o medio | ✅ Sì | Superficie del mirino dichiarata sRGB e JPEG con profilo sRGB: entrambi passano dalla stessa gestione colore del sistema |
| 8 | **Flash** | Il mirino non può mostrare un lampo che non è ancora avvenuto | **Alto**, inevitabile | ❌ Per natura | Scelta di prodotto (Q-06): anteprima simulata del flash nel mirino, oppure torcia accesa in preview, oppure accettare la sorpresa ("effetto usa e getta") |

Altre differenze sono intrinseche e accettabili:
- **Istante dello scatto:** tra la pressione del pulsante e la cattura passano decine di millisecondi; la modalità `ZERO_SHUTTER_LAG` le riduce [V].
- **Grana animata nel mirino e ferma nella foto:** è un comportamento desiderato, non un difetto.

## 3. Cosa resta dopo i rimedi standard

Con i rimedi delle righe 1, 2, 6 e 7 la differenza **geometrica, di esposizione e degli effetti** diventa trascurabile. Restano le righe **3, 4 e 5**: la foto può avere ombre più aperte, colori leggermente diversi e una texture più "pulita" del mirino. Sono differenze che l'utente nota ("nel mirino era più contrastata").

L'entità reale dipende dal telefono e **non si può sapere senza misurarla** [?].

## 4. Proposta: "ancoraggio cromatico" della foto al mirino

Questa è una tecnica in più per rendere B più robusta.

**Idea.** Al momento dello scatto conserviamo l'ultimo frame del mirino **prima dell'effetto**, in versione piccola (es. 256 px). Quando arriva la foto:

1. la riduciamo alla stessa dimensione;
2. calcoliamo una **trasformazione globale dei colori** che porta la foto ridotta a somigliare al frame del mirino: curve per canale o una piccola LUT 3D in spazio logaritmico, stimata con statistiche robuste;
3. applichiamo questa trasformazione alla **foto a piena risoluzione**, prima dell'effetto film.

**Risultato.** La foto conserva la **risoluzione e il dettaglio** dello scatto e prende il **tono e i colori** del mirino. L'effetto film riceve quindi lo stesso tipo di ingresso in entrambi i casi.

**Limiti.**
- Se la scena si muove molto tra i due istanti, la stima è meno precisa. Per questo si usa solo una trasformazione globale, che è robusta al movimento, e si scartano i casi anomali.
- **Va disattivato quando scatta il flash**, perché in quel caso la foto deve essere diversa.
- Non recupera alte luci bruciate.
- Costo stimato: pochi millisecondi sulla GPU, perché si lavora a 256 px [?].

**Alternativa o complemento: profilo per dispositivo.** Si misura una volta, per modello di telefono, la differenza media tra mirino e foto e si salva una correzione fissa. È più stabile ma richiede dispositivi di test e non segue le variazioni di scena.

## 5. Come misurarlo: un criterio di accettazione oggettivo

Propongo di **non giudicare la coerenza a occhio** ma con numeri, nello spike sul dispositivo:

1. Si scattano **coppie** (frame del mirino con l'effetto, foto finale con l'effetto) in 6–8 scene: luce piena, controluce, interno con luce artificiale, notte, ritratto, scena molto colorata.
2. Entrambe le immagini si riducono alla stessa dimensione.
3. Si misurano tre valori.

| Metrica | Cosa misura | Soglia proposta |
|---------|-------------|-----------------|
| **ΔE2000 medio** | Differenza di colore percepita (≈ 1 è appena percettibile, ≈ 2–3 è visibile solo nel confronto diretto) | ≤ 3 senza ancoraggio, ≤ 2 con ancoraggio |
| **Differenza di luminanza media** | Scostamento di esposizione | ≤ 1/6 di stop |
| **Allineamento dell'inquadratura** | Sovrapposizione delle aree inquadrate | ≥ 98% |

Le stesse misure diventano poi un **test automatico di regressione**, come i test di parità GPU/CPU di flashback-raw-editor.

## 6. Come cambia il confronto tra le architetture

| | A — fermo-immagine | B — base | **B + ancoraggio** | C — Camera2 |
|---|---|---|---|---|
| Inquadratura | identica | identica (ViewPort) | identica | identica |
| Colori e tono | identici | differenza dipendente dal telefono [?] | **quasi identici** | come B (gli stessi limiti ISP, con un po' più di controllo sulle modalità) |
| Effetti (grana, alone, …) | identici | identici se in unità relative | identici | identici |
| Dettaglio e risoluzione | **video** | foto piena | foto piena | foto piena |
| Flash | non coerente | non coerente | non coerente (ancoraggio disattivato) | non coerente |

**Osservazione importante.** Anche Camera2 (C) **non elimina** le differenze 3–5: l'ISP elabora comunque diversamente video e foto. C dà solo più leve per richiederlo, e quelle leve restano soggette alla volontà del produttore. Il guadagno di coerenza di C rispetto a B + ancoraggio è quindi piccolo, mentre il costo è alto.

L'unico modo di eliminare **davvero** l'ISP dal problema è partire dal **RAW** (Architettura D): in quel caso sia il "tono di base" sia l'effetto sono calcolati da noi. Va però considerato che:
- un mirino in RAW in tempo reale non è praticamente fattibile su Android, quindi il mirino resterebbe comunque sul flusso video;
- l'ancoraggio servirebbe anche in D, in direzione opposta: portare lo sviluppo del RAW a somigliare al mirino.

## 7. Conclusione

- La coerenza perfetta esiste solo in A, e la si paga con una foto di qualità video.
- **B + ancoraggio cromatico** offre una coerenza "quasi identica" (obiettivo ΔE ≤ 2) mantenendo la qualità fotografica.
- Il flash resta un caso a parte, da decidere come scelta di prodotto.
- Il valore reale della differenza va **misurato sul tuo telefono** prima di consolidare l'architettura.
