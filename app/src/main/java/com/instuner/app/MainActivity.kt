package com.instuner.app

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.instuner.app.audio.MicrophoneEngine
import com.instuner.app.audio.KarplusStrongSynthesizer
import com.instuner.app.data.Presets
import com.instuner.app.data.Tuning
import com.instuner.app.detection.PitchMath
import com.instuner.app.detection.PitchResult
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private var engine: MicrophoneEngine? = null
    private var referenceTrack: AudioTrack? = null
    private var permissionContinuation: (() -> Unit)? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) permissionContinuation?.invoke(); permissionContinuation = null }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { InstunerApp() } }
    override fun onPause() { super.onPause(); engine?.stop(); referenceTrack?.release(); referenceTrack = null }
    override fun onResume() { super.onResume(); if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) engine?.start() }
    private fun playReference(midi: Int, a4: Float, instrument: String, restart: () -> Unit) {
        engine?.stop(); referenceTrack?.release()
        val sampleRate = 44100; val pcm = KarplusStrongSynthesizer(sampleRate).render(midi, a4, instrument)
        val durationMs = pcm.size * 1000L / sampleRate
        val track = AudioTrack.Builder().setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        referenceTrack = track; track.write(pcm, 0, pcm.size); track.play()
        android.os.Handler(mainLooper).postDelayed({ if (referenceTrack === track) { track.release(); referenceTrack = null; restart() } }, durationMs + 80)
    }
    @Composable private fun InstunerApp() {
        val store = remember { com.instuner.app.data.TuningStore(this) }; val scope = rememberCoroutineScope(); var custom by remember { mutableStateOf(emptyList<Tuning>()) }
        var tuning by remember { mutableStateOf(Presets.all.first()) }; var pitch by remember { mutableStateOf<PitchResult?>(null) }
        var instrument by remember { mutableStateOf(tuning.instrument) }; var listening by remember { mutableStateOf(false) }
        var a4 by remember { mutableFloatStateOf(440f) }; var chromatic by remember { mutableStateOf(false) }; var locked by remember { mutableStateOf<Int?>(null) }
        var showTunings by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
        val recent = remember { mutableStateListOf<Float>() }
        LaunchedEffect(Unit) { val loaded = store.load(); custom = loaded; val last = store.lastId(); tuning = (Presets.all + loaded).firstOrNull { it.id == last } ?: Presets.all.first() }
        fun start() { if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { permissionContinuation = { start() }; permission.launch(Manifest.permission.RECORD_AUDIO) } else { engine?.stop(); engine = MicrophoneEngine({ value -> pitch = value }, { error = "Microphone unavailable: $it" }); engine?.start(); listening = true } }
        fun stop() { engine?.stop(); pitch = null; listening = false }
        MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8BD5A8), background = Color(0xFF101411), surface = Color(0xFF1A211D))) {
            Surface(Modifier.fillMaxSize()) { if (showTunings) TuningPicker(tuning, custom, { chosen -> tuning = chosen; instrument = chosen.instrument; scope.launch { store.save(custom, chosen.id) }; showTunings = false; locked = null }, { updated -> custom = updated; scope.launch { store.save(updated, tuning.id) } }) else PortraitTuner(tuning, custom, pitch, a4, instrument, listening, locked, error, { selected -> instrument = selected; tuning = (Presets.all + custom).firstOrNull { it.instrument == selected } ?: tuning }, { chosen -> tuning = chosen; instrument = chosen.instrument; locked = null }, { if (listening) stop() else start() }, { showTunings = true }, { note -> locked = if (locked == note) null else note; playReference(note, a4, tuning.instrument) { start() } }, { error = null }, { a4 = it }, { note -> playReference(note, a4, tuning.instrument) { start() } }) }
        }
    }
}

@Composable private fun PortraitTuner(tuning: Tuning, custom: List<Tuning>, result: PitchResult?, a4: Float, instrument: String, listening: Boolean, locked: Int?, error: String?, onInstrument: (String) -> Unit, onTuning: (Tuning) -> Unit, onStartStop: () -> Unit, onSettings: () -> Unit, onLock: (Int) -> Unit, onDismiss: () -> Unit, onA4: (Float) -> Unit, onReference: (Int) -> Unit) {
    val cream = Color(0xFFF7F1E5); val ink = Color(0xFF30231D); val red = Color(0xFF8F3025); val wood = Color(0xFF9A5D35); val green = Color(0xFF6E8E4C)
    var tuningMenu by remember { mutableStateOf(false) }; var details by remember { mutableStateOf(false) }
    val midi = result?.let { PitchMath.nearestMidi(it.frequency, a4) }; val active = locked ?: midi?.let { tuning.midi.minByOrNull { target -> abs(target - it) } }
    val cents = if (result != null && active != null) PitchMath.cents(result.frequency, active, a4) else 0f; val inTune = result != null && abs(cents) <= 5
    val instruction = when { !listening -> "Tap Start"; result == null -> "Pluck one string"; inTune -> "In tune!"; cents < 0 -> "Too low: tighten"; else -> "Too high: loosen" }
    val instrumentTunings = Presets.all.filter { it.instrument == instrument }.take(3)
    Column(Modifier.fillMaxSize().background(cream).padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Guitar", "Ukulele").forEach { name -> FilterChip(selected = instrument == name, onClick = { onInstrument(name) }, label = { Text(name) }) } }
            Button(onClick = onSettings, colors = ButtonDefaults.buttonColors(containerColor = red), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) { Text("⚙", fontSize = 20.sp, color = Color.White) }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            instrumentTunings.forEach { preset -> AssistChip(onClick = { onTuning(preset) }, label = { Text("${preset.name}  ${preset.notes.joinToString(" ")}") }, colors = AssistChipDefaults.assistChipColors(containerColor = if (preset.id == tuning.id) red else Color.White, labelColor = if (preset.id == tuning.id) Color.White else ink)) }
            Box { AssistChip(onClick = { tuningMenu = true }, label = { Text("Other tunings ▾") }, colors = AssistChipDefaults.assistChipColors(containerColor = Color.White, labelColor = ink)); DropdownMenu(expanded = tuningMenu, onDismissRequest = { tuningMenu = false }) { (Presets.all.filter { it.instrument == instrument }.drop(3) + custom.filter { it.instrument == instrument }).forEach { preset -> DropdownMenuItem(text = { Text("${preset.name}  ${preset.notes.joinToString(" ")}") }, onClick = { tuningMenu = false; onTuning(preset) }) } } }
        }
        Spacer(Modifier.height(4.dp))
        Text("${tuning.name}  ·  ${tuning.notes.joinToString("  ")}", color = ink.copy(alpha = .65f), fontSize = 12.sp)
        Dial(cents = cents, active = listening && result != null, good = inTune, ink = ink, green = green)
        Text(active?.let(PitchMath::noteName) ?: "—", color = ink, fontSize = 52.sp, fontWeight = FontWeight.Bold)
        Text(instruction, color = ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { details = !details }) { Text(if (details) "Hide details" else "Show details", color = red) }
        if (details) Text(if (result == null) "— Hz   — cents" else "%.1f Hz   %+.1f cents".format(result.frequency, cents), color = ink.copy(alpha = .7f))
        Headstock(tuning, instrument, active, locked, wood, red, onLock, onReference)
        Button(onClick = onStartStop, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = red)) { Text(if (listening) "Stop" else "Start", fontSize = 20.sp, color = Color.White) }
        if (error != null) AlertDialog(onDismissRequest = onDismiss, title = { Text("Microphone access needed") }, text = { Text("Allow microphone access in Android Settings: Apps → Instuner → Permissions → Microphone.\n\n$error") }, confirmButton = { Button(onClick = { onDismiss(); onStartStop() }) { Text("Try again") } })
    }
}

@Composable private fun Dial(cents: Float, active: Boolean, good: Boolean, ink: Color, green: Color) {
    Canvas(Modifier.fillMaxWidth().height(126.dp).padding(horizontal = 30.dp, vertical = 6.dp)) {
        val stroke = 15f; val arcSize = Size(size.width - stroke, size.height * 2f - stroke); val topLeft = Offset(stroke / 2f, size.height - stroke)
        drawArc(ink.copy(alpha = .18f), 180f, 180f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        drawArc(green, 166f, 28f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        val angle = Math.toRadians((180f + cents.coerceIn(-50f, 50f) * 1.8f).toDouble()); val center = Offset(size.width / 2f, size.height - stroke); val radius = size.height - stroke * 1.5f
        drawLine(if (good) green else ink, center, Offset(center.x + kotlin.math.cos(angle).toFloat() * radius, center.y + kotlin.math.sin(angle).toFloat() * radius), strokeWidth = 5f)
        drawCircle(if (active) ink else ink.copy(alpha = .5f), center, 8f)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 34.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("Flat", color = ink.copy(alpha = .7f)); Text("Sharp", color = ink.copy(alpha = .7f)) }
}

@Composable private fun Headstock(tuning: Tuning, instrument: String, active: Int?, locked: Int?, wood: Color, red: Color, onLock: (Int) -> Unit, onReference: (Int) -> Unit) {
    val left = tuning.midi.filterIndexed { index, _ -> index % 2 == 0 }; val right = tuning.midi.filterIndexed { index, _ -> index % 2 == 1 }
    Box(Modifier.fillMaxWidth().height(if (instrument == "Guitar") 210.dp else 170.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val cx = size.width / 2f; val path = Path().apply { moveTo(cx - 66f, 18f); lineTo(cx + 66f, 18f); lineTo(cx + 54f, size.height - 12f); lineTo(cx - 54f, size.height - 12f); close() }; drawPath(path, wood); for (i in tuning.midi.indices) { val y = 48f + i * ((size.height - 80f) / tuning.midi.size); drawLine(Color.White.copy(alpha = .75f), Offset(cx, y), Offset(if (i % 2 == 0) cx - 46f else cx + 46f, y), 1.5f) } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            PegColumn(left, tuning, active, locked, red, onLock, onReference)
            PegColumn(right, tuning, active, locked, red, onLock, onReference)
        }
    }
}

@Composable private fun PegColumn(notes: List<Int>, tuning: Tuning, active: Int?, locked: Int?, red: Color, onLock: (Int) -> Unit, onReference: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) { notes.forEach { note -> val selected = active == note; Button(onClick = { onLock(note); onReference(note) }, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp), colors = ButtonDefaults.buttonColors(containerColor = if (selected) red else Color(0xFF3A302B))) { Text("${tuning.midi.indexOf(note) + 1}  ${PitchMath.noteName(note)}${if (locked == note) " ✓" else ""}", color = Color.White, fontSize = 12.sp) } } }
}

@Composable private fun Tuner(tuning: Tuning, result: PitchResult?, a4: Float, chromatic: Boolean, locked: Int?, error: String?, onRetry: () -> Unit, onTunings: () -> Unit, onChromatic: () -> Unit, onLock: (Int) -> Unit, onDismiss: () -> Unit, onA4: (Float) -> Unit, onReference: (Int) -> Unit) {
    val midi = result?.let { PitchMath.nearestMidi(it.frequency, a4) }; val displayed = if (chromatic) midi else locked ?: midi?.let { tuning.midi.minByOrNull { target -> abs(target - it) } }
    val cents = if (result != null && displayed != null) PitchMath.cents(result.frequency, displayed, a4) else 0f; val good = abs(cents) <= 5
    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("INSTUNER", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); TextButton(onClick = onTunings) { Text(tuning.name) } }
        Text(if (chromatic) "Chromatic" else tuning.instrument, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(48.dp)); Text(displayed?.let(PitchMath::noteName) ?: "—", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
        Text(if (result != null) "%.1f Hz".format(result.frequency) else "Listening…", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(32.dp)); Text(if (result == null) "Play a string" else if (good) "In tune" else if (cents < 0) "Tune up" else "Tune down", color = if (good) Color(0xFF8BD5A8) else MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp)); LinearProgressIndicator(progress = { ((cents + 50f) / 100f).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(10.dp))
        Text(if (result != null) "%+.1f cents".format(cents) else "— cents", modifier = Modifier.padding(8.dp), color = if (good) Color(0xFF8BD5A8) else MaterialTheme.colorScheme.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(chromatic, { onChromatic() }, label = { Text("Chromatic") }); TextButton(onClick = { onA4(if (a4 >= 450) 430f else a4 + 1) }) { Text("A4 %.0f Hz".format(a4)) } }
        Spacer(Modifier.height(22.dp)); Text("Tap a string to lock", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { tuning.midi.forEachIndexed { index, note -> FilterChip(locked == note, { onLock(note) }, label = { Text(PitchMath.noteName(note)) }) } }
        TextButton(onClick = { onReference(displayed ?: tuning.midi.first()) }) { Text("▶ Hear reference tone") }
        if (error != null) AlertDialog(onDismissRequest = onDismiss, title = { Text("Microphone needed") }, text = { Text("Instuner listens to your instrument through the microphone. Please allow microphone access and make sure no other app is using it.\n\n$error") }, confirmButton = { Button(onClick = { onDismiss(); onRetry() }) { Text("Try again") } })
    }
}

@Composable private fun TuningPicker(selected: Tuning, custom: List<Tuning>, onSelected: (Tuning) -> Unit, onCustomChanged: (List<Tuning>) -> Unit) {
    var editing by remember { mutableStateOf<Tuning?>(null) }
    Column(Modifier.fillMaxSize().padding(20.dp)) { Text("Tunings", style = MaterialTheme.typography.headlineMedium); Spacer(Modifier.height(12.dp)); LazyColumn { items(Presets.all + custom) { tuning -> ListItem(headlineContent = { Text(tuning.name) }, supportingContent = { Text("${tuning.instrument} · ${tuning.notes.joinToString("  ")}") }, modifier = Modifier.clickable { onSelected(tuning) }, trailingContent = { Row { if (tuning.custom) { TextButton(onClick = { editing = tuning }) { Text("Edit") }; TextButton(onClick = { onCustomChanged(custom - tuning) }) { Text("Delete") } }; if (tuning.id == selected.id) Text("✓", color = MaterialTheme.colorScheme.primary) } }) } } }
        Button(onClick = { editing = Tuning("custom_${System.currentTimeMillis()}", "My tuning", "Guitar", listOf(40,45,50,55,59,64), true) }, modifier = Modifier.fillMaxWidth()) { Text("Create custom tuning") }
    // The Column is closed above; keep TuningPicker open for the editor overlay.
    editing?.let { CustomEditor(it, { saved -> onCustomChanged((custom.filterNot { it.id == saved.id }) + saved); editing = null }, { editing = null }) }
}

@Composable private fun CustomEditor(initial: Tuning, onSave: (Tuning) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }; var values by remember { mutableStateOf(initial.midi.map(Int::toString)) }
    AlertDialog(onDismissRequest = onCancel, title = { Text("Custom tuning") }, text = { Column { OutlinedTextField(name, { name = it }, label = { Text("Name") }); Text("MIDI note values (C4 = 60)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp)); values.forEachIndexed { index, value -> Row(verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(value, { v -> values = values.toMutableList().also { it[index] = v } }, label = { Text("String ${index + 1}") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)); if (values.size > 4) TextButton(onClick = { values = values.toMutableList().also { it.removeAt(index) } }) { Text("×") } } }; if (values.size < 8) TextButton(onClick = { values = values + "60" }) { Text("Add string") } } }, confirmButton = { Button(onClick = { val midi = values.mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 24..96 } }; if (midi.size == values.size && midi.size in 4..8) onSave(initial.copy(name = name.ifBlank { "Custom tuning" }, midi = midi)) }) { Text("Save") } }, dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } })
}
