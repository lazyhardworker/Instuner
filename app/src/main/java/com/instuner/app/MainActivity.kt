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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.instuner.app.audio.MicrophoneEngine
import com.instuner.app.data.Presets
import com.instuner.app.data.Tuning
import com.instuner.app.detection.PitchMath
import com.instuner.app.detection.PitchResult
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private var engine: MicrophoneEngine? = null
    private var referenceTrack: AudioTrack? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) engine?.start() }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { InstunerApp() } }
    override fun onPause() { super.onPause(); engine?.stop(); referenceTrack?.release(); referenceTrack = null }
    override fun onResume() { super.onResume(); if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) engine?.start() }
    private fun playReference(midi: Int, a4: Float, restart: () -> Unit) {
        engine?.stop(); referenceTrack?.release()
        val sampleRate = 44100; val durationMs = 700; val count = sampleRate * durationMs / 1000
        val frequency = PitchMath.midiToFrequency(midi, a4); val pcm = ShortArray(count)
        for (i in pcm.indices) pcm[i] = (kotlin.math.sin(2.0 * Math.PI * frequency * i / sampleRate) * 0.22 * Short.MAX_VALUE).toInt().toShort()
        val track = AudioTrack.Builder().setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        referenceTrack = track; track.write(pcm, 0, pcm.size); track.play()
        android.os.Handler(mainLooper).postDelayed({ if (referenceTrack === track) { track.release(); referenceTrack = null; restart() } }, durationMs.toLong() + 80)
    }
    @Composable private fun InstunerApp() {
        val store = remember { com.instuner.app.data.TuningStore(this) }; val scope = rememberCoroutineScope(); var custom by remember { mutableStateOf(emptyList<Tuning>()) }
        var tuning by remember { mutableStateOf(Presets.all.first()) }; var pitch by remember { mutableStateOf<PitchResult?>(null) }
        var a4 by remember { mutableFloatStateOf(440f) }; var chromatic by remember { mutableStateOf(false) }; var locked by remember { mutableStateOf<Int?>(null) }
        var showTunings by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
        val recent = remember { mutableStateListOf<Float>() }
        LaunchedEffect(Unit) { val loaded = store.load(); custom = loaded; val last = store.lastId(); tuning = (Presets.all + loaded).firstOrNull { it.id == last } ?: Presets.all.first() }
        fun start() { if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.RECORD_AUDIO) else { engine?.stop(); engine = MicrophoneEngine({ value -> pitch = value }, { error = "Microphone unavailable: $it" }); engine?.start() } }
        LaunchedEffect(Unit) { start() }
        MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8BD5A8), background = Color(0xFF101411), surface = Color(0xFF1A211D))) {
            Surface(Modifier.fillMaxSize()) { if (showTunings) TuningPicker(tuning, custom, { chosen -> tuning = chosen; scope.launch { store.save(custom, chosen.id) }; showTunings = false; locked = null }, { updated -> custom = updated; scope.launch { store.save(updated, tuning.id) } }) else Tuner(tuning, pitch, a4, chromatic, locked, error, { start() }, { showTunings = true }, { chromatic = !chromatic }, { locked = if (locked == it) null else it }, { error = null }, { a4 = it }, { note -> playReference(note, a4) { start() } }) }
        }
    }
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
