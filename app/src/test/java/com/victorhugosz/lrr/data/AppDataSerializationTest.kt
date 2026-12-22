package com.victorhugosz.lrr.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class AppDataSerializationTest {
    @Test
    fun persistedChatsModelsAndSettingsRoundTrip() {
        val original = AppData(
            models = listOf(
                ModelRecord(
                    id = "sha256",
                    displayName = "local-model.litertlm",
                    fileName = "sha256.litertlm",
                    sizeBytes = 3_000_000_000,
                    importedAt = 1234L,
                    runtimeCompatible = true,
                    lastBackend = "CPU",
                ),
            ),
            chats = listOf(
                ChatRecord(
                    id = "chat-id",
                    title = "Consulta local",
                    createdAt = 100L,
                    updatedAt = 200L,
                    messages = listOf(
                        ChatMessage(
                            id = "message-id",
                            role = "user",
                            text = "Describe esta imagen",
                            attachments = listOf(
                                ChatAttachment(
                                    id = "image-id",
                                    displayName = "foto.png",
                                    mimeType = "image/png",
                                    fileName = "image-id.png",
                                    sizeBytes = 1024,
                                    isImage = true,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            settings = AppSettings(
                selectedModelId = "sha256",
                defaultModelId = "sha256",
                backend = "AUTO",
                mode = "DEEP",
                temperature = 0.4f,
                topK = 32,
                topP = 0.9f,
                maxOutputTokens = 256,
                seed = 7,
                darkTheme = false,
            ),
        )
        val encoded = Json.encodeToString(original)

        assertEquals(original, Json.decodeFromString<AppData>(encoded))
    }

    @Test
    fun legacyMessagesWithoutAttachmentFieldStillLoad() {
        val legacy = """{"chats":[{"id":"chat","title":"Antigua","createdAt":1,"updatedAt":1,"messages":[{"id":"msg","role":"user","text":"Hola","createdAt":1}]}]}"""

        assertEquals(emptyList<ChatAttachment>(), Json.decodeFromString<AppData>(legacy).chats.single().messages.single().attachments)
    }
}
