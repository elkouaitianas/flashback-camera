package dev.rullino.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.rullino.camera.FilmViewfinderView
import dev.rullino.camera.ViewfinderCamera
import dev.rullino.filmengine.FilmPreset
import dev.rullino.filmengine.FilmPresets
import dev.rullino.roll.RollState

// Palette of the "Analogico tattile" direction (F-009): own colours, no film-brand trade dress.
private val Body = Color(0xFF1F1F22)
private val Panel = Color(0xFF2A2A2E)
private val Cream = Color(0xFFEDE6D6)
private val Muted = Color(0xFFB9B2A3)
private val Accent = Color(0xFFE8834A)

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences("prototype", android.content.Context.MODE_PRIVATE) }
    var preset by remember { mutableStateOf(FilmPresets.byId(prefs.getString("preset", null))) }
    var effectOn by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val roll = remember { RollState() }
    val view = remember { FilmViewfinderView(context) }
    view.look = preset.look

    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        ViewfinderCamera.bind(context, owner, view) { error = it.message ?: it.toString() }
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Column(
        Modifier.fillMaxSize().background(Body).safeDrawingPadding().padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Prototype banner: states plainly what works and what does not yet.
        Text(
            "PROTOTIPO P4.2 · solo mirino · scatto non ancora disponibile",
            color = Body, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth().padding(top = 8.dp)
                .background(Accent, RoundedCornerShape(4.dp)).padding(6.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(preset.displayName.uppercase(), color = Cream, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("ISO ${preset.iso} · parametri a mano, non calibrato", color = Muted, fontSize = 11.sp)
            }
            Counter(roll.remaining)
        }

        Box(
            Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp))
                .background(Color.Black).cornerMarks(Cream),
        ) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            if (preset.dateStamp && effectOn) DateStampPreview(Modifier.align(Alignment.BottomEnd))
            error?.let {
                Text("Errore fotocamera: $it", color = Cream, modifier = Modifier.align(Alignment.Center).padding(16.dp))
            }
        }

        PresetStrip(preset) {
            preset = it
            prefs.edit().putString("preset", it.id).apply()
        }

        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip(if (effectOn) "PELLICOLA" else "ORIGINALE", active = effectOn) {
                effectOn = !effectOn
                view.effectEnabled = effectOn
            }
            // Shutter: visible but disabled until P4.3.
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(Panel)
                    .border(BorderStroke(3.dp, Muted.copy(alpha = 0.5f)), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("P4.3", color = Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
            Spacer(Modifier.size(width = 104.dp, height = 1.dp))
        }
    }
}

@Composable
private fun Counter(remaining: Int) {
    Box(
        Modifier.background(Panel, RoundedCornerShape(6.dp)).border(1.dp, Muted.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(remaining.toString().padStart(2, '0'), color = Cream, fontSize = 22.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
            .background(if (active) Accent else Panel)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (active) Body else Cream, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PresetStrip(selected: FilmPreset, onSelect: (FilmPreset) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(FilmPresets.all, key = { it.id }) { p ->
            Chip(p.displayName.uppercase(), active = p == selected) { onSelect(p) }
        }
    }
}

/**
 * Date stamp preview (Anni '90). Approximate: drawn by the UI over the viewfinder. From P4.3 it
 * is rendered into the photo by the film pipeline itself.
 */
@Composable
private fun DateStampPreview(modifier: Modifier) {
    val date = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("''yy  M  d")) }
    Text(
        date,
        modifier = modifier.padding(end = 22.dp, bottom = 18.dp),
        style = TextStyle(
            color = Color(0xFFFF9A3C), fontSize = 17.sp, fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold, shadow = Shadow(Color(0xFFFF6A00), blurRadius = 10f),
        ),
    )
}

/** Corner marks of the viewfinder frame (F-009). */
private fun Modifier.cornerMarks(color: Color) = drawWithContent {
    drawContent()
    val l = 22.dp.toPx(); val m = 10.dp.toPx(); val w = 2.dp.toPx()
    val pts = listOf(Offset(m, m) to Offset(1f, 1f), Offset(size.width - m, m) to Offset(-1f, 1f),
        Offset(m, size.height - m) to Offset(1f, -1f), Offset(size.width - m, size.height - m) to Offset(-1f, -1f))
    for ((p, d) in pts) {
        drawLine(color, p, Offset(p.x + d.x * l, p.y), w)
        drawLine(color, p, Offset(p.x, p.y + d.y * l), w)
    }
}

@Composable
fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Body).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Serve l'accesso alla fotocamera per il mirino.", color = Cream, fontSize = 16.sp)
        Spacer(Modifier.height(16.dp))
        Chip("CONSENTI", active = true, onClick = onRequest)
    }
}
