# LRR — LiteRT-LM Real-Time Runner

LRR es una aplicación Android nativa para importar modelos `.litertlm` y ejecutarlos localmente con el SDK oficial **LiteRT-LM Android 0.20.0**. No tiene permiso de Internet ni integra API de inferencia remota.

## Requisitos

- Android 8.0 (API 26) o posterior.
- Un modelo empaquetado para LiteRT-LM, espacio libre suficiente y un dispositivo con memoria adecuada.
- Para compilar: JDK 17, Android SDK (API 36) y Gradle 8.13.

## Uso

1. Instala el APK Debug o Release desde el artefacto `lrr-debug-apk` / `lrr-release-apk` de GitHub Actions.
2. Abre **Modelos → Importar modelo** y selecciona un archivo `.litertlm`. La importación se copia en bloques al almacenamiento privado de LRR y muestra progreso; el archivo original no se modifica.
3. Selecciona el modelo y abre **Chat**. Pulsa **Cargar modelo** para verificarlo con el runtime o envía un mensaje para inicializarlo automáticamente.
4. En **Ajustes** puedes seleccionar backend, modo, tema, temperatura, Top-K, Top-P, límite de salida, semilla e instrucciones del sistema.
5. En Chat puedes adjuntar imágenes PNG/JPEG/WebP para modelos que declaren entrada visual, o archivos de texto/código de hasta 1 MiB. El contenido se copia al almacenamiento privado y se pasa al runtime local; PDF y formatos binarios no compatibles se rechazan con un mensaje explícito.
6. El botón **Voz** dicta al campo de mensaje mediante el reconocedor local de Android (Android 12 o posterior y servicio/paquete de idioma offline disponible). **Leer** reproduce respuestas con TextToSpeech solo si hay una voz instalada que no requiere red. El audio no se manda a LiteRT-LM ni a servidores externos; si faltan servicios o paquetes offline, la aplicación explica la limitación.

Al restaurar la aplicación, LRR intenta cargar automáticamente el modelo seleccionado o predeterminado en segundo plano. El estado visible distingue archivo disponible, carga, runtime preparado, generación y errores de inicialización o inferencia.
La inicialización muestra su duración junto al estado del modelo y, si supera dos minutos, explica que el motor nativo sigue trabajando y dónde revisar el diagnóstico. La biblioteca LiteRT-LM no proporciona una API para interrumpir de forma segura una inicialización JNI bloqueada.

La extensión del archivo no certifica compatibilidad: la ficha queda verificada solo tras una inicialización correcta de LiteRT-LM. Automático intenta inicializar GPU y recurre a CPU si falla; la interfaz muestra el backend cuya inicialización tuvo éxito. Una selección manual que falla informa el error, sin cambiar silenciosamente de backend.

Conversaciones, ajustes y modelos se conservan localmente. Cuando LiteRT-LM entrega el límite de contexto del modelo, LRR estima el presupuesto antes de reconstruir una conversación y verifica el uso real con `Conversation.getTokenCount()`, reservando espacio para la solicitud y la respuesta. Si el runtime no expone ese límite, LRR limita el contexto restaurado a los 40 mensajes más recientes y reporta errores de ejecución; el historial completo permanece guardado.

## Compilación local

Desde la raíz del proyecto:

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```

Para una compilación Release local, proporciona `LRR_KEYSTORE_PATH`, `LRR_KEYSTORE_PASSWORD`, `LRR_KEY_ALIAS` y `LRR_KEY_PASSWORD`. La firma de Debug la gestiona Android Gradle Plugin.

## GitHub Actions y firma Release

`.github/workflows/android.yml` se ejecuta en cada push y también puede iniciarse manualmente. Ejecuta las pruebas unitarias, compila ambos APK y publica los artefactos `lrr-debug-apk` y `lrr-release-apk`.

Para actualizaciones Release consistentes, configura estos GitHub Secrets con una clave permanente:

- `LRR_SIGNING_KEYSTORE_BASE64`
- `LRR_SIGNING_STORE_PASSWORD`
- `LRR_SIGNING_KEY_ALIAS`
- `LRR_SIGNING_KEY_PASSWORD`

Si no están configurados los cuatro, CI genera una clave temporal. Ese APK se puede instalar, pero no se podrá actualizar con APK firmados por otra clave.

## Validación de hardware

La compilación automatizada comprueba compilación y pruebas de software. La inicialización de GPU/CPU, el streaming y la memoria del modelo dependen del archivo y del dispositivo; deben verificarse en hardware Android con el modelo elegido. LRR no afirma haber probado un acelerador antes de que LiteRT-LM lo inicialice correctamente.

Documentación y API: [LiteRT-LM para Android](https://developers.google.com/edge/litert-lm/android) · [Repositorio oficial](https://github.com/google-ai-edge/LiteRT-LM/tree/v0.20.0).
