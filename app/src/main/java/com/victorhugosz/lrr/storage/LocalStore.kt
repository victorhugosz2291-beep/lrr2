package com.victorhugosz.lrr.storage

import android.content.Context
import com.victorhugosz.lrr.data.AppData
import com.victorhugosz.lrr.data.LocalStoreState
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LocalStore(context: Context) {
    private val file = File(context.filesDir, "lrr-data.json")
    private val temporaryFile = File(context.filesDir, "lrr-data.json.tmp")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(LocalStoreState())

    val state: StateFlow<LocalStoreState> = mutableState.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) {
                mutableState.value = LocalStoreState(data = AppData(), loaded = true)
                return@withLock
            }
            try {
                val data = json.decodeFromString<AppData>(file.readText())
                mutableState.value = LocalStoreState(data = data, loaded = true)
            } catch (error: IOException) {
                mutableState.value = LocalStoreState(
                    data = AppData(),
                    loaded = true,
                    error = "No se pudo leer el historial local: ${error.message ?: "error de lectura"}",
                )
            } catch (error: SerializationException) {
                mutableState.value = LocalStoreState(
                    data = AppData(),
                    loaded = true,
                    error = "El archivo de datos local está dañado: ${error.message ?: "formato inválido"}",
                )
            }
        }
    }

    suspend fun update(transform: (AppData) -> AppData) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = mutableState.value
            check(current.loaded) { "El almacenamiento local todavía se está inicializando." }
            check(current.error == null) { current.error ?: "El almacenamiento local no está disponible." }
            val updated = transform(current.data)
            try {
                temporaryFile.writeText(json.encodeToString(updated))
                try {
                    Files.move(
                        temporaryFile.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temporaryFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                mutableState.value = LocalStoreState(data = updated, loaded = true)
            } catch (error: Exception) {
                temporaryFile.delete()
                mutableState.value = current.copy(error = "No se pudieron guardar los cambios: ${error.message}")
                throw error
            }
        }
    }
}
