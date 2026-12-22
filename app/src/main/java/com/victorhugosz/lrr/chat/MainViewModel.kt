package com.victorhugosz.lrr.chat

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.victorhugosz.lrr.LrrApplication
import com.victorhugosz.lrr.data.AppData
import com.victorhugosz.lrr.data.AppSettings
import com.victorhugosz.lrr.data.ChatAttachment
import com.victorhugosz.lrr.data.ChatMessage
import com.victorhugosz.lrr.data.ChatRecord
import com.victorhugosz.lrr.data.ModelRecord
import com.victorhugosz.lrr.engine.EngineState
import com.victorhugosz.lrr.models.ImportProgress
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ImportState(
    val active: Boolean = false,
    val progress: ImportProgress? = null,
    val message: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as LrrApplication).container
    val storeState = container.store.state
    val engineState = container.engineManager.state
    private val mutableCurrentChatId = MutableStateFlow<String?>(null)
    val currentChatId: StateFlow<String?> = mutableCurrentChatId.asStateFlow()
    private val mutableImportState = MutableStateFlow(ImportState())
    val importState: StateFlow<ImportState> = mutableImportState.asStateFlow()
    private val mutableStreamText = MutableStateFlow("")
    val streamText: StateFlow<String> = mutableStreamText.asStateFlow()
    private val mutablePendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<ChatAttachment>> = mutablePendingAttachments.asStateFlow()
    private val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError.asStateFlow()
    private var importJob: Job? = null
    private var generationJob: Job? = null
    private var generatingChatId: String? = null
    private var assistantId: String? = null
    private var hasAutoLoadedModel = false

    init {
        viewModelScope.launch {
            storeState.collect { state ->
                if (state.loaded && mutableCurrentChatId.value == null) {
                    mutableCurrentChatId.value = state.data.chats.firstOrNull()?.id
                }
                if (
                    state.loaded &&
                    !hasAutoLoadedModel &&
                    state.error == null &&
                    engineState.value.status == EngineState.Status.EMPTY
                ) {
                    val selectedId = state.data.settings.selectedModelId
                        ?: state.data.settings.defaultModelId
                    val selected = state.data.models.firstOrNull { it.id == selectedId }
                    if (selected != null) {
                        hasAutoLoadedModel = true
                        val model = selected
                        val backend = state.data.settings.backend
                        viewModelScope.launch {
                            try {
                                container.engineManager.load(model, backend)
                                container.store.update { current ->
                                    current.copy(models = current.models.map {
                                        if (it.id == model.id) it.copy(
                                            runtimeCompatible = true,
                                            lastBackend = engineState.value.backend,
                                            supportedBackends = engineState.value.modelBackends,
                                        ) else it
                                    })
                                }
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                container.store.update { current ->
                                    current.copy(models = current.models.map {
                                        if (it.id == model.id) it.copy(
                                            runtimeCompatible = false,
                                            lastBackend = null,
                                        ) else it
                                    })
                                }
                                mutableError.value = error.message ?: "No se pudo cargar el modelo predeterminado."
                            }
                        }
                    }
                }
            }
        }
    }

    fun newChat() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val chat = ChatRecord(
                id = UUID.randomUUID().toString(),
                title = "Nueva conversación",
                createdAt = now,
                updatedAt = now,
            )
            if (updateData { it.copy(chats = listOf(chat) + it.chats) }) {
                mutableCurrentChatId.value = chat.id
            }
        }
    }

    fun selectChat(id: String) {
        mutableCurrentChatId.value = id
    }

    fun renameChat(chat: ChatRecord, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            updateData { data ->
                data.copy(chats = data.chats.map {
                    if (it.id == chat.id) it.copy(title = trimmed, updatedAt = System.currentTimeMillis()) else it
                })
            }
        }
    }

    fun deleteChat(chat: ChatRecord) {
        viewModelScope.launch {
            if (!updateData { data -> data.copy(chats = data.chats.filterNot { it.id == chat.id }) }) return@launch
            chat.messages.flatMap(ChatMessage::attachments).forEach { attachment ->
                try {
                    container.attachmentStore.delete(attachment)
                } catch (error: Exception) {
                    mutableError.value = error.message ?: "No se pudo liberar un archivo adjunto."
                }
            }
            if (mutableCurrentChatId.value == chat.id) {
                mutableCurrentChatId.value = storeState.value.data.chats.firstOrNull()?.id
            }
        }
    }

    fun send(text: String, attachments: List<ChatAttachment> = mutablePendingAttachments.value) {
        val prompt = text.trim()
        if ((prompt.isEmpty() && attachments.isEmpty()) || generationJob?.isActive == true) return
        val current = storeState.value.data
        val model = current.models.firstOrNull { it.id == current.settings.selectedModelId }
        if (model == null) {
            mutableError.value = "Importa y selecciona un modelo antes de iniciar una conversación."
            return
        }
        generationJob = viewModelScope.launch {
            mutableError.value = null
            try {
                val chat = current.chats.firstOrNull { it.id == mutableCurrentChatId.value }
                    ?: createChat(prompt)
                mutableCurrentChatId.value = chat.id
                val preceding = chat.messages
                val userMessage = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = "user",
                    text = prompt,
                    attachments = attachments,
                )
                val assistantMessage = ChatMessage(UUID.randomUUID().toString(), "assistant", "")
                assistantId = assistantMessage.id
                generatingChatId = chat.id
                mutableStreamText.value = ""
                if (!updateData { data ->
                        data.copy(
                            chats = data.chats.map { saved ->
                                if (saved.id != chat.id) saved else saved.copy(
                                    title = if (saved.messages.isEmpty()) {
                                        prompt.ifBlank { "Archivos adjuntos" }.take(MAX_TITLE_LENGTH)
                                    } else saved.title,
                                    updatedAt = System.currentTimeMillis(),
                                    messages = saved.messages + userMessage + assistantMessage,
                                )
                            },
                        )
                    }
                ) return@launch
                mutablePendingAttachments.value = mutablePendingAttachments.value.filterNot { pending ->
                    attachments.any { it.id == pending.id }
                }
                container.engineManager.generate(
                    model = model,
                    chatId = chat.id,
                    precedingMessages = preceding,
                    prompt = prompt,
                    attachments = attachments,
                    settings = current.settings,
                    onChunk = { chunk -> mutableStreamText.value += chunk },
                )
                updateData { data ->
                    data.copy(models = data.models.map {
                        if (it.id == model.id) it.copy(
                            runtimeCompatible = true,
                            lastBackend = engineState.value.backend,
                            supportedBackends = engineState.value.modelBackends,
                        ) else it
                    })
                }
                persistStream()
            } catch (error: CancellationException) {
                withContext(NonCancellable) { persistStream() }
                throw error
            } catch (error: Exception) {
                persistStream()
                mutableError.value = error.message ?: "El modelo no pudo completar la respuesta."
            } finally {
                generatingChatId = null
                assistantId = null
                mutableStreamText.value = ""
            }
        }
    }

    fun retryLast() {
        val chat = storeState.value.data.chats.firstOrNull { it.id == mutableCurrentChatId.value } ?: return
        val lastUserIndex = chat.messages.indexOfLast { it.role == "user" }
        if (lastUserIndex < 0 || generationJob?.isActive == true) return
        val lastUser = chat.messages[lastUserIndex]
        val prompt = lastUser.text
        viewModelScope.launch {
            val updated = updateData { data ->
                data.copy(chats = data.chats.map { item ->
                    if (item.id != chat.id) item else item.copy(messages = item.messages.take(lastUserIndex))
                })
            }
            if (updated) send(prompt, lastUser.attachments)
        }
    }

    fun addAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            uris.forEach { uri ->
                try {
                    val result = container.attachmentStore.importAttachment(uri)
                    val attachment = result.attachment
                    if (attachment != null) {
                        mutablePendingAttachments.value = mutablePendingAttachments.value + attachment
                    } else if (result.error != null) {
                        mutableError.value = result.error
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    mutableError.value = error.message ?: "No se pudo adjuntar el archivo."
                }
            }
        }
    }

    fun removePendingAttachment(id: String) {
        val attachment = mutablePendingAttachments.value.firstOrNull { it.id == id } ?: return
        try {
            container.attachmentStore.delete(attachment)
            mutablePendingAttachments.value = mutablePendingAttachments.value.filterNot { it.id == id }
        } catch (error: Exception) {
            mutableError.value = error.message ?: "No se pudo quitar el archivo adjunto."
        }
    }

    fun stopGeneration() {
        container.engineManager.cancelGeneration()
    }

    fun importModel(uri: Uri) {
        if (importJob?.isActive == true) return
        importJob = viewModelScope.launch {
            mutableImportState.value = ImportState(active = true)
            try {
                val existing = storeState.value.data.models
                val record = container.modelImporter.importModel(uri, existing) { progress ->
                    mutableImportState.value = ImportState(active = true, progress = progress)
                }
                container.store.update { data ->
                    val alreadyImported = data.models.any { it.id == record.id }
                    data.copy(
                        models = if (alreadyImported) data.models else data.models + record,
                        settings = if (data.settings.selectedModelId == null) {
                            data.settings.copy(selectedModelId = record.id, defaultModelId = record.id)
                        } else data.settings,
                    )
                }
                mutableImportState.value = ImportState(message = "Modelo importado: ${record.displayName}")
            } catch (error: CancellationException) {
                mutableImportState.value = ImportState(message = "Importación cancelada.")
                throw error
            } catch (error: Exception) {
                mutableImportState.value = ImportState(message = error.message ?: "No se pudo importar el modelo.")
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    fun selectModel(model: ModelRecord, makeDefault: Boolean = false) {
        viewModelScope.launch {
            try {
                container.engineManager.unload()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableError.value = error.message ?: "No se pudo liberar el modelo actual."
                return@launch
            }
            updateData { data ->
                data.copy(
                    settings = data.settings.copy(
                        selectedModelId = model.id,
                        defaultModelId = if (makeDefault) model.id else data.settings.defaultModelId,
                    ),
                )
            }
        }
    }

    fun removeModel(model: ModelRecord) {
        viewModelScope.launch {
            try {
                if (engineState.value.modelId == model.id) container.engineManager.unload()
                container.modelImporter.delete(model)
                container.store.update { data ->
                    val models = data.models.filterNot { it.id == model.id }
                    val fallback = data.settings.defaultModelId
                        ?.takeIf { id -> models.any { it.id == id } }
                        ?: models.firstOrNull()?.id
                    val selected = data.settings.selectedModelId
                        ?.takeIf { id -> models.any { it.id == id } }
                        ?: fallback
                    data.copy(
                        models = models,
                        settings = data.settings.copy(
                            selectedModelId = selected,
                            defaultModelId = fallback,
                        ),
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableError.value = error.message ?: "No se pudo eliminar el modelo."
            }
        }
    }

    fun updateSettings(settings: AppSettings) {
        viewModelScope.launch {
            if (settings.topK <= 0 || settings.topP !in 0f..1f ||
                !settings.temperature.isFinite() || settings.temperature < 0f ||
                settings.maxOutputTokens <= 0
            ) {
                mutableError.value = "Revisa los parámetros de generación: Top-K y tokens deben ser positivos, Top-P entre 0 y 1 y temperatura no negativa."
                return@launch
            }
            updateData { it.copy(settings = settings) }
        }
    }

    fun isModelAvailable(model: ModelRecord): Boolean =
        container.modelImporter.fileFor(model).let { it.isFile && it.canRead() }

    fun loadSelectedModel() {
        if (engineState.value.status == EngineState.Status.LOADING) return
        val data = storeState.value.data
        val model = data.models.firstOrNull { it.id == data.settings.selectedModelId } ?: return
        if (engineState.value.status == EngineState.Status.READY && engineState.value.modelId == model.id) return
        viewModelScope.launch {
            try {
                container.engineManager.load(model, data.settings.backend)
                container.store.update { current ->
                    current.copy(models = current.models.map {
                        if (it.id == model.id) it.copy(
                            runtimeCompatible = true,
                            lastBackend = engineState.value.backend,
                            supportedBackends = engineState.value.modelBackends,
                        )
                        else it
                    })
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                updateData { current ->
                    current.copy(models = current.models.map {
                        if (it.id == model.id) it.copy(runtimeCompatible = false, lastBackend = null)
                        else it
                    })
                }
                mutableError.value = error.message ?: "No se pudo cargar el modelo."
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            try {
                container.engineManager.unload()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableError.value = error.message ?: "No se pudo liberar el modelo."
            }
        }
    }

    fun clearError() {
        mutableError.value = null
    }

    private suspend fun createChat(prompt: String): ChatRecord {
        val now = System.currentTimeMillis()
        val chat = ChatRecord(
            id = UUID.randomUUID().toString(),
            title = prompt.ifBlank { "Archivos adjuntos" }.take(MAX_TITLE_LENGTH),
            createdAt = now,
            updatedAt = now,
        )
        if (!updateData { it.copy(chats = listOf(chat) + it.chats) }) {
            throw IOException("No se pudo guardar la nueva conversación.")
        }
        return chat
    }

    private suspend fun persistStream() {
        val chatId = generatingChatId ?: return
        val messageId = assistantId ?: return
        val response = mutableStreamText.value
        updateData { data ->
                data.copy(chats = data.chats.map { chat ->
                    if (chat.id != chatId) chat else chat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = chat.messages.map { message ->
                            if (message.id == messageId) message.copy(text = response) else message
                        },
                    )
                })
        }
    }

    private suspend fun updateData(transform: (AppData) -> AppData): Boolean =
        try {
            container.store.update(transform)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            mutableError.value = error.message ?: "No se pudieron guardar los cambios locales."
            false
        }

    private companion object {
        const val MAX_TITLE_LENGTH = 48
    }
}
