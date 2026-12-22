package ai.antigem.data.agent.alphacode

import android.app.Application
import ai.antigem.data.agent.AgentChatBackend
import ai.antigem.data.agent.ChatSessionStore
import ai.antigem.data.agent.queue.PendingMessage
import ai.antigem.data.agent.queue.QueueDelivery
import ai.antigem.data.agent.queue.QueueTurn
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalTerminalManager
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * AlphaCode is an interactive terminal/TUI agent: it has no structured chat protocol for the bridge, so its "chat"
 * is a PTY tab in AntiGem's embedded terminal (see [LocalTerminalManager]) running the installed `alphacode` binary.
 *
 * This backend gives it the same presence as the other agents in the chat list, agent picker and status chip, and
 * opens/focuses its terminal tab whenever an AlphaCode chat is started or selected.
 */
class AlphaCodeChatBackend(
    private val application: Application,
    private val scope: CoroutineScope,
    private val store: ChatSessionStore,
    val manager: AlphaCodeManager = AlphaCodeManager(scope),
    /** Ensures the local terminal is set up; returns false when it is not ready (a toast was shown). */
    private val ensureTerminal: suspend () -> Boolean = { true },
    /** Brings the terminal page to the front after the PTY tab is ready. */
    private val onOpenTerminal: () -> Unit = {}
) : AgentChatBackend {

    override val kind = AgentKind.ALPHACODE

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    override val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()
    override val currentConversation: StateFlow<Conversation?> = store.currentConversation.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    override val isStreaming: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    override val queueTurn: StateFlow<QueueTurn?> = MutableStateFlow(null).asStateFlow()
    override val isLoadingConversation: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    override val conversationError: StateFlow<String?> = store.conversationError.asStateFlow()
    /** AlphaCode manages its own model inside the terminal. */
    val availableModels: StateFlow<List<AiModel>> = MutableStateFlow(emptyList()).asStateFlow()

    private var conversation: Conversation? = null

    fun start() = manager.refresh()
    fun stop() = Unit
    fun detach() = Unit
    override fun retryConnections() = manager.refresh()
    override fun onAppForegrounded() = manager.refresh()

    override fun startNewChat(draft: Conversation?) {
        val conv = (draft?.takeIf { it.agent == AgentKind.ALPHACODE } ?: conversation ?: Conversation(
            title = "AlphaCode",
            agent = AgentKind.ALPHACODE
        )).copy(agent = AgentKind.ALPHACODE)
        conversation = conv
        _conversations.value = listOf(conv)
        store.currentConversation.value = conv
        _messages.value = emptyList()
        openTerminal(newSession = true)
    }

    override fun selectConversation(id: String) {
        val conv = conversation?.takeIf { it.id == id } ?: Conversation(
            id = id,
            title = "AlphaCode",
            agent = AgentKind.ALPHACODE
        )
        conversation = conv
        _conversations.value = listOf(conv)
        store.currentConversation.value = conv
        _messages.value = emptyList()
        openTerminal(newSession = false)
    }

    /** Opens (or focuses) the AlphaCode PTY tab, then switches to the terminal page. */
    private fun openTerminal(newSession: Boolean) {
        scope.launch {
            if (!ensureTerminal()) return@launch
            val command = manager.launchCommand().getOrElse { e ->
                // Not installed yet: start the bridge install job (the status chip tracks its progress).
                manager.startCliJob("install")
                AppToastHelper.showToast(
                    e.message?.take(160) ?: "AlphaCode is not installed yet. Installing it now…",
                    ChatToastType.INFO
                )
                return@launch
            }
            withContext(Dispatchers.Main) {
                LocalTerminalManager.getOrCreateOrRestoreSessions(application)
                val existing = LocalTerminalManager.sessions.value.find {
                    it.initialTitle == "AlphaCode" || it.initialCommand?.contains("alphacode", ignoreCase = true) == true
                }
                if (!newSession && existing != null) {
                    LocalTerminalManager.selectSession(existing.id, application)
                } else {
                    val home = runCatching { LocalEnvironmentManager.getHomeDir(application).absolutePath }.getOrNull()
                    LocalTerminalManager.createNewSession(
                        application.applicationContext,
                        workingDir = home,
                        initialCommand = command,
                        sessionTitle = "AlphaCode"
                    )
                }
                onOpenTerminal()
            }
        }
    }

    override fun sendMessage(content: String, delivery: QueueDelivery?) {
        // A user typing on the AlphaCode chat screen is sent to the embedded terminal instead (chat happens there).
        if (content.isBlank()) return
        AppToastHelper.showToast("AlphaCode runs in the embedded terminal — type there to chat with it.", ChatToastType.INFO)
        openTerminal(newSession = false)
    }

    override fun stopStreaming() = Unit
    override fun interruptForQueue(turn: QueueTurn, message: PendingMessage): Boolean = false
    override fun deleteConversation(id: String) {
        if (conversation?.id == id) conversation = null
        _conversations.value = emptyList()
    }
    override fun forkConversation(id: String) = startNewChat()

    /** Transcripts live in the terminal's own scrollback; no structured messages are kept here. */
    suspend fun loadMessages(id: String): List<ChatMessage> = emptyList()
}
