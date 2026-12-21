package com.echoflow.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.echoflow.ui.CustomProviderModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConiferProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private val config = SettingsRepository(context).getCustomProviderConfigDirect().copy(
        cloudApisEnabled = true,
        coniferEnabled = true,
        coniferApiKey = "sk-cg-key",
        coniferModel = "auto",
        coniferSelectedModels = "auto\nclaude-haiku-5-5",
    )

    private fun adapted(model: String, baseUrl: String = CustomProviderConfig.CONIFER_BASE_URL): Set<String> {
        val payload = mutableMapOf<String, Any>("temperature" to 0.7f, "top_p" to 0.9f, "max_tokens" to 512)
        CustomProviderCapabilities.adaptConiferParams(payload, baseUrl, model)
        return payload.keys.toSet()
    }

    @Test fun `selected Conifer models surface once and hide when switched off`() {
        val entries = CustomProviderModelCatalog.entries(config)
        assertEquals(listOf("custom/conifer/auto", "custom/conifer/claude-haiku-5-5"), entries.map { it.id })
        assertTrue(entries.all { it.group == "Conifer Gateway" && !it.isLocalLike })
        assertTrue(CustomProviderModelCatalog.entries(config.copy(coniferEnabled = false)).isEmpty())
        assertTrue(CustomProviderModelCatalog.entries(config.copy(cloudApisEnabled = false)).isEmpty())
    }

    @Test fun `settings round trip through a recreated repository`() {
        SettingsRepository(context).saveCustomProviderConfig(config.copy(coniferApiKey = "  sk-cg-key  "))
        val restored = SettingsRepository(context).getCustomProviderConfigDirect()
        assertTrue(restored.coniferEnabled)
        assertEquals("sk-cg-key", restored.coniferApiKey)
        assertEquals("auto", restored.coniferModel)
        assertEquals("auto\nclaude-haiku-5-5", restored.coniferSelectedModels)
    }

    @Test fun `params a lab rejects are adapted only on the Conifer host`() {
        val all = setOf("temperature", "top_p", "max_tokens")
        assertEquals(setOf("max_completion_tokens"), adapted("gpt-6-sol"))
        assertEquals(setOf("max_completion_tokens"), adapted("openai/gpt-5.4"))
        assertEquals(setOf("max_completion_tokens"), adapted("auto"))
        assertEquals(setOf("max_completion_tokens"), adapted("custom-router-mine"))
        assertEquals(setOf("max_tokens"), adapted("claude-haiku-5-5"))
        assertEquals(all, adapted("claude-sonnet-4-6"))
        assertEquals(all, adapted("gpt-4.1"))
        assertEquals(all, adapted("gpt-oss-120b"))
        assertEquals(all, adapted("gpt-6-sol", "http://localhost:1234/v1"))
    }

    @Test fun `catalog marks embedding and decision models as non-chat`() {
        val body = """{"models":[{"id":"claude-haiku-5-5","output":["text"]},{"id":"bge-m3","output":[]},{"id":"jev-1.14","output":[]}]}"""
        assertEquals(setOf("bge-m3", "jev-1.14"), ProviderHttpSupport.parseConiferNonChatIds(body))
        assertTrue(ProviderHttpSupport.parseConiferNonChatIds("not json").isEmpty())
    }
}
