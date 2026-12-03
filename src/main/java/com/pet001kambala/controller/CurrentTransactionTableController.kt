package com.pet001kambala.controller

import com.pet001kambala.model.BinTransaction
import com.pet001kambala.repo.BinTransactionRepo
import com.pet001kambala.utils.Results
import de.jensd.fx.glyphs.fontawesome.FontAwesomeIcon
import de.jensd.fx.glyphs.fontawesome.FontAwesomeIconView
import javafx.application.Platform
import javafx.beans.property.SimpleStringProperty
import javafx.scene.control.Label
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.TableView
import javafx.scene.layout.Priority
import javafx.stage.Modality
import javafx.stage.StageStyle
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import tornadofx.*
import org.slf4j.LoggerFactory

class CurrentTransactionTableController : AbstractView("") {

    private val logger = LoggerFactory.getLogger(CurrentTransactionTableController::class.java)

    private val repo = BinTransactionRepo()
    private val modelList = SortedFilteredList<BinTransaction>()
    private lateinit var progress: ProgressIndicator
    private val emptyState = Label()
    private val waybillProp = SimpleStringProperty()
    private var requestId = 0
    override val root = vbox {
        scrollpane {
            tableview<BinTransaction> {
                prefHeight = 200.0
                prefWidth = 650.0
                minHeight = prefHeight
                minWidth = prefWidth

                items = modelList
                smartResize()

                column("Date", BinTransaction::dateProperty).apply {
                    style = "-fx-alignment: CENTER;"
                    contentWidth(padding = 1.0, useAsMin = true)
                }
                column("Waybill", BinTransaction::waybillNoProperty).apply {
                    style = "-fx-alignment: CENTER;"
                    contentWidth(padding = 1.0, useAsMin = true)
                }
                column("Fish", BinTransaction::fish).apply {
                    style = "-fx-alignment: CENTER;"
                    contentWidth(padding = 1.0, useAsMin = true)
                }
                column("Bin", BinTransaction::binNoProperty).apply {
                    style = "-fx-alignment: CENTER;"
                    contentWidth(padding = 1.0, useAsMin = true)
                }
                column("Pit", BinTransaction::pitNoProperty).apply {
                    style = "-fx-alignment: CENTER;"
                    contentWidth(padding = 2.0, useAsMin = true)
                }
                column("Bin weight (KG)", BinTransaction::binWeightProperty).apply {
                    style = "-fx-alignment: CENTER;"
                    contentWidth(padding = 1.0, useAsMin = true)
                }
                column("Factory", BinTransaction::factory).apply {
                    contentWidth(padding = 1.0, useAsMin = true)
                    remainingWidth()
                }
                placeholder = emptyState
                columnResizePolicy = TableView.CONSTRAINED_RESIZE_POLICY
                vgrow = Priority.ALWAYS
            }
        }
        hbox(10.0) {
            paddingAll = 5.0
            id = "bin-search-by-waybill"
            styleClass.add("bin-search-by-waybill")

            textfield {
                promptText = "Waybill number"
                bind(waybillProp)
                setOnMouseClicked { showKeyPad(waybillProp) }
            }
            button("Search") {
                graphic = FontAwesomeIconView(FontAwesomeIcon.SEARCH)
                isDisable = true

                waybillProp.addListener(ChangeListener { _, _, newValue ->
                    this@button.isDisable = newValue.isNullOrEmpty()
                })

                setOnAction {
                    waybillProp.get()?.trim()?.takeIf { it.isNotEmpty() }?.let(::loadBins)
                }
            }
            button("Clear") {
                graphic = FontAwesomeIconView(FontAwesomeIcon.CLOSE)
                setOnAction {
                    waybillProp.set(null)
                    loadBins()
                }
            }
            progress = progressindicator {
                id = "search-bin-indicator"
                styleClass.add("search-bin-indicator")
                hide()
            }
        }
    }

    private fun loadBins(waybill: String? = null) {
        val request = ++requestId
        emptyState.text = "Loading bins..."
        modelList.items.clear()
        progress.show()
        GlobalScope.launch {
            val results = if (waybill == null) repo.loadTodaysBins() else repo.loadCurrentTransactionBins(waybill)
            Platform.runLater {
                if (request != requestId) return@runLater
                progress.hide()
                if (results is Results.Success<*>) {
                    val bins = (results.data as? Collection<*>)?.filterIsInstance<BinTransaction>().orEmpty()
                    emptyState.text = if (waybill == null) "No bins recorded today." else "No bins found for that waybill."
                    modelList.items.setAll(bins)
                } else {
                    emptyState.text = "Could not load bins."
                }
            }
        }
    }

    override fun onDock() {
        super.onDock()
        title = "Search bins"
        modalStage?.scene?.stylesheets?.add("style/clientStyle.css")
        waybillProp.set(null)
        loadBins()
    }

    override fun onBeforeShow() {
        super.onBeforeShow()
        currentStage?.isResizable = false
        currentStage?.initStyle(StageStyle.UTILITY)
        currentStage?.isAlwaysOnTop = true
        currentStage?.initModality(Modality.WINDOW_MODAL)
        logger.debug("CurrentTransactionTableController about to show")
    }
}
