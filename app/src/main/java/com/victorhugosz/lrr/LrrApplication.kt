package com.victorhugosz.lrr

import android.app.Application
import com.victorhugosz.lrr.chat.ChatAttachmentStore
import com.victorhugosz.lrr.engine.LiteRtEngineManager
import com.victorhugosz.lrr.models.ModelImporter
import com.victorhugosz.lrr.storage.LocalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LrrApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.applicationScope.launch { container.store.load() }
    }
}

class AppContainer(application: Application) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val store = LocalStore(application)
    val modelImporter = ModelImporter(application)
    val attachmentStore = ChatAttachmentStore(application)
    val engineManager = LiteRtEngineManager(application, modelImporter, attachmentStore)
}
