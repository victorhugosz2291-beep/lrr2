package com.victorhugosz.lrr.chat

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Message
import com.victorhugosz.lrr.data.ChatAttachment
import com.victorhugosz.lrr.data.ChatMessage
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class AttachmentImportResult(val attachment: ChatAttachment?, val error: String? = null)

class ChatAttachmentStore(context: Context) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver
    private val directory = File(appContext.filesDir, "attachments").apply { mkdirs() }

    suspend fun importAttachment(uri: Uri): AttachmentImportResult = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val mime = resolver.getType(uri)?.lowercase(Locale.ROOT) ?: mimeFromExtension(name)
        val isImage = mime in SUPPORTED_IMAGE_TYPES
        val isText = mime.startsWith("text/") || name.substringAfterLast('.', "").lowercase(Locale.ROOT) in TEXT_EXTENSIONS
        if (!isImage && !isText) {
            return@withContext AttachmentImportResult(
                attachment = null,
                error = "$name no es compatible. Adjunta imágenes PNG/JPEG/WebP o archivos de texto y código.",
            )
        }
        val id = UUID.randomUUID().toString()
        val extension = name.substringAfterLast('.', "").takeIf { it.matches(Regex("[A-Za-z0-9]{1,10}")) }
            ?: if (isImage) "img" else "txt"
        val destination = File(directory, "$id.$extension")
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("No se pudo abrir $name.")
            var copied = 0L
            input.use { source ->
                destination.outputStream().buffered().use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        copied += read
                        if (isText && copied > MAX_TEXT_BYTES) {
                            throw IOException("$name supera el máximo de texto de 1 MiB.")
                        }
                        if (directory.usableSpace < read) throw IOException("No hay espacio suficiente para guardar $name.")
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (copied == 0L) throw IOException("$name está vacío.")
            AttachmentImportResult(
                ChatAttachment(id, name, mime, destination.name, copied, isImage),
            )
        } catch (error: Exception) {
            destination.delete()
            throw error
        }
    }

    fun storedFile(attachment: ChatAttachment): File {
        val file = File(directory, attachment.fileName)
        require(file.parentFile == directory && file.isFile && file.canRead()) {
            "El adjunto ${attachment.displayName} ya no está disponible en el almacenamiento local."
        }
        return file
    }

    fun delete(attachment: ChatAttachment) {
        val file = File(directory, attachment.fileName)
        if (file.parentFile == directory && file.exists() && !file.delete()) {
            throw IOException("No se pudo eliminar ${attachment.displayName} del almacenamiento privado.")
        }
    }

    fun expandedText(text: String, attachments: List<ChatAttachment>): String {
        val textParts = mutableListOf(text)
        attachments.filterNot { it.isImage }.forEach { attachment ->
            val file = storedFile(attachment)
            if (file.length() > MAX_TEXT_BYTES) {
                throw IOException("${attachment.displayName} supera el máximo de texto compatible.")
            }
            textParts += "\n\n--- Archivo: ${attachment.displayName} ---\n${file.readText(Charsets.UTF_8)}\n--- Fin del archivo ---"
        }
        return textParts.filter(String::isNotBlank).joinToString("\n")
    }

    fun contentsFor(text: String, attachments: List<ChatAttachment>): Contents {
        val content = mutableListOf<Content>()
        val combinedText = expandedText(text, attachments)
        if (combinedText.isNotEmpty()) content += Content.Text(combinedText)
        attachments.filter(ChatAttachment::isImage).forEach { attachment ->
            content += Content.ImageFile(storedFile(attachment).absolutePath)
        }
        require(content.isNotEmpty()) { "El mensaje no contiene texto ni archivos compatibles." }
        return Contents.of(content)
    }

    fun toRuntimeMessage(message: ChatMessage): Message =
        Message.user(contentsFor(message.text, message.attachments))

    private fun displayName(uri: Uri): String {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf(String::isNotBlank)?.let { return it }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank) ?: "archivo"
    }

    private fun mimeFromExtension(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "txt", "md", "log" -> "text/plain"
        "csv" -> "text/csv"
        "json" -> "application/json"
        "xml" -> "application/xml"
        else -> "application/octet-stream"
    }

    private companion object {
        const val COPY_BUFFER_SIZE = 64 * 1024
        const val MAX_TEXT_BYTES = 1024L * 1024L
        val SUPPORTED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp")
        val TEXT_EXTENSIONS = setOf(
            "txt", "md", "csv", "json", "xml", "html", "htm", "yaml", "yml", "kt", "java",
            "py", "js", "ts", "css", "sql", "log", "sh", "gradle", "toml", "properties",
        )
    }
}
