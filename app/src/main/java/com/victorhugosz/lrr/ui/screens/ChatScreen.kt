package com.victorhugosz.lrr.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
    val messages = chat?.messages.orEmpty()
    val listState = rememberLazyListState()
    var draft by remember(currentChatId) { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val isGenerating = engine.status == EngineState.Status.GENERATING
    val isBusy = isGenerating || engine.status == EngineState.Status.LOADING

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = chat?.title ?: "Nueva conversación",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            TextButton(onClick = onShowHistory) { Text("Historial") }
            TextButton(onClick = onNewChat) {
                Text("+", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (selectedModel != null && engine.status != EngineState.Status.EMPTY) {
            EngineStatusLine(engine = engine, onLoadModel = onLoadModel, onUnloadModel = onUnloadModel)
        }

        if (messages.isEmpty()) {
            EmptyConversation(
                modelName = selectedModel?.displayName,
                ready = engine.status == EngineState.Status.READY,
                onSuggestion = { suggestion ->
                    if (selectedModel != null && !isBusy) onSend(suggestion)
                },
                onLoadModel = onLoadModel,
            )
        } else {
            LaunchedEffect(messages.size, streamingText) {
                val info = listState.layoutInfo
                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                val isNearBottom = info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
                if (isNearBottom && info.totalItemsCount > 0) {
                    listState.animateScrollToItem(info.totalItemsCount - 1)
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 14.dp,
                    bottom = 22.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                    val isLastAssistant = index == messages.lastIndex && message.role == "assistant"
                    val content = if (isLastAssistant && isGenerating) streamingText else message.text
                    AnimatedVisibility(visible = true, enter = fadeIn() + expandVertically()) {
                        MessageRow(
                            message = message,
                            content = content,
                            isGenerating = isGenerating && isLastAssistant,
                            showRetry = isLastAssistant && !isGenerating,
                            onCopy = { clipboard.setText(AnnotatedString(content)) },
                            onRetry = onRetry,
                        )
                    }
                }
            }
        }

        if (engine.status == EngineState.Status.LOADING || isGenerating) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isGenerating) {
                        GeneratingMark()
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    }
                    Text(
                        text = if (isGenerating) "  LRR está pensando…" else "  Preparando modelo local…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isGenerating) TextButton(onClick = onStop) { Text("Detener") }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 7.dp, bottom = 8.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(26.dp)),
        ) {
            Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    enabled = selectedModel != null && !isBusy,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                        lineHeight = MaterialTheme.typography.bodyLarge.lineHeight,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    minLines = 1,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (draft.isNotBlank() && selectedModel != null && !isBusy) {
                            onSend(draft)
                            draft = ""
                        }
                    }),
                    decorationBox = { innerTextField ->
                        Box {
                            if (draft.isEmpty()) {
                                Text(
                                    text = if (selectedModel == null) "Importa un modelo para empezar…" else "Pregunta lo que quieras…",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (engine.backend != null) "En el dispositivo · ${engine.backend}" else "Privado · sin conexión",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val canSend = selectedModel != null && draft.isNotBlank() && !isBusy
                    ActionButton(
                        symbol = if (isGenerating) "■" else "↑",
                        description = if (isGenerating) "Detener generación" else "Enviar mensaje",
                        enabled = isGenerating || canSend,
                        onClick = {
                            if (isGenerating) onStop() else {
                                onSend(draft)
                                draft = ""
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineStatusLine(engine: EngineState, onLoadModel: () -> Unit, onUnloadModel: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Surface(
            color = when (engine.status) {
                EngineState.Status.READY, EngineState.Status.GENERATING -> androidx.compose.ui.graphics.Color(0xFF56C79A)
                EngineState.Status.ERROR -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.outline
            },
            shape = CircleShape,
            modifier = Modifier.size(7.dp),
        ) {}
        Text(
            text = when (engine.status) {
                EngineState.Status.READY -> "Modelo listo · ${engine.backend}"
                EngineState.Status.GENERATING -> "Generando · ${engine.backend}"
                EngineState.Status.LOADING -> "Cargando modelo"
                EngineState.Status.ERROR -> "Error del runtime"
                EngineState.Status.EMPTY -> "Sin modelo cargado"
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (engine.status) {
            EngineState.Status.READY -> TextButton(onClick = onUnloadModel) { Text("Descargar") }
            EngineState.Status.EMPTY, EngineState.Status.ERROR -> TextButton(onClick = onLoadModel) { Text("Cargar") }
            else -> Unit
        }
    }
}

@Composable
private fun ColumnScope.EmptyConversation(
    modelName: String?,
    ready: Boolean,
    onSuggestion: (String) -> Unit,
    onLoadModel: () -> Unit,
) {
    Column(
        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 25.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            shape = CircleShape,
            modifier = Modifier.size(68.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    "L",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = if (modelName == null) "Tu IA. En tu dispositivo." else "¿En qué puedo ayudarte?",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(7.dp))
        Text(
            text = when {
                modelName == null -> "Importa un modelo LiteRT-LM desde la sección Modelos para comenzar."
                ready -> "Conversación privada, ejecutada localmente con $modelName."
                else -> "Tu modelo se ejecutará localmente. Cárgalo para iniciar."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (modelName != null && !ready) {
            Spacer(Modifier.height(13.dp))
            Button(onClick = onLoadModel) { Text("Cargar modelo") }
        }
        if (ready) {
            Spacer(Modifier.height(25.dp))
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf(
                    "Resume un tema complejo con claridad",
                    "Ayúdame a redactar una idea",
                    "Explícame cómo funciona una red neuronal",
                ).forEach { prompt ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSuggestion(prompt) }
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                RoundedCornerShape(16.dp),
                            ),
                    ) {
                        Text(
                            prompt,
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRow(
    message: ChatMessage,
    content: String,
    isGenerating: Boolean,
    showRetry: Boolean,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
) {
    val isUser = message.role == "user"
    if (isUser) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 7.dp),
                modifier = Modifier.widthIn(max = 330.dp),
            ) {
                SelectionContainer {
                    Text(
                        content,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    shape = CircleShape,
                    modifier = Modifier.size(27.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("L", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
                Text("LRR", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            if (content.isEmpty() && isGenerating) {
                GeneratingMark()
            } else {
                MarkdownText(content)
            }
            if (content.isNotEmpty() || showRetry) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 5.dp)) {
                    if (content.isNotEmpty()) TextButton(onClick = onCopy) { Text("Copiar") }
                    if (showRetry) TextButton(onClick = onRetry) { Text("Reintentar") }
                }
            }
        }
    }
}

@Composable
private fun GeneratingMark() {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f + index * 0.15f),
                shape = CircleShape,
                modifier = Modifier.size(6.dp),
            ) {}
        }
    }
}

@Composable
private fun ActionButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape,
        modifier = Modifier
            .size(38.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                symbol,
                color = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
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
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            value,
                            modifier = Modifier.padding(14.dp),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            } else {
                SelectionContainer {
                    Text(
                        value
                            .replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "")
                            .replace(Regex("^[-*]\\s+", RegexOption.MULTILINE), "• "),
                        style = MaterialTheme.typography.bodyLarge,
                        lineHeight = MaterialTheme.typography.bodyLarge.lineHeight,
                    )
                }
            }
        }
    }
}
