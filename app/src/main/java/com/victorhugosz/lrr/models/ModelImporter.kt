package com.victorhugosz.lrr.models

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.victorhugosz.lrr.data.ModelRecord
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class ImportProgress(val copiedBytes: Long, val totalBytes: Long?)

class ModelImporter(context: Context) {
    private val resolver: ContentResolver = context.contentResolver
    private val modelDirectory = File(context.filesDir, "models").apply { mkdirs() }

    suspend fun importModel(
        uri: Uri,
        existing: List<ModelRecord>,
        onProgress: (ImportProgress) -> Unit,
    ): ModelRecord = withContext(Dispatchers.IO) {
        val sourceName = queryDisplayName(uri)
        require(sourceName.endsWith(".litertlm", ignoreCase = true)) {
            "Selecciona un archivo con extensión .litertlm."
        }
        val totalBytes = querySize(uri)
        if (totalBytes != null) {
            require(totalBytes > 0) { "El archivo seleccionado está vacío." }
            val availableBytes = modelDirectory.usableSpace
            if (totalBytes > availableBytes) {
                throw IOException("Espacio insuficiente: hacen falta ${formatBytes(totalBytes)}.")
            }
        }
        val temporary = File.createTempFile("lrr-import-", ".part", modelDirectory)
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el archivo seleccionado.")
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            input.use { source ->
                temporary.outputStream().buffered().use { destination ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        if (modelDirectory.usableSpace < read) {
                            throw IOException("Espacio insuficiente para terminar la importación.")
                        }
                        digest.update(buffer, 0, read)
                        destination.write(buffer, 0, read)
                        copied += read
                        onProgress(ImportProgress(copied, totalBytes))
                    }
                }
            }
            if (copied == 0L) throw IOException("El archivo seleccionado está vacío.")
            if (totalBytes != null && copied != totalBytes) {
                throw IOException("La copia quedó incompleta: se esperaban $totalBytes bytes y llegaron $copied.")
            }
            val id = digest.digest().joinToString("") { "%02x".format(it) }
            existing.firstOrNull { it.id == id }?.let {
                temporary.delete()
                return@withContext it
            }
            val destination = File(modelDirectory, "$id.litertlm")
            if (destination.exists()) {
                if (destination.length() != copied) {
                    throw IOException("Ya existe un archivo incompleto con el identificador de este modelo.")
                }
                temporary.delete()
            } else if (!temporary.renameTo(destination)) {
                throw IOException("No se pudo guardar el modelo en el almacenamiento privado.")
            }
            ModelRecord(
                id = id,
                displayName = sourceName,
                fileName = destination.name,
                sizeBytes = copied,
                importedAt = System.currentTimeMillis(),
            )
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    fun fileFor(record: ModelRecord): File = File(modelDirectory, record.fileName)

    fun delete(record: ModelRecord) {
        val file = fileFor(record)
        if (file.exists() && !file.delete()) {
            throw IOException("No se pudo eliminar ${record.displayName}.")
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index)?.takeIf(String::isNotBlank)
                    ?: "modelo.litertlm"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
            ?: "modelo.litertlm"
    }

    private fun querySize(uri: Uri): Long? {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) {
                    return cursor.getLong(index).takeIf { it >= 0L }
                }
            }
        }
        return null
    }

    private fun formatBytes(bytes: Long): String =
        String.format("%.1f GB", bytes / 1_000_000_000.0)

    private companion object {
        const val COPY_BUFFER_SIZE = 1024 * 1024
    }
}
