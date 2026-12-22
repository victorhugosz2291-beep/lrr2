package com.victorhugosz.lrr.data

import kotlinx.serialization.Serializable

@Serializable
data class ModelRecord(
    val id: String,
    val displayName: String,
    val fileName: String,
    val sizeBytes: Long,
    val importedAt: Long,
    val runtimeCompatible: Boolean? = null,
    val lastBackend: String? = null,
    val supportedBackends: List<String> = emptyList(),
)

@Serializable
data class ChatAttachment(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val fileName: String,
    val sizeBytes: Long,
    val isImage: Boolean,
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
    val attachments: List<ChatAttachment> = emptyList(),
)

@Serializable
data class ChatRecord(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<ChatMessage> = emptyList(),
)

@Serializable
data class AppSettings(
    val selectedModelId: String? = null,
    val defaultModelId: String? = null,
    val backend: String = "AUTO",
    val mode: String = "AUTO",
    val systemInstruction: String = "",
    val temperature: Float = 0.7f,
    val topK: Int = 40,
    val topP: Float = 0.95f,
    val maxOutputTokens: Int = 512,
    val seed: Int = 0,
    val darkTheme: Boolean = true,
)

@Serializable
data class AppData(
    val models: List<ModelRecord> = emptyList(),
    val chats: List<ChatRecord> = emptyList(),
    val settings: AppSettings = AppSettings(),
)

data class LocalStoreState(
    val data: AppData = AppData(),
    val loaded: Boolean = false,
    val error: String? = null,
)
