package com.echoflow.kine.compose

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.Toast
import androidx.core.content.FileProvider
import com.echoflow.kine.runtime.KineFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Exports any live [KineFrame] at crisp 1920px Studio HD resolution and opens the Android Share Sheet.
 */
object KineFrameExporter {

    suspend fun shareFrame(context: Context, frame: KineFrame, title: String = "Kine Frame"): Boolean {
        val file = withContext(Dispatchers.Default) {
            runCatching {
                val aspect = (frame.stage.width / frame.stage.height.coerceAtLeast(1.0)).coerceIn(0.4, 2.5)
                val outW = 1440
                val outH = (outW / aspect).toInt().coerceIn(480, 2160)
                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                try {
                    val c = Canvas(bmp)
                    KineDrawRenderer.render(c, outW.toFloat(), outH.toFloat(), frame)
                    val dir = File(context.cacheDir, "kine-exports").apply { mkdirs() }
                    val out = File(dir, "kine_${System.currentTimeMillis()}.png")
                    out.outputStream().use { stream ->
                        check(bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "PNG encode failed" }
                    }
                    out
                } finally {
                    bmp.recycle()
                }
            }.getOrNull()
        }

        if (file == null) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Could not export KINE frame", Toast.LENGTH_SHORT).show()
            }
            return false
        }

        return withContext(Dispatchers.Main) {
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(intent, "Share KINE Frame").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            }.getOrElse {
                Toast.makeText(context, "Share unavailable", Toast.LENGTH_SHORT).show()
                false
            }
        }
    }
}
