package com.pet001kambala.controller

import com.fazecast.jSerialComm.SerialPort
import com.pet001kambala.model.DBConfig
import com.pet001kambala.repo.DBConfigRepo
import com.pet001kambala.repo.ScaleProfile
import com.pet001kambala.repo.ScaleProtocol
import com.pet001kambala.repo.ScaleSettings
import com.pet001kambala.utils.WeighingScaleReader
import com.pet001kambala.utils.jdbcUrl
import javafx.application.Platform
import javafx.beans.property.SimpleStringProperty
import javafx.event.ActionEvent
import javafx.geometry.Insets
import javafx.scene.Node
import javafx.scene.control.*
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.VBox
import javafx.stage.Screen
import javafx.stage.Window
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File
import java.sql.DriverManager

internal class ConnectionSettingsDialog(owner: Window) : Dialog<Unit>() {
    private var testReader: WeighingScaleReader? = null

    init {
        initOwner(owner)
        title = "NamOps Fish Logger - Settings"
        val openLogs = ButtonType("Open Logs", ButtonBar.ButtonData.LEFT)
        dialogPane.buttonTypes.addAll(openLogs, ButtonType.CLOSE)
        dialogPane.lookupButton(openLogs).addEventFilter(ActionEvent.ACTION) { event ->
            event.consume()
            val logs = File(System.getProperty("user.dir"), "logs")
            try {
                java.nio.file.Files.createDirectories(logs.toPath())
                Desktop.getDesktop().open(logs)
            } catch (error: Exception) {
                AbstractView.Error.showError("Could not open logs", logs.absolutePath)
            }
        }
        dialogPane.content = TabPane(
            Tab("Database", settingsPane { databasePane() }),
            Tab("Scale", settingsPane { scalePane() })
        ).apply {
            tabClosingPolicy = TabPane.TabClosingPolicy.UNAVAILABLE
            prefWidth = 570.0
            prefHeight = 350.0
        }
        setOnHidden { stopScaleTest() }
    }

    private fun settingsPane(build: () -> Node): Node = try {
        build()
    } catch (error: Exception) {
        Label("Could not load settings: ${error.message}").apply {
            padding = Insets(16.0)
            isWrapText = true
        }
    }

    private fun databasePane(): Node {
        val repo = DBConfigRepo()
        val existing = repo.getActiveConfig()
        val host = TextField(existing?.hostProperty?.get().orEmpty())
        val database = TextField(existing?.dbNameProperty?.get().orEmpty())
        val username = TextField(existing?.usernameProperty?.get().orEmpty())
        val password = PasswordField().apply { text = existing?.passwordProperty?.get().orEmpty() }
        val status = Label().apply { isWrapText = true }
        val test = Button("Test Connection")
        val save = Button("Save Database")

        fun connection() = DBConfig().apply {
            require(host.text.isNotBlank() && database.text.isNotBlank() && username.text.isNotBlank()) {
                "Enter the host, database name, and username."
            }
            hostProperty.set(host.text.trim())
            dbNameProperty.set(database.text.trim())
            usernameProperty.set(username.text.trim())
            passwordProperty.set(password.text)
            idProperty.set(existing?.idProperty?.get())
            isActiveProperty.set("Y")
        }

        test.setOnAction {
            reportErrors(status) {
                val config = connection()
                status.text = "Connecting..."
                test.isDisable = true
                GlobalScope.launch(Dispatchers.IO) {
                    val message = try {
                        DriverManager.getConnection(
                            config.jdbcUrl() + "&connectTimeout=5000&socketTimeout=5000",
                            config.usernameProperty.get(), config.passwordProperty.get()
                        ).use { "Connection successful." }
                    } catch (error: Exception) {
                        "Connection failed: ${error.message}"
                    }
                    Platform.runLater {
                        status.text = message
                        test.isDisable = false
                    }
                }
            }
        }
        save.setOnAction {
            reportErrors(status) {
                repo.saveConnection(connection())
                status.text = "Saved. Restart the app to use this database connection."
            }
        }

        return pane(form("Host" to host, "Database name" to database, "Username" to username, "Password" to password),
            HBox(8.0, test, save), status)
    }

    private fun scalePane(): Node {
        val settings = ScaleSettings.load()
        val profiles = ComboBox<ScaleProfile>().apply {
            items.setAll(settings.profiles)
            value = settings.active
            prefWidth = 280.0
        }
        val status = Label().apply { isWrapText = true }
        val liveWeight = Label().apply { style = "-fx-font-size: 30px; -fx-font-weight: bold;" }
        val test = Button("Test Scale")

        profiles.valueProperty().addListener { _, _, _ ->
            stopScaleTest()
            liveWeight.text = ""
            status.text = ""
            test.text = "Test Scale"
        }
        val add = Button("Add").apply {
            setOnAction {
                editProfile(ScaleProfile(name = "")).ifPresent {
                    profiles.items.add(it)
                    profiles.value = it
                }
            }
        }
        val edit = Button("Edit").apply {
            setOnAction {
                val current = profiles.value
                editProfile(current).ifPresent {
                    profiles.items[profiles.items.indexOf(current)] = it
                    profiles.value = it
                }
            }
        }
        val delete = Button("Delete").apply {
            disableProperty().bind(javafx.beans.binding.Bindings.size(profiles.items).lessThanOrEqualTo(1))
            setOnAction {
                val current = profiles.value
                val confirmation = Alert(Alert.AlertType.CONFIRMATION, "Delete scale profile \"${current.name}\"?",
                    ButtonType.OK, ButtonType.CANCEL)
                confirmation.initOwner(dialogPane.scene.window)
                if (confirmation.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
                    profiles.items.remove(current)
                    profiles.selectionModel.selectFirst()
                }
            }
        }
        test.setOnAction {
            if (testReader != null) {
                stopScaleTest()
                test.text = "Test Scale"
                status.text = "Scale test stopped."
            } else {
                reportErrors(status) {
                    val profile = profiles.value
                    liveWeight.text = ""
                    val weight = SimpleStringProperty()
                    weight.addListener { _, _, reading ->
                        liveWeight.text = "$reading kg"
                        status.text = "Receiving readings on ${profile.port}."
                    }
                    val reader = WeighingScaleReader(weight, profile) {
                        stopScaleTest()
                        test.text = "Test Scale"
                        status.text = "Unable to read from ${profile.port}."
                    }
                    if (reader.read()) {
                        testReader = reader
                        test.text = "Stop Test"
                        status.text = "Waiting for a reading on ${profile.port}..."
                    } else {
                        status.text = "Could not open ${profile.port}. Check the cable and close other serial apps."
                    }
                }
            }
        }
        val save = Button("Save and Activate").apply {
            setOnAction {
                reportErrors(status) {
                    ScaleSettings(profiles.items.toList(), profiles.value.id).save()
                    close()
                }
            }
        }
        return pane(form("Scale profile" to profiles), HBox(8.0, add, edit, delete),
            HBox(8.0, test, save), status, liveWeight)
    }

    private fun editProfile(profile: ScaleProfile): java.util.Optional<ScaleProfile> {
        val editor = Dialog<ScaleProfile>()
        editor.initOwner(dialogPane.scene.window)
        editor.title = if (profile.name.isEmpty()) "Add Scale Profile" else "Edit Scale Profile"
        val apply = ButtonType("Apply", ButtonBar.ButtonData.OK_DONE)
        editor.dialogPane.buttonTypes.addAll(apply, ButtonType.CANCEL)

        val name = TextField(profile.name)
        val port = ComboBox<String>().apply {
            isEditable = true
            value = profile.port
        }
        fun refreshPorts() {
            val selected = port.editor.text.ifBlank { port.value.orEmpty() }
            port.items.setAll(SerialPort.getCommPorts().map { it.systemPortName }.sorted())
            port.value = selected
            port.editor.text = selected
        }
        refreshPorts()
        val refresh = Button("Refresh").apply { setOnAction { refreshPorts() } }
        val protocol = ComboBox<ScaleProtocol>().apply {
            items.setAll(ScaleProtocol.values().toList())
            value = profile.protocol
        }
        val baud = TextField(profile.baud.toString())
        val bits = choice(mapOf(7 to "7", 8 to "8"), profile.dataBits)
        val stop = choice(mapOf(1 to "1", 2 to "1.5", 3 to "2"), profile.stopBits)
        val parity = choice(mapOf(0 to "None", 1 to "Odd", 2 to "Even"), profile.parity)
        val flow = choice(mapOf(
            SerialPort.FLOW_CONTROL_DISABLED to "None",
            (SerialPort.FLOW_CONTROL_RTS_ENABLED or SerialPort.FLOW_CONTROL_CTS_ENABLED) to "RTS/CTS",
            (SerialPort.FLOW_CONTROL_XONXOFF_IN_ENABLED or SerialPort.FLOW_CONTROL_XONXOFF_OUT_ENABLED) to "XON/XOFF"
        ), profile.flowControl)
        val advanced = TitledPane("Advanced serial settings", form(
            "Baud rate" to baud, "Data bits" to bits, "Stop bits" to stop, "Parity" to parity, "Flow control" to flow
        )).apply { isExpanded = false }
        val status = Label()
        val fields = pane(form("Profile name" to name, "Serial port" to HBox(8.0, port, refresh),
            "Protocol" to protocol), advanced, status)
        val owner = dialogPane.scene.window
        val screen = Screen.getScreensForRectangle(owner.x, owner.y, owner.width, owner.height)
            .firstOrNull() ?: Screen.getPrimary()
        editor.dialogPane.content = ScrollPane(fields).apply {
            isFitToWidth = true
            prefViewportHeight = minOf(410.0, screen.visualBounds.height * 0.65)
            hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        }
        editor.isResizable = true

        fun updated() = profile.copy(name = name.text.trim(), port = port.editor.text.trim(), baud = baud.text.toInt(),
            dataBits = bits.value.key, stopBits = stop.value.key, parity = parity.value.key,
            flowControl = flow.value.key, protocol = protocol.value)

        editor.dialogPane.lookupButton(apply).addEventFilter(ActionEvent.ACTION) { event ->
            if (name.text.isBlank() || port.editor.text.isBlank() || (baud.text.toIntOrNull() ?: 0) <= 0) {
                status.text = "Enter a profile name, serial port, and positive baud rate."
                event.consume()
            }
        }
        editor.setResultConverter { if (it == apply) updated() else null }
        return editor.showAndWait()
    }

    private fun stopScaleTest() {
        testReader?.stopRead()
        testReader = null
    }

    private fun reportErrors(status: Label, action: () -> Unit) {
        try {
            action()
        } catch (error: Exception) {
            status.text = error.message ?: "Unable to complete the operation."
        }
    }

    private fun choice(labels: Map<Int, String>, selected: Int) = ComboBox<Map.Entry<Int, String>>().apply {
        items.setAll(labels.entries)
        converter = object : javafx.util.StringConverter<Map.Entry<Int, String>>() {
            override fun toString(entry: Map.Entry<Int, String>?) = entry?.value.orEmpty()
            override fun fromString(label: String) = labels.entries.first { it.value == label }
        }
        value = labels.entries.first { it.key == selected }
    }

    private fun pane(vararg nodes: Node) = VBox(12.0, *nodes).apply { padding = Insets(16.0) }

    private fun form(vararg rows: Pair<String, Node>) = GridPane().apply {
        hgap = 14.0
        vgap = 10.0
        rows.forEachIndexed { index, (caption, field) ->
            addRow(index, Label(caption).apply { labelFor = field }, field)
        }
    }
}
