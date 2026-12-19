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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.rullino.camera.FilmViewfinderView
import dev.rullino.camera.FilmCamera
import dev.rullino.filmengine.DateStamp
import dev.rullino.filmengine.PhotoProcessor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    var roll by remember { mutableStateOf(RollState()) }
    var busy by remember { mutableStateOf(false) }
    var blink by remember { mutableStateOf(false) }
    var lastShot by remember { mutableStateOf<ShotResult?>(null) }
    var showComparison by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val view = remember { FilmViewfinderView(context) }
    val camera = remember { FilmCamera(context) }
    val processor = remember { PhotoProcessor() }
    var flash by remember {
        mutableStateOf(runCatching { FilmCamera.Flash.valueOf(prefs.getString("flash", null) ?: "") }.getOrDefault(FilmCamera.Flash.AUTO))
    }
    var willFlash by remember { mutableStateOf(false) }
    view.look = preset.look
    DisposableEffect(camera) {
        camera.onFlashChange = { willFlash = it }
        camera.flash = flash
        onDispose { camera.onFlashChange = null }
    }
    // Approximate flash layer in the viewfinder when the flash will fire (F-008).
    view.flashPreview = willFlash && effectOn
    DisposableEffect(Unit) { onDispose { processor.release() } }

    fun shoot() {
        if (busy) return
        busy = true
        error = null
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            blink = true
            try {
                val shot = takeShot(context, camera, view, processor, preset, effectOn)
                lastShot = shot
                roll = if (roll.isFinished) RollState().expose() else roll.expose()
            } catch (t: Throwable) {
                error = "Scatto non riuscito: ${t.message ?: t}"
            } finally {
                blink = false
                busy = false
            }
        }
        scope.launch { delay(120); blink = false }
    }

    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        camera.bind(owner, view) { error = it.message ?: it.toString() }
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().background(Body).safeDrawingPadding().padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Prototype banner: states plainly what works and what does not yet.
        Text(
            "PROTOTIPO P4.F2 · foto subito in galleria (sviluppo in P4.4)",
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip(
                    "⚡ " + when (flash) { FilmCamera.Flash.AUTO -> "AUTO"; FilmCamera.Flash.ON -> "SÌ"; FilmCamera.Flash.OFF -> "NO" },
                    active = flash != FilmCamera.Flash.OFF,
                ) {
                    flash = when (flash) {
                        FilmCamera.Flash.AUTO -> FilmCamera.Flash.ON
                        FilmCamera.Flash.ON -> FilmCamera.Flash.OFF
                        FilmCamera.Flash.OFF -> FilmCamera.Flash.AUTO
                    }
                    camera.flash = flash
                    prefs.edit().putString("flash", flash.name).apply()
                }
                Spacer(Modifier.size(10.dp))
                Counter(roll.remaining)
            }
        }

        Box(
            Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp))
                .background(Color.Black).cornerMarks(Cream),
        ) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            if (preset.dateStamp && effectOn) DateStampPreview()
            if (willFlash) {
                Text(
                    "⚡ flash" + if (effectOn) " · anteprima approssimata" else "",
                    color = Body, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                        .background(Cream.copy(alpha = 0.85f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            if (blink) Box(Modifier.fillMaxSize().background(Color.Black))
            if (busy && !blink) {
                Text(
                    "SVILUPPO…", color = Cream, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                        .background(Body.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(6.dp),
                )
            }
            error?.let {
                Text(it, color = Cream, modifier = Modifier.align(Alignment.Center).background(Body.copy(alpha = 0.8f)).padding(16.dp))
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
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(if (busy) Panel else Cream)
                    .border(BorderStroke(4.dp, if (busy) Muted.copy(alpha = 0.5f) else Accent), CircleShape)
                    .clickable(enabled = !busy) { shoot() },
            )
            Box(Modifier.size(width = 104.dp, height = 76.dp), contentAlignment = Alignment.CenterEnd) {
                lastShot?.let { shot ->
                    Image(
                        shot.photoPreview.asImageBitmap(), "Ultima foto: confronto con il mirino",
                        Modifier.size(width = 54.dp, height = 72.dp).clip(RoundedCornerShape(4.dp))
                            .border(2.dp, Cream, RoundedCornerShape(4.dp)).clickable { showComparison = true },
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }
    // Overlay (keeps the viewfinder and camera alive underneath).
    val shot = lastShot
    if (showComparison && shot != null) ComparisonScreen(shot) { showComparison = false }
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
 * Date stamp preview (Anni '90), drawn by the UI with the same proportions [DateStamp] uses on
 * the photo (fractions of the frame), so position and size match.
 */
@Composable
private fun DateStampPreview() {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val text = remember { DateStamp.text() }
        val h = with(density) { maxHeight.toPx() }
        val w = with(density) { maxWidth.toPx() }
        val size = DateStamp.TEXT_SIZE * h
        Text(
            text,
            modifier = Modifier.align(Alignment.BottomEnd).padding(
                end = with(density) { (DateStamp.MARGIN_RIGHT * w).toDp() },
                // Text box bottom ≈ baseline + descent (~0.25 em for monospace).
                bottom = with(density) { (DateStamp.MARGIN_BOTTOM * h - 0.25f * size).coerceAtLeast(0f).toDp() },
            ),
            style = TextStyle(
                color = Color(DateStamp.COLOR), fontSize = with(density) { size.toSp() },
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                shadow = Shadow(Color(DateStamp.GLOW), blurRadius = DateStamp.GLOW_RADIUS * size),
            ),
        )
    }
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
