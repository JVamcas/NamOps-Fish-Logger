package com.pet001kambala.repo

import com.google.gson.Gson
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal object LocalSettings {
    private val appDirectory = File(System.getProperty("user.dir"))
    private val directory = File(appDirectory, "config")
    private val previousDirectory = File(
        System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "NamOps Fish Logger"
    )

    fun file(name: String) = File(directory, name)

    @Synchronized
    fun read(file: File, legacyName: String? = null): String? {
        if (file.exists()) return file.readText()
        val previousFile = File(previousDirectory, file.name)
        val source = if (previousFile.isFile) previousFile else legacyName?.let { File(appDirectory, it) }
        if (source?.isFile != true) return null
        val content = source.readBytes()
        writeBytes(file, content)
        return content.toString(Charsets.UTF_8)
    }

    @Synchronized
    fun write(file: File, value: Any) = writeBytes(file, Gson().toJson(value).toByteArray(Charsets.UTF_8))

    private fun writeBytes(file: File, content: ByteArray) {
        Files.createDirectories(directory.toPath())
        val temp = Files.createTempFile(directory.toPath(), "settings-", ".tmp")
        try {
            Files.write(temp, content)
            try {
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
