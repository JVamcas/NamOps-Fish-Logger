package com.pet001kambala.controller

import com.pet001kambala.keypad.KeyboardController
import com.pet001kambala.model.*
import com.pet001kambala.repo.BinTransactionRepo
import com.pet001kambala.repo.DriverRepo
import com.pet001kambala.repo.FactoryRepo
import com.pet001kambala.repo.FishRepo
import com.pet001kambala.repo.ScaleSettings
import com.pet001kambala.utils.DateUtil.Companion.localDateToday
import com.pet001kambala.utils.ParseUtil.Companion.copy
import com.pet001kambala.utils.ParseUtil.Companion.isValidBinWeight
import com.pet001kambala.utils.ParseUtil.Companion.isValidIdCode
import com.pet001kambala.utils.ParseUtil.Companion.isValidWayBill
import com.pet001kambala.utils.ParseUtil.Companion.strip
import com.pet001kambala.utils.Results
import com.pet001kambala.utils.WeighingScaleReader
import com.sun.net.httpserver.Authenticator
import javafx.application.Platform
import javafx.animation.PauseTransition
import javafx.beans.property.SimpleStringProperty
import javafx.beans.property.StringProperty
import javafx.collections.ObservableList
import javafx.event.EventHandler
import javafx.scene.control.Button
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.TextField
import javafx.scene.input.MouseButton
import javafx.scene.layout.BorderPane
import javafx.scene.layout.GridPane
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.util.Duration
import kotlinx.coroutines.GlobalScope
import tornadofx.*
import java.sql.Timestamp
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory

class HomeController : AbstractView("") {

    private val logger = LoggerFactory.getLogger(HomeController::class.java)

    private val idCode: TextField by fxid("iDcode")
    private val pit_1: Button by fxid("pit_1")
    private val pit_2: Button by fxid("pit_2")
    private val pit_3: Button by fxid("pit_3")
    private val pit_4: Button by fxid("pit_4")
    private val factory: ComboBox<Factory> by fxid("factoryName")
    private val waybillNo: TextField by fxid("waybillNo")
    private val noOfBins: TextField by fxid("noOfBins")
    private val fishType: ComboBox<Fish> by fxid("fishType")
    private val binWeight: TextField by fxid("binWeight")
    private val pendingBins: Label by fxid("pendingBins")
    private val historyBtn: Button by fxid("historyBtn")
    private val autoWeight: Button by fxid("autoWeight")
    private val manualWeight: Button by fxid("manualWeight")
    private val clearPanelBtn: Button by fxid("clearPanelBtn")
    private val settingsBtn: Button by fxid("settingsBtn")

    override val root: BorderPane by fxml("/view/client/HomeView.fxml")
    private val transactionRepo = BinTransactionRepo()
    private val transModel = BinTransactionModel()
    private var binLogged = 0
    private var scaleReader: WeighingScaleReader? = null
    private val scaleTimeoutSeconds = 5L
    private var latestScaleReading: Long? = null
    private val scaleTimeout = PauseTransition(Duration.seconds(scaleTimeoutSeconds.toDouble())).apply {
        setOnFinished { clearScaleReading("Reading expired") }
    }

    private var validDriver = false
    private var driverLookupId = 0
    private var updatingDriverText = false
    private var saveInProgress = false

    init {

        logger.info("HomeController initialized")

        binWeight.isDisable = true //prevent weight being edited in auto

        idCode.apply {

            bind(transModel.idCode)
            validator(ValidationTrigger.OnChange()) {
                if (validDriver)
                    null
                else error("No driver exist with that code.")
            }

            setOnMouseClicked {
                showKeyPad(textProperty())
            }

            textProperty().addListener { _, oldCode, newIdCode ->
                if (!updatingDriverText && oldCode.strip() != newIdCode.strip()) lookupDriver(newIdCode.strip())
            }
        }

        clearPanelBtn.apply {
            setOnAction {
                logger.info("Clear panel triggered by user")
                resetPanel()
            }
        }


        factory.apply {
            bind(transModel.factory)
            GlobalScope.launch {
                val results = FactoryRepo().loadAll()
                Platform.runLater {
                    if (results is Results.Success<*>) {
                        val factoryList = results.data as ObservableList<Factory>
                        items = factoryList
                        factory.value = factoryList.firstOrNull()
                        logger.info("Loaded {} factories", factoryList.size)
                    }
                }
            }
            required(ValidationTrigger.OnChange(), "Select source factory for these fish.")
        }

        waybillNo.apply {
            bind(transModel.wayBillNo)
            validator(ValidationTrigger.OnChange()) {
                val waybill = waybillNo.text
                if (waybill.isValidWayBill())
                    null
                else error("Waybill number should be 5 or 6 characters long.")
            }
            setOnMouseClicked {
                showKeyPad(textProperty())
            }
        }

        noOfBins.apply {
            bind(transModel.noOfBins)
            validator(ValidationTrigger.OnChange()) {
                val totalBins = if (it.isNullOrEmpty()) 0 else it.toIntOrNull()
                    ?: return@validator error("Enter a valid number of bins.")
                when {
                    totalBins < binLogged -> {
                        Error.showError(
                            header = "Bin Number Error.",
                            msg = "Total number of bins: $totalBins cannot be less than recorded bins: $binLogged."
                        )
                        error("Total number of bins: $totalBins cannot be less than recorded bins: $binLogged.")
                    }
                    totalBins == 0 -> error("Enter a valid number of bins.")
                    else -> {
                        pendingBins.text = (totalBins - binLogged).toString()
                        if (pendingBins.text.toInt() == 0)
                            resetPanel()
                        null
                    }
                }
            }
            setOnMouseClicked {
                showKeyPad(textProperty())
            }
        }

        fishType.apply {
            bind(transModel.fish)
            GlobalScope.launch {
                val results = FishRepo().loadAll()
                Platform.runLater {
                    if (results is Results.Success<*>) {
                        val fishList = results.data as ObservableList<Fish>
                        items = fishList
                        fishType.value = fishList.firstOrNull()
                        logger.info("Loaded {} fish types", fishList.size)
                    }
                }
            }
        }

        binWeight.apply {
            bind(transModel.binWeight)
            validator(ValidationTrigger.OnChange()) {
                val text = binWeight.text
                if (text.isValidBinWeight())
                    null
                else error("Bin weight must be greater than or equal to 260KG.")
            }
            setOnMouseClicked {
                showKeyPad(textProperty())
            }
            //automatically read weight from the scale
            startScale()
        }

        autoWeight.apply {
            action {
                logger.info("Switched to auto weight mode")
                binWeight.isDisable = true //prevent weight being edited in auto
                startScale()
                style = "-fx-background-color: #47a947;"
                manualWeight.style = "-fx-background-color: #ef2f2f;"
            }
        }
        manualWeight.apply {
            action {
                logger.info("Switched to manual weight mode")
                stopScale()
                if (binWeight.isDisable) clearScaleReading("Bin weight")
                binWeight.isDisable = false
                style = "-fx-background-color: #47a947;"
                autoWeight.style = "-fx-background-color: #ef2f2f;"
            }
        }

        settingsBtn.setOnAction {
            val owner = root.scene?.window ?: return@setOnAction
            val autoMode = binWeight.isDisable
            stopScale()
            if (autoMode) clearScaleReading("Waiting for scale")
            try {
                ConnectionSettingsDialog(owner).showAndWait()
            } finally {
                if (autoMode && owner.isShowing) startScale()
            }
        }

        pit_1.apply {
            enableWhen { transModel.valid }
            onMouseClicked = EventHandler { event ->
                if (event?.button == MouseButton.PRIMARY) {
                    if (event.clickCount == 2) {
                        logger.info("Saving transaction to pit 1")
                        saveTransaction("1")
                    }
                }
            }
        }
        pit_2.apply {
            enableWhen { transModel.valid }
            onMouseClicked = EventHandler { event ->
                if (event?.button == MouseButton.PRIMARY) {
                    if (event.clickCount == 2) {
                        logger.info("Saving transaction to pit 2")
                        saveTransaction("2")
                    }
                }
            }
        }
        pit_3.apply {
            enableWhen { transModel.valid }
            onMouseClicked = EventHandler { event ->
                if (event?.button == MouseButton.PRIMARY) {
                    if (event.clickCount == 2) {
                        logger.info("Saving transaction to pit 3")
                        saveTransaction("3")
                    }
                }
            }
        }
        pit_4.apply {
            enableWhen { transModel.valid }
            onMouseClicked = EventHandler { event ->
                if (event?.button == MouseButton.PRIMARY) {
                    if (event.clickCount == 2) {
                        logger.info("Saving transaction to pit 4")
                        saveTransaction("4")
                    }
                }
            }
        }

        historyBtn.apply {
            action {
                val model = TextModel(SimpleStringProperty())
                setInScope(model, scope)
                find(CurrentTransactionTableController::class, scope).openModal(owner = currentWindow ,modality = Modality.WINDOW_MODAL)
            }
        }
    }

    private fun lookupDriver(code: String) {
        val lookup = ++driverLookupId
        validDriver = false
        transModel.driver.value = null
        if (!code.isValidIdCode()) return

        GlobalScope.launch {
            val result = DriverRepo().findDriver(code)
            Platform.runLater {
                if (lookup != driverLookupId || idCode.text.strip() != code) return@runLater
                val driver = ((result as? Results.Success<*>)?.data as? List<*>)?.firstOrNull() as? Driver
                validDriver = driver != null
                transModel.driver.value = driver

                // Update the display and revalidate without starting another lookup.
                updatingDriverText = true
                try {
                    idCode.text = driver?.toString() ?: if (idCode.text == code) "$code " else code
                    idCode.positionCaret(idCode.text.length)
                } finally {
                    updatingDriverText = false
                }
                if (driver != null) {
                    closeKeyPad()
                    logger.info("Driver found and set: {}", driver)
                } else {
                    parseResults(result)
                }
            }
        }
    }

    private fun saveTransaction(pitNo: String) {
        if (saveInProgress || !validDriver) return
        if (binWeight.isDisable && !hasFreshScaleReading()) {
            clearScaleReading("No live reading")
            return
        }
        val totalBins = noOfBins.text.toIntOrNull() ?: return
        val binNumber = (binLogged + 1).toString()
        if (!transModel.commit()) return
        val weight = transModel.item.binWeightProperty.get()
        val trans = transModel.item.copy().apply {
            binWeightProperty.set(weight)
            pitNoProperty.set(pitNo)
            dateProperty.set(Timestamp.valueOf(localDateToday()))
            binNoProperty.set(binNumber)
        }
        val waybill = trans.waybillNoProperty.get()

        saveInProgress = true
        root.isDisable = true
        logger.info("Attempting to save bin transaction: waybill={}, binNo={}, pit={}", waybill, binNumber, pitNo)

        GlobalScope.launch {
            val result = try {
                val existing = transactionRepo.findBinTransaction(waybill, binNumber)
                when {
                    existing !is Results.Success<*> -> existing
                    (existing.data as? List<*>)?.isEmpty() == true -> transactionRepo.addNewModel(trans)
                    else -> null
                }
            } catch (error: Exception) {
                logger.error("Could not save waybill={}, bin={}", waybill, binNumber, error)
                Results.Error(error)
            }

            Platform.runLater {
                try {
                    when (result) {
                        is Results.Success<*> -> {
                            binLogged++
                            val remaining = totalBins - binLogged
                            pendingBins.text = remaining.toString()
                            if (remaining == 0) resetPanel() else transModel.toNextBin()
                            logger.info("Successfully saved transaction for waybill={}, bin={}", waybill, binNumber)
                        }
                        null -> Error.showError(
                            header = "Duplicate bin entry error!",
                            msg = "Bin #$binNumber on waybill #$waybill is already on the database."
                        )
                        else -> parseResults(result)
                    }
                } finally {
                    saveInProgress = false
                    root.isDisable = false
                }
            }
        }
    }


    private fun resetPanel() {
        driverLookupId++
        validDriver = false
        pendingBins.text = "0"
        binLogged = 0
        transModel.reset(factory.items.firstOrNull(), fishType.items.firstOrNull())
        idCode.clear()
        noOfBins.clear()
        logger.info("Panel reset to defaults")
    }


    internal fun stopScale() {
        scaleTimeout.stop()
        val reader = scaleReader
        scaleReader = null
        reader?.stopRead()
    }

    private fun startScale() {
        stopScale()
        clearScaleReading("Waiting for scale")
        try {
            lateinit var reader: WeighingScaleReader
            reader = WeighingScaleReader(transModel.binWeight, ScaleSettings.load().active, onReading = { receivedAt ->
                latestScaleReading = receivedAt
                scaleTimeout.playFromStart()
            }, onError = {
                if (scaleReader === reader) {
                    clearScaleReading("Scale unavailable")
                    Error.showError("Scale Error", "Unable to read from scale.")
                }
            })
            scaleReader = if (reader.read()) reader else null
            if (scaleReader == null) clearScaleReading("Scale unavailable")
        } catch (error: Exception) {
            clearScaleReading("Scale unavailable")
            logger.warn("Unable to start scale reader", error)
        }
    }

    private fun clearScaleReading(prompt: String) {
        scaleTimeout.stop()
        latestScaleReading = null
        transModel.binWeight.set("")
        binWeight.promptText = prompt
    }

    private fun hasFreshScaleReading() = latestScaleReading?.let {
        System.nanoTime() - it < java.util.concurrent.TimeUnit.SECONDS.toNanos(scaleTimeoutSeconds)
    } ?: false

    override fun onDock() {
        super.onDock()
        workspace.header.hide()
    }
}
