package com.echoflow.kine.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.echoflow.kine.core.KineColor
import com.echoflow.kine.runtime.ParamValue
import com.echoflow.ui.components.MarkdownBlockExtension
import com.echoflow.ui.components.MarkdownExtensionBlock
import com.echoflow.weave.compose.render.RenderCtx
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WValue

/**
 * Renders standalone ```kine fenced code blocks directly in EchoFlow chat replies
 * as live 120fps interactive cinema stages.
 */
class KineMarkdownExtension : MarkdownBlockExtension {
    override fun countsTowardLimit(block: MarkdownExtensionBlock): Boolean = false

    @Composable
    override fun Render(block: MarkdownExtensionBlock, modifier: Modifier) {
        val headerTitle = remember(block.info) {
            val rest = block.info.trim().removePrefix("kine").trim()
            rest.ifEmpty { "KINE Motion" }
        }
        KinePlayer(
            source = block.body,
            title = headerTitle,
            streaming = !block.complete,
            showControls = true,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
        )
    }
}

/**
 * Weave `Kine(...)` component renderer so any Weave interactive app can embed a full KINE
 * motion composition and drive its `param`s live from Weave `$state`, sliders, knobs, or AI.
 */
object KineWeaveComponent {
    @Composable
    fun KineR(node: WNode, ctx: RenderCtx, modifier: Modifier) {
        val source = (node.args["source"] as? WStr)?.v ?: ""
        val title = (node.args["title"] as? WStr)?.v
        val controls = (node.args["controls"] as? WBool)?.v ?: true
        val paramsRec = node.args["params"] as? WRec
        val externalParams = remember(paramsRec) {
            buildMap<String, ParamValue> {
                paramsRec?.fields?.forEach { (k, v) ->
                    toParamValue(v)?.let { put(k, it) }
                }
            }
        }
        val visible = ctx.controller.visibleFraction > 0.05f
        KinePlayer(
            source = source,
            title = title,
            externalParams = externalParams,
            showControls = controls,
            isVisible = visible,
            modifier = modifier,
        )
    }

    private fun toParamValue(v: WValue): ParamValue? = when (v) {
        is WNum -> ParamValue.Number(v.v)
        is WStr -> {
            val c = KineColor.parse(v.v)
            if (c != null && v.v.trim().startsWith("#")) ParamValue.Color(c) else ParamValue.Text(v.v)
        }
        is WBool -> ParamValue.Number(if (v.v) 1.0 else 0.0)
        else -> null
    }
}
