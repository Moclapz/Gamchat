package com.gamchat.app

import android.app.Application
import android.content.Context
import com.gamchat.app.agent.AgentRepository
import com.gamchat.app.asr.PlatformAsrEngine
import com.gamchat.app.data.ConversationStore
import com.gamchat.app.data.SettingsStore
import com.gamchat.app.models.ModelRepository
import com.gamchat.app.tools.ApprovalManager
import com.gamchat.app.tools.DeviceTools
import com.gamchat.app.tools.ToolRegistry
import com.gamchat.app.tts.TtsRouter

class GamChatApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {

    val settings = SettingsStore(context)
    val conversations = ConversationStore(context)
    val models = ModelRepository(context)
    val approvals = ApprovalManager()

    private val deviceTools = DeviceTools(context)
    val tools = ToolRegistry(deviceTools, approvals)

    val agent = AgentRepository(settings, conversations, tools)
    val tts = TtsRouter(context, models)
    val asr = PlatformAsrEngine(context)
}
