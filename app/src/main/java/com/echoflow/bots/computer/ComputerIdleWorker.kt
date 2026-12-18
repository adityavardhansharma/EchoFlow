package com.echoflow.bots.computer

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Pauses the bot computer after a stretch with no bot activity, so a forgotten computer costs
 * disk only (≈$0.005/h on Nirvana instead of ≈$0.09/h). Runs even when the app is closed;
 * [ComputerManager.touch] keeps pushing it back while bots work.
 */
class ComputerIdleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { ComputerManager.get(applicationContext).pauseIfIdle() }
        return Result.success()
    }

    companion object {
        const val NAME = "bot-computer-idle-pause"
    }
}
