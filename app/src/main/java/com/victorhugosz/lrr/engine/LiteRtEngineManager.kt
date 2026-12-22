package com.victorhugosz.lrr.engine

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.Modality
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.SamplerConfig
import com.victorhugosz.lrr.data.AppSettings
import com.victorhugosz.lrr.data.ChatAttachment
import com.victorhugosz.lrr.data.ChatMessage
import com.victorhugosz.lrr.data.ModelRecord
import com.victorhugosz.lrr.chat.ChatAttachmentStore
import com.victorhugosz.lrr.domain.ResponseMode
import com.victorhugosz.lrr.models.ModelImporter
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class EngineState(
    val status: Status = Status.EMPTY,
    val modelId: String? = null,
    val backend: String? = null,
    val detail: String? = null,
    val contextTokens: Int? = null,
    val contextLimitTokens: Int? = null,
    val modelBackends: List<String> = emptyList(),
    val supportsVision: Boolean = false,
    val supportsAudio: Boolean = false,
) {
    enum class Status { EMPTY, LOADING, READY, GENERATING, ERROR }
}

class LiteRtEngineManager(
    context: Context,
    private val importer: ModelImporter,
    private val attachmentStore: ChatAttachmentStore,
) {
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private val mutableState = MutableStateFlow(EngineState())
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var activeChatId: String? = null
    private var activeModel: ModelRecord? = null
    private var activeSettings: AppSettings? = null
    private var activeBackendPreference: String? = null
    private var backendName: String? = null
    private var contextLimitTokens: Int? = null
    private var contextMetadataError: String? = null
    private var modelBackends: List<String> = emptyList()
    private var backendDetail: String? = null
    private var supportsVision = false
    private var supportsAudio = false
    private var visionTokenBudget = 0

    val state: StateFlow<EngineState> = mutableState.asStateFlow()

    suspend fun generate(
        model: ModelRecord,
        chatId: String,
        precedingMessages: List<ChatMessage>,
        prompt: String,
        attachments: List<ChatAttachment> = emptyList(),
        settings: AppSettings,
        onChunk: (String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        require(prompt.isNotBlank() || attachments.isNotEmpty()) { "El mensaje no puede estar vacío." }
        lock.withLock {
            if (
                engine == null ||
                activeModel?.id != model.id ||
                activeBackendPreference != settings.backend
            ) {
                loadModelLocked(model, settings.backend)
            }
            try {
                if (attachments.any(ChatAttachment::isImage) && !supportsVision) {
                    throw IllegalArgumentException(
                        "El modelo cargado no declara compatibilidad con imágenes. Prueba un modelo LiteRT-LM con entrada de visión.",
                    )
                }
                val tokensInConversation = conversation?.getTokenCount() ?: 0
                val requestText = attachmentStore.expandedText(prompt, attachments)
                val imageTokenReserve = if (attachments.any(ChatAttachment::isImage)) {
                    visionTokenBudget.takeIf { it > 0 } ?: DEFAULT_IMAGE_TOKEN_RESERVE
                } else {
                    0
                }
                val contextWouldOverflow = contextLimitTokens?.let { limit ->
                    tokensInConversation + estimatedTokens(requestText) + imageTokenReserve +
                        settings.maxOutputTokens > limit
                } ?: false
                if (
                    activeChatId != chatId ||
                    conversation == null ||
                    activeSettings != settings ||
                    contextWouldOverflow
                ) {
                    conversation?.close()
                    conversation = null
                    activeChatId = null
                    val nextConversation = createConversation(
                        precedingMessages,
                        requestText,
                        settings,
                        imageTokenReserve,
                    )
                    conversation = nextConversation
                    activeChatId = chatId
                    activeSettings = settings
                }
            } catch (error: Exception) {
                mutableState.value = EngineState(
                    status = EngineState.Status.ERROR,
                    modelId = model.id,
                    backend = backendName,
                    detail = error.message ?: "No se pudo preparar la conversación local.",
                    contextLimitTokens = contextLimitTokens,
                    modelBackends = modelBackends,
                    supportsVision = supportsVision,
                    supportsAudio = supportsAudio,
                )
                throw error
            }
            mutableState.value = EngineState(
                status = EngineState.Status.GENERATING,
                modelId = model.id,
                backend = backendName,
                detail = backendDetail,
                contextTokens = conversation?.getTokenCount(),
                contextLimitTokens = contextLimitTokens,
                modelBackends = modelBackends,
                supportsVision = supportsVision,
                supportsAudio = supportsAudio,
            )
            try {
                conversation!!.sendMessageAsync(attachmentStore.contentsFor(prompt, attachments)).collect { message ->
                    val text = message.toString()
                    if (text.isNotEmpty()) onChunk(text)
                }
                mutableState.value = EngineState(
                    status = EngineState.Status.READY,
                    modelId = model.id,
                    backend = backendName,
                    detail = backendDetail,
                    contextTokens = conversation?.getTokenCount(),
                    contextLimitTokens = contextLimitTokens,
                    modelBackends = modelBackends,
                    supportsVision = supportsVision,
                    supportsAudio = supportsAudio,
                )
            } catch (error: CancellationException) {
                val contextTokens = try {
                    conversation?.getTokenCount()
                } catch (_: Exception) {
                    null
                }
                val closeError = try {
                    discardConversation()
                    null
                } catch (errorWhileClosing: Exception) {
                    errorWhileClosing
                }
                mutableState.value = EngineState(
                    status = if (closeError == null) EngineState.Status.READY else EngineState.Status.ERROR,
                    modelId = model.id,
                    backend = backendName,
                    detail = closeError?.message ?: "Generación detenida; el contexto se reconstruirá desde el historial guardado.",
                    contextTokens = contextTokens,
                    contextLimitTokens = contextLimitTokens,
                    modelBackends = modelBackends,
                    supportsVision = supportsVision,
                    supportsAudio = supportsAudio,
                )
                throw error
            } catch (error: Exception) {
                val contextTokens = try {
                    conversation?.getTokenCount()
                } catch (_: Exception) {
                    null
                }
                val closeError = try {
                    discardConversation()
                    null
                } catch (errorWhileClosing: Exception) {
                    errorWhileClosing
                }
                mutableState.value = EngineState(
                    status = EngineState.Status.ERROR,
                    modelId = model.id,
                    backend = backendName,
                    detail = listOfNotNull(
                        error.message ?: "Falló la generación del modelo.",
                        closeError?.message?.let { "No se liberó la conversación: $it" },
                    ).joinToString(" "),
                    contextTokens = contextTokens,
                    contextLimitTokens = contextLimitTokens,
                    modelBackends = modelBackends,
                    supportsVision = supportsVision,
                    supportsAudio = supportsAudio,
                )
                throw error
            }
        }
    }

    suspend fun load(model: ModelRecord, backend: String) = withContext(Dispatchers.IO) {
        lock.withLock { loadModelLocked(model, backend) }
    }

    suspend fun unload() = withContext(Dispatchers.IO) {
        lock.withLock { closeResources() }
    }

    fun cancelGeneration() {
        conversation?.cancelProcess()
    }

    private fun loadModelLocked(model: ModelRecord, requestedBackend: String) {
        closeResources()
        mutableState.value = EngineState(
            status = EngineState.Status.LOADING,
            modelId = model.id,
            detail = "Inicializando el runtime LiteRT-LM…",
        )
        val file = importer.fileFor(model)
        if (!file.isFile || !file.canRead()) {
            failLoading(model, "El archivo del modelo ya no está disponible o no se puede leer.")
        }
        val cacheDirectory = File(appContext.cacheDir, "litert")
        if (!cacheDirectory.exists() && !cacheDirectory.mkdirs()) {
            failLoading(model, "No se pudo crear el directorio de caché LiteRT-LM.")
        }
        if (!cacheDirectory.isDirectory || !cacheDirectory.canWrite()) {
            failLoading(model, "El directorio de caché LiteRT-LM no tiene permisos de escritura.")
        }

        val backends = when (requestedBackend) {
            "GPU" -> listOf(Backend.GPU())
            "CPU" -> listOf(Backend.CPU())
            else -> listOf(Backend.GPU(), Backend.CPU())
        }
        val failures = mutableListOf<String>()
        for (backend in backends) {
            val candidate = try {
                Engine(
                    EngineConfig(
                        modelPath = file.absolutePath,
                        backend = backend,
                        cacheDir = cacheDirectory.absolutePath,
                    ),
                )
            } catch (error: Exception) {
                failures += "${backend.name}: ${error.message ?: "no se pudo crear el motor"}"
                continue
            } catch (error: LinkageError) {
                failures += "${backend.name}: ${error.message ?: "no se pudo cargar la biblioteca nativa"}"
                continue
            }
            try {
                candidate.initialize()
                engine = candidate
                activeModel = model
                activeBackendPreference = requestedBackend
                backendName = backend.name
                contextLimitTokens = try {
                    ModelInfo.from(file.absolutePath).use { info ->
                        modelBackends = info.supportedBackends(Modality.TEXT).map { it.name }
                        val modalities = info.inputModalities()
                        supportsVision = modalities.vision
                        supportsAudio = modalities.audio
                        visionTokenBudget = if (modalities.vision) info.maxVisionTokenBudget().coerceAtLeast(0) else 0
                        info.maxContextTokens().takeIf { count -> count > 0 }
                    }
                } catch (metadataError: Exception) {
                    contextMetadataError = metadataError.message ?: "No se pudo leer el límite de contexto."
                    modelBackends = emptyList()
                    supportsVision = false
                    supportsAudio = false
                    visionTokenBudget = 0
                    null
                } catch (metadataError: LinkageError) {
                    contextMetadataError = metadataError.message ?: "No se pudo leer el límite de contexto."
                    modelBackends = emptyList()
                    supportsVision = false
                    supportsAudio = false
                    visionTokenBudget = 0
                    null
                }
                backendDetail = if (failures.isEmpty()) {
                    listOfNotNull(
                        "Runtime inicializado con ${backend.name}.",
                        contextMetadataError?.let { "Límite de contexto no disponible: $it" },
                    ).joinToString(" ")
                } else {
                    listOfNotNull(
                        "GPU no inició; se recuperó usando CPU. ${failures.last()}",
                        contextMetadataError?.let { "Límite de contexto no disponible: $it" },
                    ).joinToString(" ")
                }
                mutableState.value = EngineState(
                    status = EngineState.Status.READY,
                    modelId = model.id,
                    backend = backend.name,
                    detail = backendDetail,
                    contextLimitTokens = contextLimitTokens,
                    modelBackends = modelBackends,
                    supportsVision = supportsVision,
                    supportsAudio = supportsAudio,
                )
                return
            } catch (error: Exception) {
                try {
                    candidate.close()
                } catch (closeError: Exception) {
                    failures += "${backend.name} cleanup: ${closeError.message ?: "fallo al liberar recursos"}"
                }
                failures += "${backend.name}: ${error.message ?: "fallo de inicialización"}"
            } catch (error: LinkageError) {
                try {
                    candidate.close()
                } catch (closeError: LinkageError) {
                    failures += "${backend.name} cleanup: ${closeError.message ?: "fallo al liberar recursos"}"
                }
                failures += "${backend.name}: ${error.message ?: "fallo al cargar la biblioteca nativa"}"
            }
        }
        val detail = failures.joinToString("\n")
        mutableState.value = EngineState(
            status = EngineState.Status.ERROR,
            modelId = model.id,
            detail = detail,
        )
        throw IllegalStateException("No se pudo inicializar ${model.displayName}.\n$detail")
    }

    private fun failLoading(model: ModelRecord, detail: String): Nothing {
        mutableState.value = EngineState(
            status = EngineState.Status.ERROR,
            modelId = model.id,
            detail = detail,
        )
        throw IllegalStateException(detail)
    }

    private fun closeResources() {
        try {
            conversation?.close()
        } finally {
            conversation = null
            activeChatId = null
            activeSettings = null
            try {
                engine?.close()
            } finally {
                engine = null
                activeModel = null
                activeBackendPreference = null
                backendName = null
                contextLimitTokens = null
                contextMetadataError = null
                modelBackends = emptyList()
                supportsVision = false
                supportsAudio = false
                visionTokenBudget = 0
                backendDetail = null
                mutableState.value = EngineState()
            }
        }
    }

    private fun discardConversation() {
        val oldConversation = conversation
        conversation = null
        activeChatId = null
        activeSettings = null
        oldConversation?.close()
    }

    private fun createConversation(
        messages: List<ChatMessage>,
        prompt: String,
        settings: AppSettings,
        inputTokenReserve: Int,
    ): Conversation {
        val instruction = systemInstruction(settings)
        val messageCap = if (contextLimitTokens == null) MAX_CONTEXT_MESSAGES_WHEN_UNKNOWN else Int.MAX_VALUE
        var selectedMessages = selectHistory(
            messages = messages,
            prompt = prompt,
            systemText = instruction.toString(),
            maxOutputTokens = settings.maxOutputTokens,
            limit = contextLimitTokens,
            messageCap = messageCap,
            inputTokenReserve = inputTokenReserve,
        )
        while (true) {
            val candidate = engine?.createConversation(
                ConversationConfig(
                    systemInstruction = instruction,
                    initialMessages = toRuntimeMessages(selectedMessages),
                    samplerConfig = SamplerConfig(
                        topK = settings.topK,
                        topP = settings.topP.toDouble(),
                        temperature = settings.temperature.toDouble(),
                        seed = settings.seed,
                    ),
                    maxOutputToken = settings.maxOutputTokens,
                ),
            ) ?: error("No se pudo crear una conversación LiteRT-LM.")
            val inputTokenCount = try {
                candidate.getTokenCount() + estimatedTokens(prompt) + inputTokenReserve
            } catch (error: Exception) {
                candidate.close()
                throw error
            }
            val limit = contextLimitTokens
            if (limit == null || inputTokenCount + settings.maxOutputTokens <= limit) return candidate
            candidate.close()
            if (selectedMessages.isEmpty()) {
                throw IllegalArgumentException(
                    "El mensaje, las instrucciones del sistema y la salida solicitada superan el contexto de $limit tokens.",
                )
            }
            selectedMessages = dropOldestExchange(selectedMessages)
        }
    }

    private fun selectHistory(
        messages: List<ChatMessage>,
        prompt: String,
        systemText: String,
        maxOutputTokens: Int,
        limit: Int?,
        messageCap: Int,
        inputTokenReserve: Int,
    ): List<ChatMessage> {
        val capped = messages.takeLast(messageCap)
        if (limit == null) return capped
        val availableBytes = (
            limit.toLong() - maxOutputTokens - estimatedTokens(prompt) -
                estimatedTokens(systemText) - CONTEXT_RESERVE_TOKENS - inputTokenReserve
            ).coerceAtLeast(0)
        var usedBytes = 0L
        val selected = mutableListOf<ChatMessage>()
        for (message in capped.asReversed()) {
            val cost = message.text.toByteArray(StandardCharsets.UTF_8).size.toLong() +
                message.attachments.sumOf(ChatAttachment::sizeBytes) + 8
            if (usedBytes + cost > availableBytes) break
            selected += message
            usedBytes += cost
        }
        selected.reverse()
        if (selected.firstOrNull()?.role == "assistant") selected.removeAt(0)
        return selected
    }

    private fun toRuntimeMessages(messages: List<ChatMessage>): List<Message> =
        messages.mapNotNull { item ->
            when (item.role) {
                "user" -> if (item.text.isNotBlank() || item.attachments.isNotEmpty()) {
                    if (item.attachments.any(ChatAttachment::isImage) && !supportsVision) {
                        Message.user(item.text)
                    } else {
                        attachmentStore.toRuntimeMessage(item)
                    }
                } else null
                "assistant" -> if (item.text.isNotBlank()) Message.model(item.text) else null
                else -> null
            }
        }

    private fun dropOldestExchange(messages: List<ChatMessage>): List<ChatMessage> =
        messages.drop(minOf(2, messages.size))

    private fun estimatedTokens(text: String): Int =
        text.toByteArray(StandardCharsets.UTF_8).size.coerceAtLeast(1)

    private fun systemInstruction(settings: AppSettings): com.google.ai.edge.litertlm.Contents {
        val userInstruction = settings.systemInstruction.trim()
        val combined = listOf(ResponseMode.fromKey(settings.mode).systemInstruction, userInstruction)
            .filter(String::isNotEmpty)
            .joinToString("\n\n")
        return com.google.ai.edge.litertlm.Contents.of(combined)
    }

    private companion object {
        const val MAX_CONTEXT_MESSAGES_WHEN_UNKNOWN = 40
        const val CONTEXT_RESERVE_TOKENS = 64
        const val DEFAULT_IMAGE_TOKEN_RESERVE = 512
    }
}
