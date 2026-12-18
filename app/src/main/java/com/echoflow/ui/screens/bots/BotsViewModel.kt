package com.echoflow.ui.screens.bots

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.echoflow.bots.Bot
import com.echoflow.bots.BotChat
import com.echoflow.bots.BotRepository
import com.echoflow.bots.computer.ComputerManager
import com.echoflow.bots.computer.ComputerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** State and actions for the Bots hub, its editor and the computer page. */
class BotsViewModel(application: Application) : AndroidViewModel(application) {
    val repository = BotRepository(application)
    val computer = ComputerManager.get(application)

    val bots: StateFlow<List<Bot>?> = repository.observeBots().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val chats: StateFlow<List<BotChat>> = repository.observeChats().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val computerState: StateFlow<ComputerState> = computer.state

    private val _message = MutableStateFlow<String?>(null)
    /** A one-off notice for the snackbar (save failed, computer deleted…). */
    val message: StateFlow<String?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }

    init { computer.refresh() }

    fun refreshComputer() = computer.refresh()

    fun save(bot: Bot, then: (Bot) -> Unit = {}) = launch { then(repository.save(bot)) }

    fun delete(botId: String) = launch { repository.delete(botId) }

    fun togglePin(bot: Bot) = launch { repository.save(bot.copy(pinned = !bot.pinned)) }

    fun connect(apiKey: String, region: String) = launch { computer.connect(apiKey, region) }
    fun pause() = launch { computer.pause() }
    fun resume() = launch { computer.resume() }
    fun disconnect(deleteComputer: Boolean) = launch {
        computer.disconnect(deleteComputer)
        _message.value = if (deleteComputer) "Computer deleted. Nirvana no longer bills for it." else "Disconnected."
    }
    fun setAutoPause(minutes: Int) = computer.setAutoPause(minutes)

    private fun launch(block: suspend () -> Unit) = viewModelScope.launch {
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { _message.value = e.message ?: "Something went wrong." }
    }
}
