package com.pet001kambala.repo

import com.fazecast.jSerialComm.SerialPort
import com.google.gson.Gson
import java.util.UUID

enum class ScaleProtocol(private val label: String) {
    DINI_ARGEO("Dini Argeo extended"),
    LEGACY("Legacy 17-byte");

    override fun toString() = label
}

data class ScaleProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Current scale",
    val port: String = "COM5",
    val baud: Int = 9600,
    val dataBits: Int = 8,
    val stopBits: Int = SerialPort.ONE_STOP_BIT,
    val parity: Int = SerialPort.NO_PARITY,
    val flowControl: Int = SerialPort.FLOW_CONTROL_DISABLED,
    val protocol: ScaleProtocol = ScaleProtocol.DINI_ARGEO
) {
    override fun toString() = name
}

data class ScaleSettings(val profiles: List<ScaleProfile>, val activeId: String) {
    val active get() = profiles.first { it.id == activeId }

    fun save() = LocalSettings.write(file, this)

    companion object {
        private val file = LocalSettings.file("scales.json")

        fun load(): ScaleSettings {
            val saved = LocalSettings.read(file)
            if (saved != null) return Gson().fromJson(saved, ScaleSettings::class.java)
            val profile = ScaleProfile()
            return ScaleSettings(listOf(profile), profile.id)
        }
    }
}
