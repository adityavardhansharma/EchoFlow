package com.echoflow.ui.components

/** Short, human label for an OpenRouter model id, e.g. "anthropic/claude-opus-4.8" → "claude-opus-4.8". */
internal fun shortModel(id: String): String = id.substringAfterLast('/').ifBlank { id }
