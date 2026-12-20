package dev.rullino.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import dev.rullino.filmengine.FilmPresets
import dev.rullino.roll.FrameEntity
import dev.rullino.roll.RollRepository
import dev.rullino.roll.RollRules
import dev.rullino.roll.RollStatus
import dev.rullino.roll.RollStyle
import dev.rullino.roll.RollWithFrames
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Rolls (P4.4a, simple version; the contact-sheet look comes in P4.4c): the roll in the camera
 * (numbered frames only), rolls in the lab (time left), developed rolls (photos).
 */
@Composable
fun RollsScreen(repository: RollRepository, onClose: () -> Unit) {
    val rolls by repository.observeRolls().collectAsState(initial = emptyList())
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    var open by remember { mutableStateOf<Pair<RollWithFrames, FrameEntity>?>(null) }
    BackHandler { if (open != null) open = null else onClose() }
    RollsContent(rolls, now, onClose) { r, f -> open = r to f }
    open?.let { (r, f) -> FrameScreen(r, f) { open = null } }
}

/** The list itself, without data loading (also used by the screenshot tests). */
@Composable
internal fun RollsContent(rolls: List<RollWithFrames>, now: Long, onClose: () -> Unit, onOpen: (RollWithFrames, FrameEntity) -> Unit) {
    Column(Modifier.fillMaxSize().background(Body).safeDrawingPadding().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("RULLINI", color = Cream, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Chip("CHIUDI", active = true, onClick = onClose)
        }
        Spacer(Modifier.height(12.dp))
        if (rolls.isEmpty()) Text("Nessun rullino: scatta la prima foto.", color = Muted, fontSize = 14.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(rolls, key = { it.roll.id }) { r -> RollCard(r, now) { f -> onOpen(r, f) } }
        }
    }
}

@Composable
private fun RollCard(item: RollWithFrames, now: Long, onOpen: (FrameEntity) -> Unit) {
    val roll = item.roll
    val preset = FilmPresets.byId(roll.presetId)
    val style = if (roll.style == RollStyle.DISPOSABLE) "Usa e getta" else "Libero"
    val status = when (roll.status) {
        RollStatus.LOADED -> "IN MACCHINA"
        RollStatus.LAB -> "IN LABORATORIO"
        RollStatus.DEVELOPED -> "SVILUPPATO"
    }
    Column(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp))
            .border(1.dp, Muted.copy(alpha = 0.3f), RoundedCornerShape(8.dp)).padding(12.dp),
    ) {
        Text("$status · ${preset.displayName.uppercase()}", color = if (roll.status == RollStatus.LAB) Accent else Cream,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        val detail = when (roll.status) {
            RollStatus.LOADED -> "$style · ${item.frames.size}/${roll.capacity} scatti · caricato ${dateTime(roll.loadedAt)}"
            RollStatus.LAB -> {
                val ready = roll.readyAt ?: now
                val left = RollRules.remaining(now, ready)
                "${item.frames.size} foto · pronto " + (if (left == 0L) "a momenti" else "tra ${duration(left)} (alle ${time(ready)})")
            }
            RollStatus.DEVELOPED -> "${item.frames.size} foto in galleria · sviluppato ${dateTime(roll.developedAt ?: now)}"
        }
        Text(detail, color = Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(10.dp))
        val hidden = RollRules.isHidden(roll.style, roll.status)
        val cells = if (roll.status == RollStatus.LOADED && hidden) roll.capacity else item.frames.size
        val frames = item.frames.associateBy { it.number }
        for (row in (1..cells).chunked(COLUMNS)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (n in row) {
                    val f = frames[n]
                    Box(Modifier.weight(1f).aspectRatio(3f / 4f)) {
                        if (f != null && !hidden) Thumb(f) { onOpen(f) } else FrameSlot(n, exposed = f != null)
                    }
                }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A frame not visible yet: its number, filled when exposed. */
@Composable
private fun FrameSlot(number: Int, exposed: Boolean) {
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(3.dp)).background(if (exposed) Color3 else Body)
            .border(1.dp, Muted.copy(alpha = 0.35f), RoundedCornerShape(3.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(number.toString(), color = if (exposed) Cream else Muted.copy(alpha = 0.5f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}

private val Color3 = Muted.copy(alpha = 0.25f)

@Composable
private fun Thumb(frame: FrameEntity, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, frame.id, frame.galleryUri) {
        value = withContext(Dispatchers.IO) { loadDeveloped(context, frame, 256) }
    }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(3.dp)).background(Body).clickable(onClick = onClick)) {
        bitmap?.let { Image(it.asImageBitmap(), "Fotogramma ${frame.number}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text(frame.number.toString(), color = Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
    }
}

/** One developed frame: developed vs original (F-007), and the prototype notes. */
@Composable
private fun FrameScreen(item: RollWithFrames, frame: FrameEntity, onClose: () -> Unit) {
    val context = LocalContext.current
    val developed by produceState<Bitmap?>(null, frame.id) { value = withContext(Dispatchers.IO) { loadDeveloped(context, frame, 1024) } }
    val original by produceState<Bitmap?>(null, frame.id) {
        value = withContext(Dispatchers.IO) { decodeUpright(File(frame.originalPath), 1024) }
    }
    Column(
        Modifier.fillMaxSize().background(Body).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("FOTOGRAMMA ${frame.number}", color = Cream, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Chip("INDIETRO", active = true, onClick = onClose)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Sviluppata", color = Muted, fontSize = 11.sp)
                Picture(developed)
            }
            Column(Modifier.weight(1f)) {
                Text("Originale (prima dell'effetto)", color = Muted, fontSize = 11.sp)
                Picture(original)
            }
        }
        Spacer(Modifier.height(12.dp))
        val lines = listOf(
            "Preset: ${frame.presetName} · rullino ${if (item.roll.style == RollStyle.DISPOSABLE) "Usa e getta" else "Libero"}",
            "Scattata: ${dateTime(frame.takenAt)}" + if (frame.flashFired) " · flash" else "",
            "Salvata in: ${frame.galleryLocation ?: "privata"}",
        ) + frame.notes.split('\n').filter { it.isNotBlank() }
        for (l in lines) Text(l, color = Cream, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 2.dp))
        Text(
            "La scheda delle metriche è del prototipo: la versione definitiva mostrerà solo foto e dati di scatto.",
            color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun Picture(bitmap: Bitmap?) {
    Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(4.dp)).background(Panel)) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

private const val COLUMNS = 6

/** The developed photo: from the gallery once published, else the private copy. */
private fun loadDeveloped(context: Context, frame: FrameEntity, maxSide: Int): Bitmap? = runCatching {
    val uri = frame.galleryUri
    when {
        uri != null && uri.startsWith("content://") -> {
            val u = Uri.parse(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
            context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
        uri != null -> decodeUpright(File(uri), maxSide)
        else -> frame.privatePath?.let { decodeUpright(File(it), maxSide) }
    }
}.getOrNull()

/** Decodes a JPEG file at reduced size, turned upright from its EXIF orientation. */
private fun decodeUpright(file: File, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
    val bmp = BitmapFactory.decodeFile(file.path, opts) ?: return null
    val degrees = ExifInterface(file).rotationDegrees
    if (degrees == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
}.getOrNull()

private fun sampleSize(w: Int, h: Int, maxSide: Int): Int {
    var s = 1
    while (maxOf(w, h) / (s * 2) >= maxSide) s *= 2
    return s
}

private fun dateTime(ms: Long) = SimpleDateFormat("dd/MM HH:mm", Locale.ITALY).format(Date(ms))
private fun time(ms: Long) = SimpleDateFormat("HH:mm", Locale.ITALY).format(Date(ms))
private fun duration(ms: Long): String {
    val min = (ms + 59_999) / 60_000
    return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
}
