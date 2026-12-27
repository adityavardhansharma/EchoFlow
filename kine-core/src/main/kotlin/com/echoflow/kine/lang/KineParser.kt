package com.echoflow.kine.lang

/**
 * Recursive-descent parser for the KINE motion language.
 *
 * Designed for resilience & expressiveness: supports both concise keyword syntax (`at (480, 270)`)
 * and colon-style syntax (`at: (480, 270)`), optional commas, unit literals, math expressions,
 * `for` loops, `stagger`, `sequence`, `route`, `palette`, `param`, and interactive `on tap/drag`.
 */
class KineParser private constructor(
    private val tokens: List<Token>,
    private val diagnostics: MutableList<KineDiagnostic>,
) {
    private var pos = 0

    private fun cur(): Token = tokens.getOrElse(pos) { tokens.last() }
    private fun peek(offset: Int = 1): Token = tokens.getOrElse(pos + offset) { tokens.last() }
    private fun atEnd(): Boolean = cur().kind == TokenKind.EOF

    private fun advance(): Token {
        val t = cur()
        if (!atEnd()) pos++
        return t
    }

    private fun skipNewlines() {
        while (cur().kind == TokenKind.NEWLINE) advance()
    }

    private fun skipSeparators() {
        while (cur().kind == TokenKind.NEWLINE || cur().kind == TokenKind.COMMA) advance()
    }

    private fun match(kind: TokenKind): Boolean {
        if (cur().kind == kind) {
            advance()
            return true
        }
        return false
    }

    private fun matchIdent(vararg names: String): String? {
        if (cur().kind == TokenKind.IDENT) {
            val lower = cur().text.lowercase()
            if (names.any { it.equals(lower, ignoreCase = true) }) {
                return advance().text
            }
        }
        return null
    }

    private fun checkIdent(vararg names: String): Boolean {
        if (cur().kind != TokenKind.IDENT) return false
        return names.any { it.equals(cur().text, ignoreCase = true) }
    }

    private fun error(code: String, msg: String, span: SourceSpan = cur().span) {
        diagnostics += KineDiagnostic(KineDiagnostic.Severity.ERROR, code, msg, span)
    }

    private fun parseDocument(): KineDocument {
        var stage = StageDecl()
        val params = ArrayList<ParamDecl>()
        val palette = LinkedHashMap<String, Expr>()
        val routes = ArrayList<RouteDecl>()
        val actors = ArrayList<ActorItem>()
        val choreo = ArrayList<ChoreoItem>()
        val handlers = ArrayList<InteractionHandler>()

        skipNewlines()
        while (!atEnd()) {
            val sp = cur().span
            when {
                checkIdent("stage", "scene", "canvas") -> {
                    stage = parseStage()
                }
                checkIdent("param", "input") -> {
                    params += parseParam()
                }
                checkIdent("palette", "colors", "theme") -> {
                    palette.putAll(parsePalette())
                }
                checkIdent("route", "path") -> {
                    routes += parseRoute()
                }
                checkIdent("actor", "layer", "node", "for") -> {
                    actors += parseActorItem()
                }
                checkIdent("choreo", "timeline", "motion", "animate") -> {
                    val (items, h) = parseChoreoBlock()
                    choreo += items
                    handlers += h
                }
                checkIdent("on") -> {
                    handlers += parseInteractionHandler()
                }
                checkIdent("at", "sequence") -> {
                    // Allow top-level `at` / `sequence` even without `choreo { ... }` wrapper
                    parseChoreoItem()?.let { choreo += it }
                }
                else -> {
                    error("unexpected_top_level", "Unexpected token '${cur().text}' at top level", sp)
                    advance()
                }
            }
            skipNewlines()
        }
        return KineDocument(stage, params, palette, routes, actors, choreo, handlers)
    }

    private fun parseStage(): StageDecl {
        val sp = advance().span // stage
        var w = 960.0
        var h = 540.0
        var bpm = 120.0
        var fps = 60.0
        var dur: TimeExpr = TimeExpr.Seconds(6.0)
        var bg: Expr = Expr.ColorLit("#09090F")
        var loop = true
        var grain = 0.03
        var vignette = 0.28
        var shutterDeg = 180.0
        var contrast = 1.0
        var saturation = 1.0
        var letterbox = 0.0

        // Parse header tokens until '{' or newline
        while (!atEnd() && cur().kind != TokenKind.LBRACE && cur().kind != TokenKind.NEWLINE) {
            when {
                cur().kind == TokenKind.NUMBER && peek(1).kind == TokenKind.COLON && peek(2).kind == TokenKind.NUMBER -> {
                    // Aspect ratio like 16:9, 4:3, 9:16, 1:1
                    val aw = advance().text.toDoubleOrNull() ?: 16.0
                    advance() // :
                    val ah = advance().text.toDoubleOrNull() ?: 9.0
                    if (aw >= ah) {
                        w = 960.0
                        h = (960.0 * (ah / aw)).coerceIn(240.0, 1440.0)
                    } else {
                        h = 960.0
                        w = (960.0 * (aw / ah)).coerceIn(240.0, 1440.0)
                    }
                }
                cur().kind == TokenKind.NUMBER && peek(1).kind == TokenKind.IDENT && peek(1).text.equals("x", true) && peek(2).kind == TokenKind.NUMBER -> {
                    w = advance().text.toDoubleOrNull() ?: 960.0
                    advance() // x
                    h = advance().text.toDoubleOrNull() ?: 540.0
                }
                cur().kind == TokenKind.AT -> {
                    advance()
                    if (cur().kind == TokenKind.NUMBER) {
                        val tok = advance()
                        val v = tok.text.toDoubleOrNull() ?: 120.0
                        when (tok.unit) {
                            "fps" -> fps = v
                            else -> bpm = v
                        }
                    }
                }
                cur().kind == TokenKind.NUMBER && cur().unit == "bpm" -> {
                    bpm = advance().text.toDoubleOrNull() ?: 120.0
                }
                cur().kind == TokenKind.NUMBER && cur().unit == "fps" -> {
                    fps = advance().text.toDoubleOrNull() ?: 60.0
                }
                checkIdent("dur", "duration") -> {
                    advance(); match(TokenKind.COLON)
                    dur = parseTimeExpr()
                }
                checkIdent("bpm") -> {
                    advance(); match(TokenKind.COLON)
                    bpm = parseNumberLiteral(120.0)
                }
                checkIdent("fps") -> {
                    advance(); match(TokenKind.COLON)
                    fps = parseNumberLiteral(60.0)
                }
                checkIdent("bg", "background") -> {
                    advance(); match(TokenKind.COLON)
                    bg = parseExpr()
                }
                checkIdent("loop") -> {
                    advance()
                    loop = if (checkIdent("false", "off")) { advance(); false }
                    else if (checkIdent("true", "on")) { advance(); true }
                    else true
                }
                checkIdent("once", "noloop") -> {
                    advance(); loop = false
                }
                cur().kind == TokenKind.NUMBER && (cur().unit == "s" || cur().unit == "ms" || cur().unit == "b" || cur().unit == "bar") -> {
                    dur = parseTimeExpr()
                }
                else -> advance()
            }
        }

        if (match(TokenKind.LBRACE)) {
            skipNewlines()
            while (!atEnd() && cur().kind != TokenKind.RBRACE) {
                when {
                    checkIdent("size") -> {
                        advance(); match(TokenKind.COLON)
                        val p = parseExpr()
                        if (p is Expr.VecLit) {
                            w = evalConstNum(p.x, w)
                            h = evalConstNum(p.y, h)
                        }
                    }
                    checkIdent("bpm") -> { advance(); match(TokenKind.COLON); bpm = parseNumberLiteral(bpm) }
                    checkIdent("fps") -> { advance(); match(TokenKind.COLON); fps = parseNumberLiteral(fps) }
                    checkIdent("dur", "duration") -> { advance(); match(TokenKind.COLON); dur = parseTimeExpr() }
                    checkIdent("bg", "background") -> { advance(); match(TokenKind.COLON); bg = parseExpr() }
                    checkIdent("loop") -> {
                        advance(); match(TokenKind.COLON)
                        loop = if (checkIdent("false", "off")) { advance(); false } else { matchIdent("true", "on"); true }
                    }
                    checkIdent("grain") -> { advance(); match(TokenKind.COLON); grain = parseNumberLiteral(grain) }
                    checkIdent("vignette") -> { advance(); match(TokenKind.COLON); vignette = parseNumberLiteral(vignette) }
                    checkIdent("shutter") -> { advance(); match(TokenKind.COLON); shutterDeg = parseNumberLiteral(shutterDeg) }
                    checkIdent("letterbox") -> { advance(); match(TokenKind.COLON); letterbox = parseNumberLiteral(letterbox) }
                    checkIdent("contrast") -> { advance(); match(TokenKind.COLON); contrast = parseNumberLiteral(contrast) }
                    checkIdent("saturation") -> { advance(); match(TokenKind.COLON); saturation = parseNumberLiteral(saturation) }
                    checkIdent("grade") -> {
                        advance()
                        while (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) {
                            when {
                                checkIdent("contrast") -> { advance(); match(TokenKind.COLON); contrast = parseNumberLiteral(contrast) }
                                checkIdent("saturation") -> { advance(); match(TokenKind.COLON); saturation = parseNumberLiteral(saturation) }
                                else -> advance()
                            }
                        }
                    }
                    else -> advance()
                }
                skipSeparators()
            }
            match(TokenKind.RBRACE)
        }

        return StageDecl(w, h, bpm, fps, dur, bg, loop, grain, vignette, shutterDeg, contrast, saturation, letterbox, sp)
    }

    private fun parseParam(): ParamDecl {
        val sp = advance().span // param
        val name = if (cur().kind == TokenKind.IDENT) advance().text else {
            error("expected_param_name", "Expected parameter name")
            "param"
        }
        match(TokenKind.EQUALS) || match(TokenKind.COLON)
        val defaultExpr = parseExpr()
        var minV: Double? = null
        var maxV: Double? = null
        var label = name

        if (match(TokenKind.LPAREN)) {
            minV = evalConstNum(parseExpr(), 0.0)
            if (match(TokenKind.DOTDOT) || match(TokenKind.COMMA)) {
                maxV = evalConstNum(parseExpr(), 1.0)
            }
            match(TokenKind.RPAREN)
        }
        if (cur().kind == TokenKind.STRING) {
            label = advance().text
        }
        return ParamDecl(name, defaultExpr, minV, maxV, label, sp)
    }

    private fun parsePalette(): Map<String, Expr> {
        advance() // palette
        val map = LinkedHashMap<String, Expr>()
        if (!match(TokenKind.LBRACE)) {
            error("expected_lbrace", "Expected '{' after palette")
            return map
        }
        skipSeparators()
        while (!atEnd() && cur().kind != TokenKind.RBRACE) {
            if (cur().kind == TokenKind.IDENT) {
                val key = advance().text
                match(TokenKind.EQUALS) || match(TokenKind.COLON)
                map[key] = parseExpr()
            } else {
                advance()
            }
            skipSeparators()
        }
        match(TokenKind.RBRACE)
        return map
    }

    private fun parseRoute(): RouteDecl {
        val sp = advance().span // route
        val name = if (cur().kind == TokenKind.IDENT || cur().kind == TokenKind.STRING) advance().text else "route"
        val points = ArrayList<Pair<Expr, Expr>>()
        var smooth = true
        var closed = false

        if (match(TokenKind.LBRACE)) {
            skipSeparators()
            while (!atEnd() && cur().kind != TokenKind.RBRACE) {
                when {
                    checkIdent("from", "to", "via") -> { advance() }
                    checkIdent("smooth", "bezier", "curve") -> { advance(); smooth = true }
                    checkIdent("linear", "sharp", "straight") -> { advance(); smooth = false }
                    checkIdent("closed", "loop") -> { advance(); closed = true }
                    cur().kind == TokenKind.ARROW -> { advance() }
                    cur().kind == TokenKind.LPAREN -> {
                        val v = parseExpr()
                        if (v is Expr.VecLit) points += (v.x to v.y)
                    }
                    else -> advance()
                }
                skipSeparators()
            }
            match(TokenKind.RBRACE)
        }
        return RouteDecl(name, points, smooth, closed, sp)
    }

    private fun parseActorItem(): ActorItem {
        if (checkIdent("for")) {
            val sp = advance().span
            val vName = if (cur().kind == TokenKind.IDENT) advance().text else "i"
            matchIdent("in")
            val start = parseExpr()
            match(TokenKind.DOTDOT)
            val end = parseExpr()
            val body = ArrayList<ActorItem>()
            if (match(TokenKind.LBRACE)) {
                skipNewlines()
                while (!atEnd() && cur().kind != TokenKind.RBRACE) {
                    if (checkIdent("actor", "layer", "node", "for")) {
                        body += parseActorItem()
                    } else {
                        advance()
                    }
                    skipNewlines()
                }
                match(TokenKind.RBRACE)
            }
            return ActorItem.ForLoop(vName, start, end, body, sp)
        }

        val sp = advance().span // actor
        val idExpr: Expr = when (cur().kind) {
            TokenKind.STRING -> Expr.Str(advance().text)
            TokenKind.IDENT -> Expr.Str(advance().text)
            else -> {
                error("expected_actor_id", "Expected actor name")
                Expr.Str("actor_${sp.line}")
            }
        }
        match(TokenKind.COLON)
        val kind = if (cur().kind == TokenKind.IDENT) advance().text.lowercase() else "morph"

        val props = ArrayList<PropEntry>()
        val children = ArrayList<ActorItem>()

        if (match(TokenKind.LBRACE)) {
            skipNewlines()
            while (!atEnd() && cur().kind != TokenKind.RBRACE) {
                if (checkIdent("actor", "layer", "node", "for")) {
                    children += parseActorItem()
                } else if (cur().kind == TokenKind.IDENT) {
                    props += parsePropLine()
                } else {
                    advance()
                }
                skipNewlines()
            }
            match(TokenKind.RBRACE)
        }
        return ActorItem.ActorDecl(idExpr, kind, props, children, sp)
    }

    /**
     * Parse one property line inside an `actor { ... }` block, supporting rich inline sub-attributes:
     * - `at (480, 270) anchor center`
     * - `fill #FF4D2E stroke #FFF width 2`
     * - `size 88 weight bold tracking -0.04`
     * - `glow 24 color $hot`
     * - `shadow blur 24 dx 0 dy 12 color #00000088`
     */
    private fun parsePropLine(): PropEntry {
        val sp = cur().span
        val key = advance().text.lowercase()
        match(TokenKind.COLON) || match(TokenKind.EQUALS)

        val values = ArrayList<Expr>()
        val named = LinkedHashMap<String, Expr>()

        while (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) {
            if (cur().kind == TokenKind.COMMA) {
                advance()
                continue
            }
            // Check if current ident is an inline sub-key followed by a value
            if (cur().kind == TokenKind.IDENT && isSubKey(cur().text) &&
                (values.isNotEmpty() || key in setOf("shadow", "grade", "wiggle", "pulse", "font"))
            ) {
                val subKey = advance().text.lowercase()
                match(TokenKind.COLON) || match(TokenKind.EQUALS)
                if (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) {
                    named[subKey] = parseExpr()
                } else {
                    named[subKey] = Expr.BoolLit(true)
                }
            } else {
                values += parseExpr()
            }
        }
        return PropEntry(key, values, named, sp)
    }

    private fun isSubKey(text: String): Boolean = text.lowercase() in SUB_KEYS

    private fun parseChoreoBlock(): Pair<List<ChoreoItem>, List<InteractionHandler>> {
        advance() // choreo
        val items = ArrayList<ChoreoItem>()
        val handlers = ArrayList<InteractionHandler>()
        if (!match(TokenKind.LBRACE)) {
            error("expected_lbrace", "Expected '{' after choreo")
            return items to handlers
        }
        skipNewlines()
        while (!atEnd() && cur().kind != TokenKind.RBRACE) {
            when {
                checkIdent("on") -> handlers += parseInteractionHandler()
                else -> parseChoreoItem()?.let { items += it }
            }
            skipNewlines()
        }
        match(TokenKind.RBRACE)
        return items to handlers
    }

    private fun parseChoreoItem(): ChoreoItem? {
        val sp = cur().span
        return when {
            checkIdent("at") -> {
                advance()
                val time = parseTimeExpr()
                val stmts = parseChoreoStmtBlock()
                ChoreoItem.AtBlock(time, stmts, sp)
            }
            checkIdent("sequence", "seq") -> {
                advance()
                val startTime = if (matchIdent("at") != null) parseTimeExpr() else null
                val stmts = parseChoreoStmtBlock()
                ChoreoItem.SequenceBlock(startTime, stmts, sp)
            }
            checkIdent("for") -> {
                advance()
                val vName = if (cur().kind == TokenKind.IDENT) advance().text else "i"
                matchIdent("in")
                val start = parseExpr()
                match(TokenKind.DOTDOT)
                val end = parseExpr()
                val inner = ArrayList<ChoreoItem>()
                if (match(TokenKind.LBRACE)) {
                    skipNewlines()
                    while (!atEnd() && cur().kind != TokenKind.RBRACE) {
                        parseChoreoItem()?.let { inner += it }
                        skipNewlines()
                    }
                    match(TokenKind.RBRACE)
                }
                ChoreoItem.ForChoreo(vName, start, end, inner, sp)
            }
            else -> {
                // Allow a bare statement directly inside choreo as an implicit `at 0s`
                val stmt = parseChoreoStmt()
                if (stmt != null) ChoreoItem.AtBlock(TimeExpr.Seconds(0.0), listOf(stmt), sp) else null
            }
        }
    }

    private fun parseInteractionHandler(): InteractionHandler {
        val sp = advance().span // on
        val event = if (cur().kind == TokenKind.IDENT) advance().text.lowercase() else "tap"
        var xName = "x"
        var yName = "y"
        if (match(TokenKind.LPAREN)) {
            if (cur().kind == TokenKind.IDENT) xName = advance().text
            if (match(TokenKind.COMMA) && cur().kind == TokenKind.IDENT) yName = advance().text
            match(TokenKind.RPAREN)
        }
        val stmts = parseChoreoStmtBlock()
        return InteractionHandler(event, xName, yName, stmts, sp)
    }

    private fun parseChoreoStmtBlock(): List<ChoreoStmt> {
        val out = ArrayList<ChoreoStmt>()
        if (!match(TokenKind.LBRACE)) {
            parseChoreoStmt()?.let { out += it }
            return out
        }
        skipNewlines()
        while (!atEnd() && cur().kind != TokenKind.RBRACE) {
            parseChoreoStmt()?.let { out += it }
            skipNewlines()
        }
        match(TokenKind.RBRACE)
        return out
    }

    private fun parseChoreoStmt(implicitSelector: Expr? = null): ChoreoStmt? {
        val sp = cur().span
        return when {
            checkIdent("camera", "cam") -> parseCameraAction()
            checkIdent("foley", "sfx", "sound") -> parseFoleyStmt()
            checkIdent("wait", "hold", "pause") -> {
                advance()
                ChoreoStmt.Wait(parseTimeExpr(), sp)
            }
            checkIdent("stagger") -> {
                advance()
                val sel = parseExpr()
                matchIdent("by", "step", "delay")
                val step = parseTimeExpr()
                val inner = ArrayList<ChoreoStmt>()
                if (match(TokenKind.LBRACE)) {
                    skipNewlines()
                    while (!atEnd() && cur().kind != TokenKind.RBRACE) {
                        parseChoreoStmt(implicitSelector = sel)?.let { inner += it }
                        skipNewlines()
                    }
                    match(TokenKind.RBRACE)
                }
                ChoreoStmt.Stagger(sel, step, inner, sp)
            }
            checkIdent("for") -> {
                advance()
                val vName = if (cur().kind == TokenKind.IDENT) advance().text else "i"
                matchIdent("in")
                val start = parseExpr()
                match(TokenKind.DOTDOT)
                val end = parseExpr()
                val body = parseChoreoStmtBlock()
                ChoreoStmt.ForStmt(vName, start, end, body, sp)
            }
            else -> parseActorDirective(implicitSelector)
        }
    }

    private fun parseCameraAction(): ChoreoStmt.CameraAction {
        val sp = advance().span // camera
        val action = if (cur().kind == TokenKind.IDENT) advance().text.lowercase() else "push"
        var x: Expr? = null
        var y: Expr? = null
        var zoom: Expr? = null
        var roll: Expr? = null
        var intensity: Expr? = null
        var dur: TimeExpr? = null
        var curve: CurveExpr? = null

        while (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) {
            when {
                cur().kind == TokenKind.LPAREN -> {
                    val v = parseExpr()
                    if (v is Expr.VecLit) { x = v.x; y = v.y }
                }
                checkIdent("to", "at") -> {
                    advance()
                    val v = parseExpr()
                    if (v is Expr.VecLit) { x = v.x; y = v.y }
                }
                checkIdent("zoom", "scale") -> { advance(); match(TokenKind.COLON); zoom = parseExpr() }
                checkIdent("roll", "rotate", "angle") -> { advance(); match(TokenKind.COLON); roll = parseExpr() }
                checkIdent("intensity", "trauma", "strength") -> { advance(); match(TokenKind.COLON); intensity = parseExpr() }
                checkIdent("over", "dur", "for") -> { advance(); dur = parseTimeExpr() }
                checkIdent("ease", "spring", "step") -> { curve = parseCurveExpr() }
                cur().kind == TokenKind.NUMBER || cur().kind == TokenKind.VAR || cur().kind == TokenKind.MINUS -> {
                    val e = parseExpr()
                    when (action) {
                        "shake" -> if (intensity == null) intensity = e
                        "zoom" -> if (zoom == null) zoom = e
                        "roll" -> if (roll == null) roll = e
                        else -> if (zoom == null) zoom = e
                    }
                }
                else -> advance()
            }
        }
        return ChoreoStmt.CameraAction(action, x, y, zoom, roll, intensity, dur, curve, sp)
    }

    private fun parseFoleyStmt(): ChoreoStmt.Foley {
        val sp = advance().span // foley
        val sound = when (cur().kind) {
            TokenKind.STRING, TokenKind.IDENT -> advance().text.lowercase()
            else -> "click"
        }
        var gain: Expr = Expr.Num(0.75)
        var pitch: Expr = Expr.Num(1.0)
        while (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) {
            when {
                checkIdent("gain", "vol", "volume") -> { advance(); match(TokenKind.COLON); gain = parseExpr() }
                checkIdent("pitch", "rate") -> { advance(); match(TokenKind.COLON); pitch = parseExpr() }
                else -> advance()
            }
        }
        return ChoreoStmt.Foley(sound, gain, pitch, sp)
    }

    private fun parseActorDirective(implicitSelector: Expr?): ChoreoStmt? {
        val sp = cur().span
        val actorExpr: Expr
        val propName: String

        if (implicitSelector != null && cur().kind == TokenKind.IDENT &&
            (peek(1).kind == TokenKind.ARROW || peek(1).kind == TokenKind.LPAREN ||
                cur().text.equals("follow", true))
        ) {
            actorExpr = implicitSelector
            propName = advance().text.lowercase()
        } else {
            actorExpr = when (cur().kind) {
                TokenKind.STRING -> Expr.Str(advance().text)
                TokenKind.IDENT -> Expr.Str(advance().text)
                else -> {
                    error("expected_choreo_stmt", "Unexpected token '${cur().text}' in choreo block", sp)
                    advance()
                    return null
                }
            }
            if (!match(TokenKind.DOT)) {
                error("expected_dot", "Expected '.property' after actor name", cur().span)
                while (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) advance()
                return null
            }
            propName = if (cur().kind == TokenKind.IDENT) advance().text.lowercase() else "opacity"
        }

        // Handle `actor.pulse(x, y, strength)`
        if (propName == "pulse") {
            match(TokenKind.LPAREN)
            val x = parseExpr()
            match(TokenKind.COMMA)
            val y = parseExpr()
            var strength: Expr = Expr.Num(1.0)
            if (match(TokenKind.COMMA)) {
                if (checkIdent("strength", "power", "gain") && (peek(1).kind == TokenKind.COLON || peek(1).kind == TokenKind.EQUALS)) {
                    advance(); advance()
                }
                strength = parseExpr()
            }
            match(TokenKind.RPAREN)
            return ChoreoStmt.Pulse(actorExpr, x, y, strength, sp)
        }

        // Handle `actor.follow routeName ...`
        if (propName == "follow") {
            val routeName = if (cur().kind == TokenKind.IDENT || cur().kind == TokenKind.STRING) advance().text else ""
            var fromU = 0.0
            var toU = 1.0
            var dur: TimeExpr? = null
            var curve: CurveExpr? = null
            var orientAuto = false
            while (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) {
                when {
                    checkIdent("from") -> { advance(); fromU = parseNumberLiteral(0.0) }
                    checkIdent("to") -> { advance(); toU = parseNumberLiteral(1.0) }
                    checkIdent("over", "dur") -> { advance(); dur = parseTimeExpr() }
                    checkIdent("ease", "spring", "step") -> { curve = parseCurveExpr() }
                    checkIdent("orient") -> {
                        advance(); match(TokenKind.COLON)
                        orientAuto = matchIdent("auto", "true", "tangent") != null
                    }
                    else -> advance()
                }
            }
            return ChoreoStmt.FollowRoute(actorExpr, routeName, fromU, toU, dur, curve, orientAuto, sp)
        }

        // Standard property animation: `actor.prop -> target [relative] [over dur] [ease/spring ...] [trail 0.35]`
        match(TokenKind.ARROW) || match(TokenKind.EQUALS) || matchIdent("to") != null
        val target = parseExpr()
        var relative = false
        var dur: TimeExpr? = null
        var curve: CurveExpr? = null
        var trail = 0.0

        while (!atEnd() && cur().kind != TokenKind.NEWLINE && cur().kind != TokenKind.RBRACE) {
            when {
                checkIdent("relative", "rel", "by") -> { advance(); relative = true }
                checkIdent("over", "dur", "for") -> { advance(); dur = parseTimeExpr() }
                checkIdent("ease", "spring", "step") -> { curve = parseCurveExpr() }
                checkIdent("trail") -> { advance(); match(TokenKind.COLON); trail = parseNumberLiteral(0.0) }
                else -> advance()
            }
        }
        return ChoreoStmt.Animate(actorExpr, propName, target, relative, dur, curve, trail, sp)
    }

    private fun parseCurveExpr(): CurveExpr {
        return when {
            checkIdent("spring") -> {
                advance()
                if (match(TokenKind.LPAREN)) {
                    val d = parseNumberLiteral(0.34)
                    match(TokenKind.COMMA)
                    val b = parseNumberLiteral(0.0)
                    match(TokenKind.RPAREN)
                    CurveExpr.SpringCustom(d, b)
                } else {
                    val name = if (cur().kind == TokenKind.IDENT) advance().text else "snappy"
                    CurveExpr.SpringName(name)
                }
            }
            checkIdent("step", "instant", "hold") -> {
                advance()
                CurveExpr.Step
            }
            else -> {
                matchIdent("ease")
                if (checkIdent("bezier", "cubic-bezier") && peek(1).kind == TokenKind.LPAREN) {
                    advance(); advance() // bezier (
                    val x1 = parseNumberLiteral(0.16); match(TokenKind.COMMA)
                    val y1 = parseNumberLiteral(1.0); match(TokenKind.COMMA)
                    val x2 = parseNumberLiteral(0.30); match(TokenKind.COMMA)
                    val y2 = parseNumberLiteral(1.0)
                    match(TokenKind.RPAREN)
                    CurveExpr.Bezier(x1, y1, x2, y2)
                } else {
                    val name = if (cur().kind == TokenKind.IDENT) advance().text else "snap"
                    CurveExpr.EaseName(name)
                }
            }
        }
    }

    private fun parseTimeExpr(): TimeExpr {
        if (cur().kind == TokenKind.IDENT && peek(1).kind == TokenKind.LPAREN) {
            val fn = advance().text.lowercase()
            advance() // (
            val arg = parseExpr()
            match(TokenKind.RPAREN)
            val const = evalConstNumOrNull(arg)
            if (const != null) {
                return when (fn) {
                    "beat", "beats", "b" -> TimeExpr.Beats(const)
                    "bar", "bars" -> TimeExpr.Bars(const)
                    "ms" -> TimeExpr.Seconds(const / 1000.0)
                    "f", "frame", "frames" -> TimeExpr.Frames(const)
                    else -> TimeExpr.Seconds(const)
                }
            }
            return TimeExpr.Dynamic(arg, fn)
        }
        if (cur().kind == TokenKind.NUMBER) {
            val tok = advance()
            val v = tok.text.toDoubleOrNull() ?: 0.0
            return when (tok.unit) {
                "ms" -> TimeExpr.Seconds(v / 1000.0)
                "b", "beat", "beats" -> TimeExpr.Beats(v)
                "bar", "bars" -> TimeExpr.Bars(v)
                "f", "frame", "frames" -> TimeExpr.Frames(v)
                else -> TimeExpr.Seconds(v)
            }
        }
        val expr = parseExpr()
        val const = evalConstNumOrNull(expr)
        return if (const != null) TimeExpr.Seconds(const) else TimeExpr.Dynamic(expr, "s")
    }

    private fun parseNumberLiteral(default: Double): Double {
        val expr = parseExpr()
        return evalConstNum(expr, default)
    }

    // ── Expression Parser (standard precedence) ────────────────────────────────────

    private fun parseExpr(): Expr = parseAdditive()

    private fun parseAdditive(): Expr {
        var left = parseMultiplicative()
        while (cur().kind == TokenKind.PLUS || cur().kind == TokenKind.MINUS) {
            // Don't treat a minus that starts a new negative literal in a space-separated list as binary
            val op = advance().text
            val right = parseMultiplicative()
            left = Expr.Binary(op, left, right)
        }
        return left
    }

    private fun parseMultiplicative(): Expr {
        var left = parseUnary()
        while (cur().kind == TokenKind.STAR || cur().kind == TokenKind.SLASH || cur().kind == TokenKind.PERCENT) {
            val op = advance().text
            val right = parseUnary()
            left = Expr.Binary(op, left, right)
        }
        return left
    }

    private fun parseUnary(): Expr {
        if (cur().kind == TokenKind.MINUS || cur().kind == TokenKind.PLUS) {
            val op = advance().text
            return Expr.Unary(op, parseUnary())
        }
        return parsePrimary()
    }

    private fun parsePrimary(): Expr {
        return when (cur().kind) {
            TokenKind.NUMBER -> {
                val t = advance()
                Expr.Num(t.text.toDoubleOrNull() ?: 0.0, t.unit)
            }
            TokenKind.STRING -> Expr.Str(advance().text)
            TokenKind.COLOR -> Expr.ColorLit(advance().text)
            TokenKind.VAR -> Expr.VarRef(advance().text)
            TokenKind.LPAREN -> {
                advance()
                val first = parseExpr()
                if (match(TokenKind.COMMA)) {
                    val second = parseExpr()
                    match(TokenKind.RPAREN)
                    Expr.VecLit(first, second)
                } else {
                    match(TokenKind.RPAREN)
                    first
                }
            }
            TokenKind.LBRACKET -> {
                advance()
                val items = ArrayList<Expr>()
                skipSeparators()
                while (!atEnd() && cur().kind != TokenKind.RBRACKET) {
                    items += parseExpr()
                    skipSeparators()
                }
                match(TokenKind.RBRACKET)
                Expr.ListLit(items)
            }
            TokenKind.IDENT -> {
                val tok = advance()
                when {
                    tok.text.equals("true", true) -> Expr.BoolLit(true)
                    tok.text.equals("false", true) -> Expr.BoolLit(false)
                    cur().kind == TokenKind.LPAREN -> {
                        advance()
                        val args = ArrayList<Expr>()
                        while (!atEnd() && cur().kind != TokenKind.RPAREN) {
                            args += parseExpr()
                            match(TokenKind.COMMA)
                        }
                        match(TokenKind.RPAREN)
                        Expr.Call(tok.text.lowercase(), args)
                    }
                    else -> Expr.Ident(tok.text)
                }
            }
            else -> {
                error("unexpected_expr", "Expected expression, got '${cur().text}'")
                advance()
                Expr.Num(0.0)
            }
        }
    }

    private fun evalConstNum(e: Expr, fallback: Double): Double = evalConstNumOrNull(e) ?: fallback

    private fun evalConstNumOrNull(e: Expr): Double? = when (e) {
        is Expr.Num -> if (e.unit == "ms") e.value / 1000.0 else e.value
        is Expr.Unary -> evalConstNumOrNull(e.operand)?.let { if (e.op == "-") -it else it }
        is Expr.Binary -> {
            val l = evalConstNumOrNull(e.left) ?: return null
            val r = evalConstNumOrNull(e.right) ?: return null
            when (e.op) {
                "+" -> l + r
                "-" -> l - r
                "*" -> l * r
                "/" -> if (r != 0.0) l / r else 0.0
                else -> null
            }
        }
        else -> null
    }

    companion object {
        private val SUB_KEYS = setOf(
            "anchor", "weight", "tracking", "color", "stroke", "width", "strokewidth",
            "blur", "dx", "dy", "radius", "size", "fill", "opacity", "blend", "alpha",
            "freq", "amp", "seed", "intensity", "to", "from", "format", "reveal",
            "align", "scale", "rotate", "glow", "outline", "count", "speed", "min", "max",
            "title", "subtitle", "label", "value", "suffix", "prefix", "values", "labels",
        )

        fun parse(source: String): Pair<KineDocument, List<KineDiagnostic>> {
            val (tokens, lexDiags) = KineLexer(source).tokenize()
            val diags = lexDiags.toMutableList()
            val doc = KineParser(tokens, diags).parseDocument()
            return doc to diags
        }
    }
}
