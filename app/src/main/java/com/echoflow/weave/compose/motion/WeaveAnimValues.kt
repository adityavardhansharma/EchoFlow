package com.echoflow.weave.compose.motion

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.echoflow.ui.theme.rememberReducedMotion
import com.echoflow.weave.compose.render.num
import com.echoflow.weave.core.eval.AnimSpec
import com.echoflow.weave.core.eval.WNode

/**
 * Resolves `spring(v, kind)` and `tween(v, motion)` metadata ([WNode.anims]) into real Compose
 * physics and duration specs (04 §1.8, §13.1), honouring system reduced motion.
 */
object WeaveAnimValues {

    fun floatSpec(anim: AnimSpec?, reducedMotion: Boolean): AnimationSpec<Float> {
        if (anim == null || reducedMotion) return snap()
        return when (anim.kind) {
            "spring" -> when (anim.preset) {
                "bouncy" -> spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                "stiff" -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                "snappy" -> spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
                else -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
            }
            "tween" -> when (anim.preset) {
                "fast" -> tween(durationMillis = 180, easing = FastOutSlowInEasing)
                "slow" -> tween(durationMillis = 560, easing = FastOutSlowInEasing)
                else -> tween(durationMillis = 320, easing = FastOutSlowInEasing)
            }
            else -> snap()
        }
    }

    fun colorSpec(anim: AnimSpec?, reducedMotion: Boolean): AnimationSpec<Color> {
        if (anim == null || reducedMotion) return snap()
        return when (anim.kind) {
            "spring" -> when (anim.preset) {
                "bouncy" -> spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                "stiff" -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                else -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
            }
            "tween" -> when (anim.preset) {
                "fast" -> tween(durationMillis = 180, easing = FastOutSlowInEasing)
                "slow" -> tween(durationMillis = 560, easing = FastOutSlowInEasing)
                else -> tween(durationMillis = 320, easing = FastOutSlowInEasing)
            }
            else -> snap()
        }
    }

    @Composable
    fun animatedDouble(node: WNode, param: String, default: Double = 0.0): Double {
        val target = (node.num(param) ?: default).toFloat()
        val anim = node.anims[param] ?: return target.toDouble()
        val reduced = rememberReducedMotion()
        val value by animateFloatAsState(target, floatSpec(anim, reduced), label = "weave-$param")
        return value.toDouble()
    }

    @Composable
    fun animatedColor(node: WNode, param: String, target: Color?): Color? {
        if (target == null) return null
        val anim = node.anims[param] ?: return target
        val reduced = rememberReducedMotion()
        val value by animateColorAsState(target, colorSpec(anim, reduced), label = "weave-color-$param")
        return value
    }

    /**
     * Resolves all `spring(...)` / `tween(...)` numeric arguments on a Canvas mark tree inside
     * composition so `DrawScope` receives live animated coordinates at 60/120fps.
     */
    @Composable
    fun resolveAnimatedNumbers(node: WNode): Map<String, Double> {
        if (node.anims.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Double>(node.anims.size)
        for ((param, _) in node.anims) {
            if (node.num(param) != null) {
                androidx.compose.runtime.key(param) {
                    out[param] = animatedDouble(node, param, node.num(param) ?: 0.0)
                }
            }
        }
        return out
    }
}
