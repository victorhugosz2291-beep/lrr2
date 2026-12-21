package com.victorhugosz.lrr.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.victorhugosz.lrr.chat.MainViewModel
import com.victorhugosz.lrr.data.ChatRecord
import com.victorhugosz.lrr.data.LocalStoreState
import com.victorhugosz.lrr.navigation.LrrDestination
import com.victorhugosz.lrr.ui.screens.ChatScreen
import com.victorhugosz.lrr.ui.screens.ModelsScreen
import com.victorhugosz.lrr.settings.SettingsScreen
import com.victorhugosz.lrr.diagnostics.DiagnosticsScreen
import com.victorhugosz.lrr.ui.theme.LrrTheme

@Composable
fun LrrRoot(model: MainViewModel = viewModel()) {
    val persisted by model.storeState.collectAsState()
    LrrTheme(darkTheme = persisted.data.settings.darkTheme) {
        LrrContent(model = model, persisted = persisted)
    }
}

@Composable
private fun LrrContent(model: MainViewModel, persisted: LocalStoreState) {
    val engine by model.engineState.collectAsState()
    val currentChatId by model.currentChatId.collectAsState()
    val importState by model.importState.collectAsState()
    val streamingText by model.streamText.collectAsState()
    val error by model.error.collectAsState()
    var destination by remember { mutableStateOf(LrrDestination.CHAT) }
    var historyOpen by remember { mutableStateOf(false) }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> if (uri != null) model.importModel(uri) },
    )

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                )
                .padding(padding)
                .padding(horizontal = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("LRR", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "LITERT-LM · LOCAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val selected = persisted.data.models.firstOrNull {
                    it.id == persisted.data.settings.selectedModelId
                }
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    Text(selected?.displayName ?: "Sin modelo", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = engine.backend?.let { "$it · ${engine.status.label()}" }
                            ?: engine.status.label(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LrrDestination.entries.forEach { item ->
                    if (destination == item) {
                        Button(onClick = { destination = item }) {
                            Text(item.title)
                        }
                    } else {
                        OutlinedButton(onClick = { destination = item }) {
                            Text(item.title)
                        }
                    }
                }
            }
            if (!persisted.loaded) {
                CenterNotice("Preparando almacenamiento local…")
            } else {
                AnimatedContent(
                    targetState = destination,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        (fadeIn() + slideInHorizontally { it / 12 })
                            .togetherWith(fadeOut() + slideOutHorizontally { -it / 12 })
                    },
                    label = "lrr_destination",
                ) { activeDestination ->
                    when (activeDestination) {
                        LrrDestination.CHAT -> ChatScreen(
                            data = persisted.data,
                            currentChatId = currentChatId,
                            engine = engine,
                            streamingText = streamingText,
                            onNewChat = model::newChat,
                            onShowHistory = { historyOpen = true },
                            onSend = model::send,
                            onStop = model::stopGeneration,
                            onRetry = model::retryLast,
                            onLoadModel = model::loadSelectedModel,
                            onUnloadModel = model::unloadModel,
                            modifier = Modifier.fillMaxSize(),
                        )
                        LrrDestination.MODELS -> ModelsScreen(
                            data = persisted.data,
                            importState = importState,
                            isAvailable = model::isModelAvailable,
                            onImport = { documentPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                            onCancelImport = model::cancelImport,
                            onSelect = { model.selectModel(it) },
                            onMakeDefault = { model.selectModel(it, makeDefault = true) },
                            onDelete = model::removeModel,
                            modifier = Modifier.fillMaxSize(),
                        )
                        LrrDestination.SETTINGS -> SettingsScreen(
                            settings = persisted.data.settings,
                            onSettingsChanged = model::updateSettings,
                            modifier = Modifier.fillMaxSize(),
                        )
                        LrrDestination.DIAGNOSTICS -> DiagnosticsScreen(
                            engine = engine,
                            modelName = persisted.data.models.firstOrNull {
                                it.id == persisted.data.settings.selectedModelId
                            }?.displayName,
                            storageError = persisted.error,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Spacer(Modifier.width(1.dp))
            if (persisted.error != null) {
                Text(
                    text = persisted.error.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            if (error != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(error.orEmpty(), modifier = Modifier.weight(1f))
                        TextButton(onClick = model::clearError) { Text("Cerrar") }
                    }
                }
            }
        }
    }

    if (historyOpen) {
        HistoryDialog(
            chats = persisted.data.chats,
            activeChatId = currentChatId,
            onDismiss = { historyOpen = false },
            onSelect = {
                model.selectChat(it.id)
                historyOpen = false
            },
            onRename = model::renameChat,
            onDelete = model::deleteChat,
        )
    }
}

@Composable
private fun ColumnScope.CenterNotice(text: String) {
    Surface(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        ) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun HistoryDialog(
    chats: List<ChatRecord>,
    activeChatId: String?,
    onDismiss: () -> Unit,
    onSelect: (ChatRecord) -> Unit,
    onRename: (ChatRecord, String) -> Unit,
    onDelete: (ChatRecord) -> Unit,
) {
    var renaming by remember { mutableStateOf<ChatRecord?>(null) }
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Historial") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (chats.isEmpty()) Text("Las conversaciones aparecerán aquí.")
                chats.forEach { chat ->
                    Column {
                        TextButton(onClick = { onSelect(chat) }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (chat.id == activeChatId) "• ${chat.title}" else chat.title,
                                maxLines = 1,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = {
                                renaming = chat
                                title = chat.title
                            }) { Text("Renombrar") }
                            TextButton(onClick = { onDelete(chat) }) { Text("Eliminar") }
                        }
                    }
                }
                renaming?.let { chat ->
                    androidx.compose.material3.OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Nombre") },
                        singleLine = true,
                    )
                    TextButton(onClick = {
                        onRename(chat, title)
                        renaming = null
                    }) { Text("Guardar nombre") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

private fun com.victorhugosz.lrr.engine.EngineState.Status.label(): String = when (this) {
    com.victorhugosz.lrr.engine.EngineState.Status.EMPTY -> "Sin cargar"
    com.victorhugosz.lrr.engine.EngineState.Status.LOADING -> "Cargando"
    com.victorhugosz.lrr.engine.EngineState.Status.READY -> "Preparado"
    com.victorhugosz.lrr.engine.EngineState.Status.GENERATING -> "Generando"
    com.victorhugosz.lrr.engine.EngineState.Status.ERROR -> "Error"
}
