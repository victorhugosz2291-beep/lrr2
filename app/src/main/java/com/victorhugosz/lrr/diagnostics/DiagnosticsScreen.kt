package com.victorhugosz.lrr.diagnostics

import android.os.Build
import android.app.ActivityManager
import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.victorhugosz.lrr.BuildConfig
import com.victorhugosz.lrr.engine.EngineState

@Composable
fun DiagnosticsScreen(
    engine: EngineState,
    modelName: String?,
    storageError: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activityManager = context.getSystemService(ActivityManager::class.java)
    val memoryInfo = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
    val storage = StatFs(context.filesDir.absolutePath)
    val storageAvailable = storage.availableBytes
    val storageTotal = storage.totalBytes
    val ramAvailable = memoryInfo.availMem
    val ramTotal = memoryInfo.totalMem
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Estado del dispositivo", style = MaterialTheme.typography.titleLarge)
        DiagnosticCard("Dispositivo", "${Build.MANUFACTURER} ${Build.MODEL}")
        DiagnosticCard("Android", "API ${Build.VERSION.SDK_INT} · ${Build.VERSION.RELEASE}")
        DiagnosticCard("Aplicación", "LRR ${BuildConfig.VERSION_NAME}")
        DiagnosticCard("LiteRT-LM SDK", BuildConfig.LITERT_LM_VERSION)
        DiagnosticCard("RAM disponible", "${formatBytes(ramAvailable)} / ${formatBytes(ramTotal)}")
        DiagnosticCard(
            "Almacenamiento disponible",
            "${formatBytes(storageAvailable)} / ${formatBytes(storageTotal)}",
        )
        DiagnosticCard("Modelo seleccionado", modelName ?: "Ninguno")
        DiagnosticCard(
            "Backends declarados por el modelo",
            engine.modelBackends.takeIf { it.isNotEmpty() }?.joinToString() ?: "Sin metadatos",
        )
        DiagnosticCard(
            "LiteRT-LM",
            when (engine.status) {
                EngineState.Status.EMPTY -> "No inicializado"
                EngineState.Status.LOADING -> "Inicializando"
                EngineState.Status.READY -> "Preparado con ${engine.backend}"
                EngineState.Status.GENERATING -> "Generando con ${engine.backend}"
                EngineState.Status.ERROR -> "Error de ejecución"
            },
        )
        DiagnosticCard("Entrada de imágenes", if (engine.supportsVision) "Compatible" else "No declarada por el modelo")
        DiagnosticCard("Entrada de audio del modelo", if (engine.supportsAudio) "Compatible" else "No declarada por el modelo")
        if (engine.contextTokens != null || engine.contextLimitTokens != null) {
            DiagnosticCard(
                "Contexto del runtime",
                "${engine.contextTokens ?: "—"} tokens usados · ${engine.contextLimitTokens ?: "límite no disponible"} tokens máximos",
            )
        }
        if (engine.detail != null) DiagnosticCard("Detalle del motor", engine.detail)
        DiagnosticCard("Backend inicializado", engine.backend ?: "Ninguno")
        DiagnosticCard("Arquitecturas", Build.SUPPORTED_ABIS.joinToString().ifEmpty { "No disponible" })
        if (storageError != null) DiagnosticCard("Almacenamiento", storageError)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DiagnosticCard(title: String, value: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
    else -> "$bytes B"
}
