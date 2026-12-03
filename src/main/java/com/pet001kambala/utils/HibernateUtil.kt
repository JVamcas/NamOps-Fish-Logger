package com.pet001kambala.utils

import com.pet001kambala.repo.DBConfigRepo
import com.pet001kambala.model.DBConfig
import org.hibernate.SessionFactory
import org.hibernate.boot.MetadataSources
import org.hibernate.boot.registry.StandardServiceRegistry
import org.hibernate.boot.registry.StandardServiceRegistryBuilder
import org.slf4j.LoggerFactory

internal fun DBConfig.jdbcUrl() =
    "jdbc:mysql://${hostProperty.get()}:3306/${dbNameProperty.get()}?useUnicode=true&characterEncoding=UTF-8&autoReconnect=true"

object SessionManager {

    private val logger = LoggerFactory.getLogger(SessionManager::class.java)

    var newInstance: SessionFactory? = null
    private var registry: StandardServiceRegistry? = null

    init {
        try {
            val config = DBConfigRepo().getActiveConfig()
            if (config == null) {
                logger.warn("No active database connection. Configure one in Settings and restart.")
            } else {
                registry = StandardServiceRegistryBuilder().configure()
                    .applySetting("hibernate.connection.url", config.jdbcUrl())
                    .applySetting("hibernate.connection.username", config.usernameProperty.get())
                    .applySetting("hibernate.connection.password", config.passwordProperty.get())
                    .build()
                newInstance = MetadataSources(registry).buildMetadata().buildSessionFactory()
                logger.info("Hibernate SessionFactory initialized successfully")
            }
        } catch (e: Exception) {
            logger.error("Error while initializing Hibernate SessionFactory", e)
            shutDown()
        }
    }


    private fun shutDown() {
        registry?.let {
            StandardServiceRegistryBuilder.destroy(it)
            logger.info("Destroyed Hibernate registry during shutdown")
        }
    }
}
