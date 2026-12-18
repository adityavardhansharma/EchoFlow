package com.echoflow.bots.agent

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.echoflow.MainActivity
import com.echoflow.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Bots work while the person is elsewhere, so two moments are worth a buzz: a bot finished, and
 * a bot needs the person (an approval or the screen). Tapping opens that bot conversation.
 */
object BotNotifications {
    const val EXTRA_OPEN_BOT_CHAT = "open_bot_chat_id"
    private const val CHANNEL_DONE = "bot_replies"
    private const val CHANNEL_NEEDS_YOU = "bot_needs_you"

    private val _openRequest = MutableStateFlow<String?>(null)
    /** A bot chat a notification asked to open; navigation consumes it. */
    val openRequest: StateFlow<String?> = _openRequest.asStateFlow()

    fun readOpen(intent: Intent?) {
        val chatId = intent?.getStringExtra(EXTRA_OPEN_BOT_CHAT) ?: return
        // Consumed, so a rotation or process restore doesn't reopen the chat the person left.
        intent.removeExtra(EXTRA_OPEN_BOT_CHAT)
        _openRequest.value = chatId
    }

    fun consumeOpen() { _openRequest.value = null }

    fun appInForeground(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return am.runningAppProcesses.orEmpty().any {
            it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND && it.processName == context.packageName
        }
    }

    fun replied(context: Context, chatId: String, botName: String, text: String, visible: Boolean) {
        if (visible) return
        post(context, CHANNEL_DONE, chatId, botName, text.take(300), urgent = false)
    }

    fun needsYou(context: Context, chatId: String, botName: String, reason: String, visible: Boolean) {
        if (visible) return
        post(context, CHANNEL_NEEDS_YOU, chatId, "$botName needs you", reason.take(200), urgent = true)
    }

    private fun post(context: Context, channel: String, chatId: String, title: String, text: String, urgent: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_DONE, "Bot replies", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "When a bot finishes a task" })
            manager.createNotificationChannel(NotificationChannel(CHANNEL_NEEDS_YOU, "Bots needing you", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "When a bot needs an approval or your help at its screen" })
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_BOT_CHAT, chatId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, ("bot$chatId").hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.logo)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pending)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("bot$chatId").hashCode(), notification) }
    }
}
