package com.instuner.app.data

data class Tuning(val id: String, val name: String, val instrument: String, val midi: List<Int>, val custom: Boolean = false) {
    val notes get() = midi.map { com.instuner.app.detection.PitchMath.noteName(it) }
}

object Presets {
    private fun n(vararg values: Int) = values.toList()
    val all = listOf(
        Tuning("guitar_standard", "Standard", "Guitar", n(40,45,50,55,59,64)),
        Tuning("guitar_half", "Half step down", "Guitar", n(39,44,49,54,58,63)),
        Tuning("guitar_full", "Full step down", "Guitar", n(38,43,48,53,57,62)),
        Tuning("drop_d", "Drop D", "Guitar", n(38,45,50,55,59,64)),
        Tuning("drop_c", "Drop C", "Guitar", n(36,43,48,53,57,62)),
        Tuning("dadgad", "DADGAD", "Guitar", n(38,45,50,55,57,62)),
        Tuning("open_g", "Open G", "Guitar", n(38,43,50,55,59,62)),
        Tuning("open_d", "Open D", "Guitar", n(38,45,50,54,57,62)),
        Tuning("uke_high_g", "Standard high G", "Ukulele", n(67,60,64,69)),
        Tuning("uke_low_g", "Low G", "Ukulele", n(55,60,64,69)),
        Tuning("uke_half", "Half step down", "Ukulele", n(66,59,63,68)),
        Tuning("uke_d", "D tuning", "Ukulele", n(69,62,66,71)),
        Tuning("baritone", "Baritone", "Ukulele", n(50,55,59,64))
    )
}
