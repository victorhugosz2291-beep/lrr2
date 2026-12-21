package com.victorhugosz.lrr.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.victorhugosz.lrr.data.AppData
import com.victorhugosz.lrr.data.ChatMessage
import com.victorhugosz.lrr.engine.EngineState

@Composable
fun ChatScreen(
    data: AppData,
    currentChatId: String?,
    engine: EngineState,
    streamingText: String,
    onNewChat: () -> Unit,
    onShowHistory: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onLoadModel: () -> Unit,
    onUnloadModel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedModel = data.models.firstOrNull { it.id == data.settings.selectedModelId }
    val chat = data.chats.firstOrNull { it.id == currentChatId }
    val listState = rememberLazyListState()
    var draft by remember(currentChatId) { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val isGenerating = engine.status == EngineState.Status.GENERATING
    val isBusy = isGenerating || engine.status == EngineState.Status.LOADING

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onNewChat) { Text("Nueva") }
            OutlinedButton(onClick = onShowHistory) { Text("Historial") }
            Spacer(Modifier.weight(1f))
            if (selectedModel != null &&
                (engine.status == EngineState.Status.EMPTY || engine.status == EngineState.Status.ERROR) &&
                engine.backend == null
            ) {
                Button(onClick = onLoadModel) { Text("Cargar modelo") }
            }
            if (selectedModel != null && engine.backend != null &&
                engine.status != EngineState.Status.GENERATING &&
                engine.status != EngineState.Status.LOADING
            ) {
                OutlinedButton(onClick = onUnloadModel) { Text("Descargar de memoria") }
            }
        }

        if (selectedModel == null) {
            EmptyChat(
                title = "Tu espacio de conversación local",
                detail = "Importa un modelo .litertlm para iniciar inferencias en este dispositivo, sin enviar mensajes a servidores.",
            )
        } else if (chat == null || chat.messages.isEmpty()) {
            EmptyChat(
                title = selectedModel.displayName,
                detail = when (engine.status) {
                    EngineState.Status.READY -> "Runtime preparado · ${engine.backend}. Escribe un mensaje para empezar."
                    EngineState.Status.LOADING -> "Inicializando LiteRT-LM en segundo plano…"
                    EngineState.Status.ERROR -> engine.detail ?: "No se pudo iniciar el modelo. Revisa el backend o el archivo."
                    else -> "Carga el runtime para comprobar la compatibilidad real del modelo."
                },
            )
        } else {
            val messages = chat.messages
            LaunchedEffect(messages.size, streamingText) {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                val nearBottom = layout.totalItemsCount == 0 || lastVisible >= layout.totalItemsCount - 2
                if (nearBottom && layout.totalItemsCount > 0) {
                    listState.animateScrollToItem(layout.totalItemsCount - 1)
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                    val content = if (message.id == messages.lastOrNull()?.id &&
                        message.role == "assistant" && isGenerating
                    ) streamingText else message.text
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + expandVertically(),
                    ) {
                        MessageBubble(
                            message = message,
                            content = content,
                            isGenerating = isGenerating && message.role == "assistant" && index == messages.lastIndex,
                            showRetry = message.role == "assistant" && index == messages.lastIndex && !isGenerating,
                            onCopy = { clipboard.setText(AnnotatedString(content)) },
                            onRetry = onRetry,
                        )
                    }
                }
            }
        }

        if (engine.status == EngineState.Status.LOADING || isGenerating) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
                    Text(
                        if (isGenerating) "  Generando respuesta…" else "  Cargando modelo…",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (isGenerating) OutlinedButton(onClick = onStop) { Text("Detener") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                enabled = selectedModel != null && !isBusy,
                placeholder = { Text("Escribe tu mensaje…") },
                minLines = 1,
                maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (draft.isNotBlank() && !isBusy) {
                        onSend(draft)
                        draft = ""
                    }
                }),
            )
            Button(
                enabled = selectedModel != null && !isBusy && draft.isNotBlank(),
                onClick = {
                    onSend(draft)
                    draft = ""
                },
                modifier = Modifier.padding(bottom = 4.dp),
            ) { Text("Enviar") }
        }
    }
}

@Composable
private fun ColumnScope.EmptyChat(title: String, detail: String) {
    Surface(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start,
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    content: String,
    isGenerating: Boolean,
    showRetry: Boolean,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
) {
    val isUser = message.role == "user"
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isUser) MaterialTheme.colorScheme.surfaceVariant
            else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                if (isUser) "TÚ" else "LRR",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            if (content.isEmpty() && isGenerating) {
                CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
            } else {
                MarkdownText(content)
            }
            if (!isUser && (content.isNotEmpty() || showRetry)) {
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    if (content.isNotEmpty()) TextButton(onClick = onCopy) { Text("Copiar") }
                    if (showRetry) TextButton(onClick = onRetry) { Text("Reintentar") }
                }
            }
        }
    }
}

@Composable
private fun MarkdownText(text: String) {
    val parts = remember(text) {
        val regex = Regex("```([^\\n]*)\\n([\\s\\S]*?)```")
        val result = mutableListOf<Pair<Boolean, String>>()
        var cursor = 0
        regex.findAll(text).forEach { match ->
            if (match.range.first > cursor) result += false to text.substring(cursor, match.range.first)
            result += true to match.groupValues[2].trimEnd()
            cursor = match.range.last + 1
        }
        if (cursor < text.length) result += false to text.substring(cursor)
        if (result.isEmpty()) result += false to text
        result
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.forEach { (isCode, value) ->
            if (isCode) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            value,
                            modifier = Modifier.padding(12.dp),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            } else {
                SelectionContainer {
                    Text(
                        value.replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "")
                            .replace(Regex("^[-*]\\s+", RegexOption.MULTILINE), "• "),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}
