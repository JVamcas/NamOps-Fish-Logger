package com.pet001kambala.utils

import com.fazecast.jSerialComm.SerialPort
import com.fazecast.jSerialComm.SerialPortDataListenerWithExceptions
import com.fazecast.jSerialComm.SerialPortEvent
import com.pet001kambala.controller.AbstractView
import com.pet001kambala.repo.ScaleProfile
import com.pet001kambala.repo.ScaleProtocol
import javafx.application.Platform
import javafx.beans.property.SimpleStringProperty
import org.slf4j.LoggerFactory

class WeighingScaleReader(
    private val property: SimpleStringProperty,
    private val profile: ScaleProfile,
    private val onReading: (Long) -> Unit = {},
    private val onError: () -> Unit = {
        AbstractView.Error.showError(header = "Scale Error.", msg = "Unable to read from scale.")
    }
) {

    private val comPort = SerialPort.getCommPort(profile.port)
    private val logger = LoggerFactory.getLogger(WeighingScaleReader::class.java)
    @Volatile private var listening = false
    private val record = Regex(
        """\d+,\s*[A-Z]{2},\s*([+-]?\d+(?:\.\d+)?)\s*,\s*(?:PT\s*)?[+-]?\d+(?:\.\d+)?\s*,\s*\d+\s*,?\s*kg"""
    )

    init {
        comPort.setComPortParameters(profile.baud, profile.dataBits, profile.stopBits, profile.parity)
        comPort.setFlowControl(profile.flowControl)
    }

    fun read(): Boolean {
        logger.info("Starting scale reader on {}", profile.port)
        comPort.addDataListener(object : SerialPortDataListenerWithExceptions {
            private val line = StringBuilder()
            private var discardLine = false

            override fun getListeningEvents() = SerialPort.LISTENING_EVENT_DATA_RECEIVED

            override fun serialEvent(event: SerialPortEvent) {
                for (character in event.receivedData.toString(Charsets.US_ASCII)) {
                    when {
                        character == '\r' || character == '\n' -> {
                            if (!discardLine && line.isNotEmpty()) publishWeight(line)
                            line.setLength(0)
                            discardLine = false
                        }
                        discardLine -> Unit
                        line.length == 128 -> discardLine = true
                        else -> line.append(character)
                    }
                }
            }

            override fun catchException(exception: Exception) {
                logger.error("Exception while reading from scale", exception)
                // Close from the FX thread because closing waits for the serial listener.
                Platform.runLater {
                    if (listening) {
                        stopRead()
                        onError()
                    }
                }
            }
        })
        listening = true
        if (!comPort.openPort()) {
            listening = false
            comPort.removeDataListener()
            logger.warn("Unable to open scale port {}", profile.port)
            return false
        }
        return true
    }

    private fun publishWeight(line: CharSequence) {
        // Dini Argeo extended strings put the net weight before tare and the final numeric field.
        val weight = when (profile.protocol) {
            ScaleProtocol.DINI_ARGEO -> record.matchEntire(line.trim())?.groupValues?.get(1)
            ScaleProtocol.LEGACY -> if (line.length == 16) line.subSequence(2, 8).trim().toString().toIntOrNull()?.toString() else null
        } ?: return
        val receivedAt = System.nanoTime()
        Platform.runLater {
            if (listening && comPort.isOpen) {
                property.set(weight)
                onReading(receivedAt)
            }
        }
        logger.debug("Received weight from scale: {}", weight)
    }

    fun stopRead() {
        listening = false
        try {
            comPort.removeDataListener()
        } catch (e: Exception) {
            logger.warn("Could not remove the listener for {}", profile.port, e)
        }
        try {
            if (comPort.closePort()) logger.info("Released scale port {}", profile.port)
            else logger.warn("The serial driver did not close {}", profile.port)
        } catch (e: Exception) {
            logger.warn("Could not close scale port {}", profile.port, e)
        }
    }
}
