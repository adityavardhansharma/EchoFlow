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
    private val runtime = com.echoflow.bots.agent.BotRuntime.get(application)
    val working: StateFlow<Map<String, String>> = runtime.working
    val takeovers: StateFlow<Map<String, String?>> = runtime.takeovers

    private val settings = com.echoflow.data.SettingsRepository(application)
    private val _firecrawlKey = MutableStateFlow(settings.getSearchApiKeyDirect("firecrawl").isNotBlank())
    /** Whether a Firecrawl key is set; without one, reading and browsing run on Firecrawl's small free allowance. */
    val firecrawlKeySet: StateFlow<Boolean> = _firecrawlKey.asStateFlow()
    private val _keyCheck = MutableStateFlow<KeyCheck>(KeyCheck.Idle)
    val keyCheck: StateFlow<KeyCheck> = _keyCheck.asStateFlow()

    sealed interface KeyCheck {
        data object Idle : KeyCheck
        data object Checking : KeyCheck
        data class Rejected(val message: String) : KeyCheck
        data object Saved : KeyCheck
    }

    /** Tries [key] on a tiny page before saving it, so a typo is caught here, not mid-task. */
    fun saveFirecrawlKey(key: String) = viewModelScope.launch {
        _keyCheck.value = KeyCheck.Checking
        _keyCheck.value = try {
            com.echoflow.bots.web.FirecrawlWeb({ key.trim() }).read("https://example.com")
            settings.saveSearchApiKey("firecrawl", key.trim())
            _firecrawlKey.value = true
            _message.value = "Firecrawl key saved. Bots can read and browse at full speed."
            KeyCheck.Saved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KeyCheck.Rejected(e.message ?: "That key didn't work.")
        }
    }

    fun resetKeyCheck() { _keyCheck.value = KeyCheck.Idle }

    private val _message = MutableStateFlow<String?>(null)
    /** A one-off notice for the snackbar (save failed, computer deleted…). */
    val message: StateFlow<String?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }

    init { computer.refresh() }

    fun refreshComputer() = computer.refresh()

    fun save(bot: Bot, then: (Bot) -> Unit = {}) = launch { then(repository.save(bot)) }

    fun delete(botId: String) = launch { repository.delete(botId) }

    /** Opens [bot]'s own conversation, creating it the first time. */
    fun openDirect(bot: Bot, open: (String) -> Unit) = launch { open(repository.directChat(bot.id).id) }

    fun createAndOpen(bot: Bot, open: (String) -> Unit) = launch {
        val saved = repository.save(bot)
        open(repository.directChat(saved.id).id)
    }

    fun createGroup(title: String, botIds: List<String>, open: (String) -> Unit) = launch {
        open(repository.createGroup(botIds, title).id)
    }

    fun deleteChat(chatId: String) = launch {
        // Stop its run first, or the bot keeps working and writes into a chat that's gone.
        runtime.stopAndJoin(chatId)
        repository.deleteChat(chatId)
    }

    fun togglePin(bot: Bot) = launch {
        repository.save(bot.copy(pinned = !bot.pinned))
        _message.value = if (bot.pinned) "Unpinned ${bot.name}" else "Pinned ${bot.name} to the top"
    }

    fun connect(apiKey: String, region: String) = launch { computer.connect(apiKey, region) }
    fun connectDocker(user: String, token: String) = launch { computer.connectDocker(user, token) }
    fun pause() = launch { computer.pause() }
    fun resume() = launch { computer.resume() }
    fun disconnect(deleteComputer: Boolean) = launch {
        val cloud = computer.provider()?.kind?.label ?: "Your cloud"
        val done = computer.disconnect(deleteComputer)
        _message.value = when {
            !done -> (computer.state.value as? com.echoflow.bots.computer.ComputerState.Failed)?.message
                ?.let { "Couldn't ${if (deleteComputer) "delete" else "pause"} the computer: $it" }
                ?: "Couldn't disconnect. Try again."
            deleteComputer -> "Computer deleted. $cloud no longer bills for it."
            else -> "Disconnected. Your computer is paused in your $cloud account."
        }
    }
    fun setAutoPause(minutes: Int) = computer.setAutoPause(minutes)

    private fun launch(block: suspend () -> Unit) = viewModelScope.launch {
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { _message.value = e.message ?: "Something went wrong." }
    }
}
