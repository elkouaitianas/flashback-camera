package dev.rullino.app

import kotlin.math.roundToInt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rullino.filmengine.ColorAnchor
import dev.rullino.filmengine.ConsistencyMetrics
import java.util.Locale

/**
 * Debug screen (P4.3): viewfinder at the shutter vs developed photo, with the measured gap.
 * With flash (P4.F2) the metrics do not apply: it shows the flash map instead.
 */
@Composable
fun ComparisonScreen(shot: ShotResult, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF1F1F22)).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MIRINO vs FOTO", color = Color(0xFFEDE6D6), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                "CHIUDI", color = Color(0xFF1F1F22), fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFFE8834A))
                    .clickable(onClick = onClose).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Labeled("Mirino allo scatto", Modifier.weight(1f)) {
                shot.seen?.let {
                    Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(3f / 4f), contentScale = ContentScale.Crop)
                } ?: Text("non disponibile", color = Color(0xFFB9B2A3))
            }
            Labeled("Foto sviluppata", Modifier.weight(1f)) {
                Image(shot.photoPreview.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(3f / 4f), contentScale = ContentScale.Crop)
            }
        }
        Spacer(Modifier.height(16.dp))
        val r = shot.report
        Line("Elaborazione del telefono", shot.processing ?: "non riportata", null)
        if (shot.flashFired) {
            Line(
                "Flash",
                "scattato (" + (if (shot.flashExposure?.fixed == true) "LED a tempo fisso" else if (shot.flashFromExif) "da EXIF" else "rilevato dalla mappa") + ")" +
                    (shot.flashMap?.let { " · luce dal flash ${fmt(shot.flashFraction * 100.0)}% dell'immagine" } ?: " · mappa non disponibile, usata quella generica"),
                null,
            )
            Line("Esposizione flash", flashExposureText(shot), null)
            shot.flashMap?.let {
                Labeled("Mappa del flash (bianco = luce del flash)", Modifier.fillMaxWidth(0.5f)) {
                    Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(3f / 4f), contentScale = ContentScale.Crop)
                }
            }
            Line("Metriche", "non applicabili con il flash: la foto deve essere diversa dal mirino", null)
        } else if (r == null) {
            Line("Metriche", "non disponibili (fotogramma del mirino mancante o formato diverso)", null)
        } else {
            Line("Colore ΔE2000 medio", fmt(r.deltaE) + "  (obiettivo ≤ ${fmt(ConsistencyMetrics.TARGET_DELTA_E)})", r.deltaEOk)
            Line("Luminanza", signed(r.luminanceStops) + " stop  (obiettivo ±1/6)", r.luminanceOk)
            Line("Inquadratura", fmt(r.framing * 100) + "%  (spostamento ${r.shiftX},${r.shiftY} px su 96)  (obiettivo ≥ 98%)", r.framingOk)
            shot.reportWithoutAnchor?.let {
                Line("Senza ancoraggio", "ΔE ${fmt(it.deltaE)}, luminanza ${signed(it.luminanceStops)} stop", null)
            }
        }
        Line("Ancoraggio", anchorText(shot.anchor), null)
        Line("Preset", shot.presetName + if (shot.filmEffect) "" else " (effetto spento: foto originale)", null)
        Line("Risoluzione", "${shot.photoWidth} × ${shot.photoHeight}", null)
        Line("Sviluppo", "${shot.developMillis} ms", null)
        Line("Salvata in", shot.savedAt, null)
        Spacer(Modifier.height(8.dp))
        Text(
            "Metriche calcolate su versioni ridotte senza grana. Il fotogramma del mirino precede lo scatto di qualche " +
                "decimo di secondo: se la scena o il telefono si muovono, la differenza cresce.",
            color = Color(0xFFB9B2A3), fontSize = 11.sp,
        )
    }
}

@Composable
private fun Labeled(label: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier) {
        Text(label, color = Color(0xFFB9B2A3), fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
        Box(Modifier.clip(RoundedCornerShape(4.dp))) { content() }
    }
}

@Composable
private fun Line(label: String, value: String, ok: Boolean?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            when (ok) { true -> "✓ "; false -> "✗ "; null -> "· " },
            color = when (ok) { true -> Color(0xFF8FD18B); false -> Color(0xFFFF7A6B); null -> Color(0xFFB9B2A3) },
            fontFamily = FontFamily.Monospace, fontSize = 13.sp,
        )
        Column {
            Text(label, color = Color(0xFFEDE6D6), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(value, color = Color(0xFFB9B2A3), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

private fun fmt(v: Double) = String.format(Locale.ITALY, "%.2f", v)
private fun signed(v: Double) = (if (v >= 0) "+" else "") + fmt(v)

private fun anchorText(a: ColorAnchor.Result?): String = when {
    a == null -> "non applicato"
    a.method == ColorAnchor.Method.IDENTITY -> "non applicato (${a.samples} campioni utili)"
    a.method == ColorAnchor.Method.MISFRAMED -> "non applicato: il mirino e la foto non inquadrano la stessa scena (telefono mosso?)"
    else -> {
        val m = a.matrix
        val kind = if (a.method == ColorAnchor.Method.MATRIX) "matrice 3×3" else "guadagni per canale"
        "$kind, diagonale R ${fmt(m[0].toDouble())} G ${fmt(m[4].toDouble())} B ${fmt(m[8].toDouble())} (${a.samples} campioni)"
    }
}

private fun flashExposureText(shot: ShotResult): String {
    val e = shot.flashExposure ?: return "non registrata"
    val time = e.exposureNs?.let { ns -> "1/" + (1e9 / ns).roundToInt() + " s" } ?: "tempo ?"
    val iso = e.iso?.let { "ISO $it" } ?: "ISO ?"
    return if (e.fixed) {
        "tempo fisso con LED · $time · $iso"
    } else {
        "ripiego: flash automatico −1,5 EV (" + (e.reason ?: "motivo sconosciuto") + ") · $time · $iso"
    }
}

/** Short text summary of a shot, kept with the frame and shown after development. */
internal fun shotNotes(shot: ShotResult): String {
    val r = shot.report
    val lines = mutableListOf<String>()
    if (shot.flashFired) {
        lines += "Flash: " + flashExposureText(shot) +
            (if (shot.flashMap != null) ", luce dal flash ${fmt(shot.flashFraction * 100.0)}%" else ", mappa generica")
    } else if (r != null) {
        lines += "ΔE ${fmt(r.deltaE)} · luminanza ${signed(r.luminanceStops)} stop · inquadratura ${fmt(r.framing * 100)}%"
        shot.reportWithoutAnchor?.let { lines += "Senza ancoraggio: ΔE ${fmt(it.deltaE)}" }
    } else {
        lines += "Metriche non disponibili"
    }
    lines += "Ancoraggio: " + anchorText(shot.anchor)
    shot.processing?.let { lines += "Telefono: $it" }
    lines += "Sviluppo: ${shot.developMillis} ms" + if (shot.filmEffect) "" else " · effetto spento"
    return lines.joinToString("\n")
}

