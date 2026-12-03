package com.pet001kambala.repo

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pet001kambala.model.DBConfig
import javafx.collections.FXCollections
import javafx.collections.ObservableList

class DBConfigRepo : AbstractRepo<DBConfig>() {
    private val file = LocalSettings.file("database.json")

    fun loadConfigs(): ObservableList<DBConfig> {
        val json = LocalSettings.read(file, "seanam_fe_config.ctx").orEmpty()
        if (json.isBlank()) return FXCollections.observableArrayList()

        val type = object : TypeToken<List<Map<String, String>>>() {}.type
        val rows = Gson().fromJson<List<Map<String, String>>>(json, type).orEmpty()
        return FXCollections.observableArrayList(rows.map {
            DBConfig().apply {
                hostProperty.set(it["host"])
                usernameProperty.set(it["username"])
                dbNameProperty.set(it["dbName"])
                passwordProperty.set(it["password"])
                isActiveProperty.set(it["isActive"])
                idProperty.set(it["id"])
            }
        })
    }

    fun getActiveConfig(): DBConfig? = loadConfigs().firstOrNull { it.isActiveProperty.get() == "Y" }

    fun saveConnection(config: DBConfig) {
        val configs = loadConfigs().toMutableList()
        val active = configs.indexOfFirst { it.isActiveProperty.get() == "Y" }
        if (active >= 0) configs[active] = config else configs.add(config)
        LocalSettings.write(file, configs.map {
            mapOf(
                "host" to it.hostProperty.get().orEmpty(),
                "username" to it.usernameProperty.get().orEmpty(),
                "dbName" to it.dbNameProperty.get().orEmpty(),
                "password" to it.passwordProperty.get().orEmpty(),
                "id" to it.idProperty.get().orEmpty(),
                "isActive" to it.isActiveProperty.get().orEmpty()
            )
        })
    }
}
