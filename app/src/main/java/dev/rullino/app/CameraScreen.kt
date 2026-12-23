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
import dev.rullino.filmengine.FilmLuts
import dev.rullino.filmengine.FilmPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.core.content.ContextCompat
import dev.rullino.roll.LabDuration
import dev.rullino.roll.RollEntity
import dev.rullino.roll.RollRepository
import dev.rullino.roll.RollStatus
import dev.rullino.roll.RollStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.flowOf


@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences("prototype", android.content.Context.MODE_PRIVATE) }
    val settings = remember { AppSettings(context) }
    val repository = remember { RollRepository.get(context) }
    val loaded by repository.observeLoadedRoll().collectAsState(initial = null)
    val exposed by remember(loaded?.id) { loaded?.let { repository.observeFrameCount(it.id) } ?: flowOf(0) }.collectAsState(initial = 0)
    var preset by remember { mutableStateOf(FilmPresets.byId(prefs.getString("preset", null))) }
    // The loaded roll decides the film (F-001).
    LaunchedEffect(loaded?.presetId) { loaded?.let { preset = FilmPresets.byId(it.presetId) } }
    var effectOn by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var confirmDevelop by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showRolls by remember { mutableStateOf(false) }
    var style by remember { mutableStateOf(settings.style) }
    var dateStamp by remember { mutableStateOf(settings.dateStamp) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // Bake the film LUTs off the main thread, before the first preset switch needs them (F-011).
    LaunchedEffect(Unit) { withContext(Dispatchers.Default) { FilmLuts.prewarm() } }
    LaunchedEffect(Unit) {
        repository.defaultLab = settings.labDuration
        repository.completeOverdue()
    }
    // The loaded roll's own style decides what may be shown, not the settings (F-005).
    val rollStyle = loaded?.style ?: style
    LaunchedEffect(info) { if (info != null) { delay(5000); info = null } }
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

    /** Tells the user what happened to a closed roll; asks for the notification permission (F-005). */
    fun announceClosed(closed: RollEntity) {
        if (closed.style == RollStyle.DISPOSABLE && closed.status == RollStatus.LAB && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val ready = closed.readyAt ?: 0L
        info = when {
            closed.style == RollStyle.FREE -> "Rullino finito: ne carico uno nuovo."
            closed.status == RollStatus.DEVELOPED -> "Rullino sviluppato: foto in galleria."
            ready <= System.currentTimeMillis() -> "Rullino in laboratorio: pronto tra pochi minuti."
            else -> "Rullino in laboratorio: pronto alle " +
                SimpleDateFormat("HH:mm", Locale.ITALY).format(Date(ready)) + ". Ti avviso con una notifica."
        }
    }

    /** "Sviluppa ora": closes the loaded roll; the shutter is disabled meanwhile. */
    fun developNow(roll: RollEntity) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                repository.close(roll.id, settings.labDuration)?.let { announceClosed(it) }
            } catch (t: Throwable) {
                error = "Sviluppo non riuscito: ${t.message ?: t}"
            } finally {
                busy = false
            }
        }
    }

    fun shoot() {
        if (busy) return
        busy = true
        error = null
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            blink = true
            try {
                val roll = repository.ensureLoaded(preset.id, settings.style, settings.capacity)
                val shot = takeShot(context, camera, view, processor, preset, effectOn, dateStamp, repository, roll)
                lastShot = shot
                shot.closedRoll?.let { announceClosed(it) }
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
        camera.reducedProcessing = settings.reducedProcessing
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
            "PROTOTIPO F-011 · " + (if (rollStyle == RollStyle.DISPOSABLE) "Usa e getta: foto visibili dopo lo sviluppo" else "Libero: foto subito in galleria"),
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
                Text("ISO ${preset.iso} · modello di pellicola, bozza", color = Muted, fontSize = 11.sp)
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
                Counter((loaded?.capacity ?: settings.capacity) - exposed)
            }
        }

        Box(
            Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp))
                .background(Color.Black).cornerMarks(Cream),
        ) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            if (dateStamp && effectOn) DateStampPreview()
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
            info?.let {
                Text(
                    it, color = Body, fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
                        .background(Cream.copy(alpha = 0.92f), RoundedCornerShape(4.dp)).padding(10.dp),
                )
            }
        }

        PresetStrip(preset, enabled = !busy) { p ->
            scope.launch {
                if (repository.changePreset(p.id, settings.style, settings.capacity)) {
                    preset = p
                    prefs.edit().putString("preset", p.id).apply()
                } else {
                    info = "Pellicola bloccata: finisci il rullino o sviluppalo (stile Usa e getta)."
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("RULLINI", active = false) { showRolls = true }
            if (exposed > 0) Chip("SVILUPPA ORA", active = false, enabled = !busy) { confirmDevelop = true }
            Spacer(Modifier.weight(1f))
            Chip("⚙", active = false, enabled = !busy) { showSettings = true }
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
                lastShot?.takeIf { it.rollStyle == RollStyle.FREE }?.let { shot ->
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
    if (showRolls) RollsScreen(repository) { showRolls = false }
    if (confirmDevelop) {
        val roll = loaded
        AlertDialog(
            onDismissRequest = { confirmDevelop = false },
            title = { Text("Sviluppare ora?") },
            text = {
                Text(
                    "Il rullino si chiude con $exposed scatti" +
                        (if (roll?.style == RollStyle.DISPOSABLE) " e va in laboratorio (${labText(settings.labDuration)})." else ".") +
                        " Gli scatti rimasti si perdono.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDevelop = false
                    if (roll != null) developNow(roll)
                }) { Text("SVILUPPA") }
            },
            dismissButton = { TextButton(onClick = { confirmDevelop = false }) { Text("ANNULLA") } },
        )
    }
    if (showSettings) {
        PrototypeSettings(settings, onDismiss = {
            showSettings = false
            style = settings.style
            dateStamp = settings.dateStamp
            // The phone's processing is set when the camera is bound (M-F011.3): rebind on change.
            if (camera.reducedProcessing != settings.reducedProcessing) {
                camera.reducedProcessing = settings.reducedProcessing
                camera.bind(owner, view) { error = it.message ?: it.toString() }
            }
            repository.defaultLab = settings.labDuration
            // An empty loaded roll follows the new settings at once.
            scope.launch { repository.changePreset(preset.id, settings.style, settings.capacity) }
        })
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
internal fun Chip(label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
            .background(if (active) Accent else Panel)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = (if (active) Body else Cream).copy(alpha = if (enabled) 1f else 0.4f),
            fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun PresetStrip(selected: FilmPreset, enabled: Boolean, onSelect: (FilmPreset) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(FilmPresets.all, key = { it.id }) { p ->
            Chip(p.displayName.uppercase(), active = p == selected, enabled = enabled) { onSelect(p) }
        }
    }
}

/**
 * Date stamp preview (option for every film, M-F011.3), drawn by the UI with the same proportions [DateStamp] uses on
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

private fun labText(d: LabDuration) = when (d) {
    LabDuration.IMMEDIATE -> "immediato"
    LabDuration.ONE_HOUR -> "1 ora"
    LabDuration.ONE_DAY -> "24 ore"
}

/** Provisional settings (P4.4a); the real screen and the first-launch choice come in P4.4b. */
@Composable
private fun PrototypeSettings(settings: AppSettings, onDismiss: () -> Unit) {
    var style by remember { mutableStateOf(settings.style) }
    var lab by remember { mutableStateOf(settings.labDuration) }
    var test by remember { mutableStateOf(settings.testRoll) }
    var stamp by remember { mutableStateOf(settings.dateStamp) }
    var reduced by remember { mutableStateOf(settings.reducedProcessing) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Impostazioni (provvisorie)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Valgono dal prossimo rullino (o subito, se quello caricato è vuoto).", fontSize = 12.sp)
                Chip("STILE: " + if (style == RollStyle.DISPOSABLE) "USA E GETTA" else "LIBERO", active = true) {
                    style = if (style == RollStyle.DISPOSABLE) RollStyle.FREE else RollStyle.DISPOSABLE
                    settings.style = style
                }
                Chip("LABORATORIO: " + labText(lab).uppercase(), active = true) {
                    lab = LabDuration.entries[(lab.ordinal + 1) % LabDuration.entries.size]
                    settings.labDuration = lab
                }
                Chip("RULLINO DI PROVA (3 SCATTI): " + if (test) "SÌ" else "NO", active = test) {
                    test = !test
                    settings.testRoll = test
                }
                Text("Subito:", fontSize = 12.sp)
                Chip("DATA SULLA FOTO: " + if (stamp) "SÌ" else "NO", active = stamp) {
                    stamp = !stamp
                    settings.dateStamp = stamp
                }
                Chip("ELABORAZIONE TELEFONO: " + if (reduced) "RIDOTTA" else "NORMALE", active = reduced) {
                    reduced = !reduced
                    settings.reducedProcessing = reduced
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

