package world.phantasmal.web.questEditor.widgets

/** DAT room of an entity or event (newserv and pso-decomp call it `room`; qedit calls it "section"), not the player's Section ID colour. */
internal fun roomLabel(room: Int): String = "Room $room"

/** DAT wave number of an enemy or event (newserv `wave_number`). */
internal fun waveNumberLabel(waveNumber: Int): String = "Wave number $waveNumber"
