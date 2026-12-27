package com.echoflow.kine.lang

/** Abstract syntax tree for a KINE motion composition. */
data class KineDocument(
    val stage: StageDecl = StageDecl(),
    val params: List<ParamDecl> = emptyList(),
    val palette: Map<String, Expr> = emptyMap(),
    val routes: List<RouteDecl> = emptyList(),
    val actors: List<ActorItem> = emptyList(),
    val choreo: List<ChoreoItem> = emptyList(),
    val handlers: List<InteractionHandler> = emptyList(),
)

data class StageDecl(
    val width: Double = 960.0,
    val height: Double = 540.0,
    val bpm: Double = 120.0,
    val fps: Double = 60.0,
    val duration: TimeExpr = TimeExpr.Seconds(6.0),
    val bg: Expr = Expr.ColorLit("#09090F"),
    val loop: Boolean = true,
    val grain: Double = 0.03,
    val vignette: Double = 0.28,
    val shutterDeg: Double = 180.0,
    val contrast: Double = 1.0,
    val saturation: Double = 1.0,
    val letterbox: Double = 0.0,
    val span: SourceSpan? = null,
)

data class ParamDecl(
    val name: String,
    val defaultValue: Expr,
    val min: Double? = null,
    val max: Double? = null,
    val label: String = name,
    val span: SourceSpan? = null,
)

data class RouteDecl(
    val name: String,
    val points: List<Pair<Expr, Expr>>,
    val smooth: Boolean = true,
    val closed: Boolean = false,
    val span: SourceSpan? = null,
)

sealed interface ActorItem {
    data class ActorDecl(
        val idExpr: Expr,
        val kind: String,
        val props: List<PropEntry> = emptyList(),
        val children: List<ActorItem> = emptyList(),
        val span: SourceSpan? = null,
    ) : ActorItem

    data class ForLoop(
        val varName: String,
        val start: Expr,
        val end: Expr,
        val body: List<ActorItem>,
        val span: SourceSpan? = null,
    ) : ActorItem
}

data class PropEntry(
    val key: String,
    val values: List<Expr>,
    val named: Map<String, Expr> = emptyMap(),
    val span: SourceSpan? = null,
)

/** Time expression supporting seconds, ms, beats, bars, frames, or numeric expressions. */
sealed interface TimeExpr {
    data class Seconds(val value: Double) : TimeExpr
    data class Beats(val value: Double) : TimeExpr
    data class Bars(val value: Double) : TimeExpr
    data class Frames(val value: Double) : TimeExpr
    data class Dynamic(val expr: Expr, val unit: String = "s") : TimeExpr
}

sealed interface CurveExpr {
    data class EaseName(val name: String) : CurveExpr
    data class Bezier(val x1: Double, val y1: Double, val x2: Double, val y2: Double) : CurveExpr
    data class SpringName(val name: String) : CurveExpr
    data class SpringCustom(val duration: Double, val bounce: Double) : CurveExpr
    data object Step : CurveExpr
}

sealed interface ChoreoItem {
    /** `at <time> { ... }` */
    data class AtBlock(
        val time: TimeExpr,
        val statements: List<ChoreoStmt>,
        val span: SourceSpan? = null,
    ) : ChoreoItem

    /** `sequence [at <time>] { ... }` — advances an internal time cursor automatically. */
    data class SequenceBlock(
        val startTime: TimeExpr?,
        val statements: List<ChoreoStmt>,
        val span: SourceSpan? = null,
    ) : ChoreoItem

    /** Top-level `for i in a..b { ... }` inside `choreo`. */
    data class ForChoreo(
        val varName: String,
        val start: Expr,
        val end: Expr,
        val items: List<ChoreoItem>,
        val span: SourceSpan? = null,
    ) : ChoreoItem
}

sealed interface ChoreoStmt {
    /** `actor.prop -> value [relative] [over dur] [ease/spring ...] [trail 0.35]` */
    data class Animate(
        val actorSelector: Expr,
        val property: String,
        val target: Expr,
        val relative: Boolean = false,
        val duration: TimeExpr? = null,
        val curve: CurveExpr? = null,
        val trail: Double = 0.0,
        val span: SourceSpan? = null,
    ) : ChoreoStmt

    /** `actor.follow route_name [from 0] [to 1] [over dur] [ease/spring ...] [orient auto]` */
    data class FollowRoute(
        val actorSelector: Expr,
        val routeName: String,
        val fromU: Double = 0.0,
        val toU: Double = 1.0,
        val duration: TimeExpr? = null,
        val curve: CurveExpr? = null,
        val orientAuto: Boolean = false,
        val span: SourceSpan? = null,
    ) : ChoreoStmt

    /** `actor.pulse(x, y, strength)` — triggers an ink-water / ripple impulse at current time. */
    data class Pulse(
        val actorSelector: Expr,
        val x: Expr,
        val y: Expr,
        val strength: Expr = Expr.Num(1.0),
        val span: SourceSpan? = null,
    ) : ChoreoStmt

    /** `camera pan|push|zoom|roll|reset|shake ...` */
    data class CameraAction(
        val action: String, // pan, push, zoom, roll, reset, shake
        val x: Expr? = null,
        val y: Expr? = null,
        val zoom: Expr? = null,
        val roll: Expr? = null,
        val intensity: Expr? = null,
        val duration: TimeExpr? = null,
        val curve: CurveExpr? = null,
        val span: SourceSpan? = null,
    ) : ChoreoStmt

    /** `foley "whoosh" [gain 0.7] [pitch 1.1]` */
    data class Foley(
        val sound: String,
        val gain: Expr = Expr.Num(0.75),
        val pitch: Expr = Expr.Num(1.0),
        val span: SourceSpan? = null,
    ) : ChoreoStmt

    /** `wait 0.4s` (inside `sequence` or `at` to shift local offset). */
    data class Wait(val duration: TimeExpr, val span: SourceSpan? = null) : ChoreoStmt

    /** `stagger "pill_*" by 90ms { prop -> ... }` */
    data class Stagger(
        val selector: Expr,
        val step: TimeExpr,
        val statements: List<ChoreoStmt>,
        val span: SourceSpan? = null,
    ) : ChoreoStmt

    /** `for i in 0..4 { ... }` inside a choreo block. */
    data class ForStmt(
        val varName: String,
        val start: Expr,
        val end: Expr,
        val statements: List<ChoreoStmt>,
        val span: SourceSpan? = null,
    ) : ChoreoStmt
}

data class InteractionHandler(
    val event: String, // "tap", "drag", "release"
    val xParam: String = "x",
    val yParam: String = "y",
    val statements: List<ChoreoStmt>,
    val span: SourceSpan? = null,
)

sealed interface Expr {
    data class Num(val value: Double, val unit: String = "") : Expr
    data class Str(val value: String) : Expr
    data class ColorLit(val hex: String) : Expr
    data class BoolLit(val value: Boolean) : Expr
    data class Ident(val name: String) : Expr
    data class VarRef(val name: String) : Expr
    data class VecLit(val x: Expr, val y: Expr) : Expr
    data class ListLit(val items: List<Expr>) : Expr
    data class Unary(val op: String, val operand: Expr) : Expr
    data class Binary(val op: String, val left: Expr, val right: Expr) : Expr
    data class Call(val name: String, val args: List<Expr>) : Expr
}
