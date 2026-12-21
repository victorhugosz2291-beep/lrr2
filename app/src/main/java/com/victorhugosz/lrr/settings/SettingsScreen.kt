package com.victorhugosz.lrr.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.victorhugosz.lrr.data.AppSettings

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSettingsChanged: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Preferencias de ejecución", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(14.dp))
        Text("Backend", style = MaterialTheme.typography.titleMedium)
        Text(
            "Automático prueba GPU y, si no inicializa, CPU. Un backend manual no cambia silenciosamente al otro.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        ChoiceRow(
            choices = listOf("AUTO" to "Automático", "GPU" to "GPU", "CPU" to "CPU"),
            selected = settings.backend,
            onSelect = { onSettingsChanged(settings.copy(backend = it)) },
        )
        Spacer(Modifier.height(16.dp))
        Text("Modo de respuesta", style = MaterialTheme.typography.titleMedium)
        ChoiceRow(
            choices = listOf(
                "FAST" to "Rápido",
                "AUTO" to "Automático",
                "RESEARCH" to "Investigación",
                "DEEP" to "Pensamiento",
            ),
            selected = settings.mode,
            onSelect = { onSettingsChanged(settings.copy(mode = it)) },
        )
        Text(
            "Los modos cambian instrucciones de texto; no añaden capacidades que el modelo no tenga.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Tema oscuro", style = MaterialTheme.typography.titleMedium)
            Switch(
                checked = settings.darkTheme,
                onCheckedChange = { onSettingsChanged(settings.copy(darkTheme = it)) },
            )
        }
        Spacer(Modifier.height(18.dp))
        Text("Generación", style = MaterialTheme.typography.titleMedium)
        var temperatureText by remember { mutableStateOf(settings.temperature.toString()) }
        OutlinedTextField(
            value = temperatureText,
            onValueChange = { value ->
                temperatureText = value
                value.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }?.let {
                    onSettingsChanged(settings.copy(temperature = it))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Temperatura (≥ 0)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
        )
        Text("Top-P · ${"%.2f".format(settings.topP)}")
        Slider(
            value = settings.topP.coerceIn(0f, 1f),
            onValueChange = { onSettingsChanged(settings.copy(topP = it)) },
            valueRange = 0f..1f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = settings.topK.toString(),
                onValueChange = { value ->
                    value.toIntOrNull()?.takeIf { it > 0 }?.let {
                        onSettingsChanged(settings.copy(topK = it))
                    }
                },
                modifier = Modifier.weight(1f),
                label = { Text("Top-K (> 0)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
            OutlinedTextField(
                value = settings.maxOutputTokens.toString(),
                onValueChange = { value ->
                    value.toIntOrNull()?.takeIf { it > 0 }?.let {
                        onSettingsChanged(settings.copy(maxOutputTokens = it))
                    }
                },
                modifier = Modifier.weight(1f),
                label = { Text("Tokens salida") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
        }
        OutlinedTextField(
            value = settings.seed.toString(),
            onValueChange = { value ->
                value.toIntOrNull()?.let { onSettingsChanged(settings.copy(seed = it)) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Semilla") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = settings.systemInstruction,
            onValueChange = { onSettingsChanged(settings.copy(systemInstruction = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Instrucciones del sistema") },
            minLines = 3,
            maxLines = 6,
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "Datos y privacidad",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "Los modelos, mensajes y ajustes se guardan en el almacenamiento privado de la aplicación. Esta app no integra servicios remotos ni envía telemetría.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ChoiceRow(
    choices: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        choices.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}
