package com.victorhugosz.lrr.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.victorhugosz.lrr.chat.ImportState
import com.victorhugosz.lrr.data.AppData
import com.victorhugosz.lrr.data.ModelRecord
import java.text.DateFormat
import java.util.Date

@Composable
fun ModelsScreen(
    data: AppData,
    importState: ImportState,
    isAvailable: (ModelRecord) -> Boolean,
    onImport: () -> Unit,
    onCancelImport: () -> Unit,
    onSelect: (ModelRecord) -> Unit,
    onMakeDefault: (ModelRecord) -> Unit,
    onDelete: (ModelRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDelete by remember { mutableStateOf<ModelRecord?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Biblioteca local", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${data.models.size} modelos · ${formatBytes(data.models.sumOf { it.sizeBytes })}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(onClick = onImport, enabled = !importState.active) { Text("Importar modelo") }
        }
        if (importState.active) {
            val progress = importState.progress
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(
                    progress?.let {
                        "Copiando ${formatBytes(it.copiedBytes)}${it.totalBytes?.let { total -> " / ${formatBytes(total)}" } ?: ""}"
                    } ?: "Preparando importación…",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
                val progressFraction = progress?.let { current ->
                    current.totalBytes?.takeIf { it > 0 }?.let { total ->
                        (current.copiedBytes.toFloat() / total).coerceIn(0f, 1f)
                    }
                } ?: 0f
                LinearProgressIndicator(
                    progress = progressFraction,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = onCancelImport) { Text("Cancelar importación") }
            }
        }
        importState.message?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
        }
        if (data.models.isEmpty()) {
            Surface(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.large,
            ) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.Center) {
                    Text("Aún no hay modelos", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Selecciona un archivo .litertlm desde el almacenamiento del dispositivo. La copia se realiza por bloques y el archivo permanece privado en esta aplicación.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(data.models, key = { it.id }) { model ->
                    ModelCard(
                        model = model,
                        selected = model.id == data.settings.selectedModelId,
                        isDefault = model.id == data.settings.defaultModelId,
                        isAvailable = isAvailable(model),
                        onSelect = { onSelect(model) },
                        onMakeDefault = { onMakeDefault(model) },
                        onDelete = { pendingDelete = model },
                    )
                }
            }
        }
    }

    pendingDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Eliminar modelo") },
            text = { Text("Se eliminará ${model.displayName} del almacenamiento privado. Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(model)
                    pendingDelete = null
                }) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun ModelCard(
    model: ModelRecord,
    selected: Boolean,
    isDefault: Boolean,
    isAvailable: Boolean,
    onSelect: () -> Unit,
    onMakeDefault: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(model.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            Spacer(Modifier.height(5.dp))
            Text(
                "${formatBytes(model.sizeBytes)} · ${DateFormat.getDateTimeInstance().format(Date(model.importedAt))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (!isAvailable) {
                    "Archivo no disponible en el almacenamiento privado"
                } else when (model.runtimeCompatible) {
                    true -> "Runtime comprobado · inicializado en ${model.lastBackend ?: "backend no registrado"}"
                    false -> "El runtime no pudo cargarlo con el backend probado"
                    null -> "Compatibilidad pendiente de comprobación por LiteRT-LM"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (!isAvailable || model.runtimeCompatible == false) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 5.dp),
            )
            Text(
                "Backend declarado: ${model.supportedBackends.joinToString().ifEmpty { "sin metadatos" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (selected) {
                    Button(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) {
                        Text("Seleccionado")
                    }
                } else {
                    Button(onClick = onSelect, modifier = Modifier.weight(1f)) { Text("Usar modelo") }
                }
                TextButton(onClick = onDelete) { Text("Eliminar") }
            }
            OutlinedButton(
                onClick = onMakeDefault,
                enabled = !isDefault,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isDefault) "Predeterminado" else "Hacer predeterminado")
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format("%.2f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> String.format("%.1f MB", bytes / 1_000_000.0)
    else -> "$bytes B"
}
