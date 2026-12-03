package com.pet001kambala.app

import com.pet001kambala.controller.HomeController
import com.pet001kambala.utils.SessionManager
import javafx.scene.image.Image
import javafx.stage.Screen
import javafx.stage.Stage
import javafx.stage.WindowEvent
import org.slf4j.LoggerFactory
import tornadofx.*

class ClientApp: App(MainWorkspace::class, Styles::class){

    private val logger = LoggerFactory.getLogger(ClientApp::class.java)
    private var home: HomeController? = null

    override fun onBeforeShow(view: UIComponent) {
        super.onBeforeShow(view)
        logger.info("Showing main workspace and docking HomeController")
        workspace.dock<HomeController>()
        home = workspace.dockedComponent as? HomeController
        val stage = view.root.scene.window as Stage
        stage.addEventHandler(WindowEvent.WINDOW_HIDDEN) { home?.stopScale() }
        val logo = javaClass.getResource("/style/images/client/seaNamLogo.png")
        stage.icons.add(Image(logo.toExternalForm(), 64.0, 64.0, true, true))
        val available = Screen.getPrimary().visualBounds
        stage.width = minOf(820.0, available.width * 0.9)
        stage.height = minOf(680.0, available.height * 0.9)
        stage.isMaximized = true
    }

    override fun stop() {
        home?.stopScale()
        super.stop()
        logger.info("Application stopping: closing session factory if available")
        try{
            SessionManager.newInstance?.close()
            logger.info("Session factory closed")
        }
        catch (e: Exception){
            logger.error("Error while closing session factory", e)
        }
    }
}
