package com.echoflow.ui.screens.bots

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.echoflow.bots.Bot
import com.echoflow.bots.BotChat
import com.echoflow.bots.BotMessage
import com.echoflow.bots.agent.ApprovalDecision
import com.echoflow.bots.agent.BotRuntime
import com.echoflow.bots.web.BotBrowsers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One bot conversation; the work itself runs in [BotRuntime] so it outlives this screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class BotChatViewModel(application: Application, val chatId: String) : AndroidViewModel(application) {
    private val runtime = BotRuntime.get(application)
    private val repository = runtime.repository

    val chat: StateFlow<BotChat?> = repository.chats.observe(chatId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val messages: StateFlow<List<BotMessage>> = repository.messages.observe(chatId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val members: StateFlow<List<Bot>> = chat.flatMapLatest { c ->
        if (c == null) flowOf(emptyList())
        else combine(c.botIds.map { repository.bots.observe(it) }.ifEmpty { listOf(flowOf(null)) }) { it.filterNotNull() }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val working: StateFlow<Map<String, String>> = runtime.working
    val busyChats: StateFlow<Set<String>> = runtime.busyChats
    val takeovers: StateFlow<Map<String, String?>> = runtime.takeovers
    /** This conversation's cloud browser while it's open. */
    val browser: StateFlow<BotBrowsers.Live?> = runtime.browsers.live.map { it[chatId] }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val browserInFlight: StateFlow<Boolean> = runtime.browsers.inFlight.map { chatId in it }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val browserAsks: StateFlow<Set<String>> = runtime.browserAsks

    fun onVisible(visible: Boolean) {
        runtime.visibleChatId = if (visible) chatId else runtime.visibleChatId?.takeIf { it != chatId }
        if (visible) viewModelScope.launch { repository.chats.markRead(chatId) }
    }

    fun send(text: String): Boolean = runtime.send(chatId, text)
    fun stop() = runtime.stop(chatId)
    fun decide(messageId: String, decision: ApprovalDecision) = runtime.decide(messageId, decision)
    fun takeOver(botId: String) = runtime.takeOver(botId)
    fun handBack(botId: String) = runtime.handBack(botId)
    fun isBusy() = runtime.isBusy(chatId)
    fun closeBrowser() = viewModelScope.launch { runtime.closeBrowser(chatId) }
    fun onBrowserViewing(viewing: Boolean) {
        if (viewing) runtime.browsers.holdOpen(chatId)
        else runtime.browsers.releaseOpen(chatId, scheduleClose = !runtime.isBusy(chatId))
    }

    fun clear() = viewModelScope.launch {
        // Wait for the stopped run's last save, or it would bring the cleared reply back.
        runtime.stopAndJoin(chatId)
        repository.messages.deleteChat(chatId)
        repository.chats.touch(chatId, "", unread = false)
    }

    override fun onCleared() {
        onVisible(false)
        super.onCleared()
    }
}
