package de.jbecker.tractivewatch.data

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf

object TrackerUi {

    data class Pet(
        val petId: String,
        val name: String,
        val trackerId: String,
    )

    val pets = mutableStateListOf<Pet>()
    val battery = mutableStateMapOf<String, Int>()
    val charging = mutableStateMapOf<String, Boolean>()
    val led = mutableStateMapOf<String, Boolean>()
    val buzzer = mutableStateMapOf<String, Boolean>()
    val live = mutableStateMapOf<String, Boolean>()
    val position = mutableStateMapOf<String, Position>()

    /** (trackerId, "led"/"buzzer"/"live") -> Befehl vom Tracker noch nicht bestätigt */
    val pending = mutableStateMapOf<Pair<String, String>, Boolean>()

    /** Energiesparzone: Dort führt der Tracker Befehle aus der Cloud nicht aus */
    val powerSaving = mutableStateMapOf<String, Boolean>()

    /** null = verbindet, "live" = verbunden, "error" = getrennt */
    var channelStatus = mutableStateOf<String?>(null)
    var loading = mutableStateOf(false)

    /** Lesbarer Fehler vom letzten loadPets() (null = ok) */
    val loadError = mutableStateOf<String?>(null)

    fun reset() {
        pets.clear()
        battery.clear()
        charging.clear()
        led.clear()
        buzzer.clear()
        live.clear()
        position.clear()
        pending.clear()
        powerSaving.clear()
        channelStatus.value = null
        loading.value = false
        loadError.value = null
    }
}
