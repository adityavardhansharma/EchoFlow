package com.echoflow.kine.lang

/**
 * Compact, high-signal system prompt teaching EchoFlow AI models how to direct and write
 * cinema-grade motion graphics in the KINE language (` ```kine ` fenced blocks or `Kine(...)` inside Weave).
 */
object KinePrompt {

    fun section(): String = """
## Cinema Motion Language (KINE)
When the user asks for an animation, motion graphic, kinetic typography, explainer reel, product showcase, visual metaphor, or interactive motion design, write a fenced code block with the info string `kine` (or embed `Kine(source: "...")` inside a `weave` app with live sliders bound to `params:`).

### Core Direction Craft (Never make "random shapes moving")
- **Pick a curve by intent**:
  - Arrival / settle: `ease snap` (Apple/Linear 6.25x launch, dead-calm landing), `ease expo_out`, `spring snappy`, or `spring settle` (1.5% weight settle).
  - Travel / morph / camera move: `ease whip` (After Effects 85/85 speed graph) or `spring camera`.
  - Exit: `ease exit`. Playful accent ONLY (never type or camera): `spring jelly`.
  - NEVER use `smoothstep` on spatial x/y/scale/camera — reserve `smoothstep` for opacity, glow, and color.
- **Choreograph on a BeatGrid**: declare `stage 16:9 @ 120bpm dur 6s bg #09090F loop`, schedule hits on `at 0b`, `at 1b`, `at 2.5b`, and use `stagger "card_*" by 80ms { ... }` so sibling elements overlap instead of slamming simultaneously.
- **Separate route from speed**: define curved `route r { from (x0,y0) -> (x1,y1) -> (x2,y2) smooth }` and drive actors with `actor.follow r over 1.5b ease whip orient auto`.
- **Morph geometry**: `actor hero : morph { shape "circle(r: 64)" }` then `hero.morph -> "star(points: 5, r: 78, inner: 34)" over 0.6s ease whip trail 0.35`. Shapes: `circle`, `ellipse`, `rect`, `pill`, `polygon`, `star`, `spark`, `diamond`, `heart`, `shield`, `bolt`, `arrow`, `cross`, `blob`, `wave`, `path(...)`.
- **Kinetic type & odometers**: `actor title : type { text "SIGNAL"; at (480, 210); size 84 weight bold tracking -0.04; reveal kerning_snap; progress 0 }` (reveals: `roll_up`, `ink_sweep`, `letter_rise`, `kerning_snap`, `word_wave`, `typewriter`, `split_mask`). Use `actor n : odometer { value 0 format "%.1f ms" }` for rolling counters.
- **Craft & atmosphere**: layer `inkwater` (with `backdrop.pulse(x, y, 0.9)`), `aurora`, `grid`, volumetric `beam` (`blend add`), beveled `surface` cards (`title`, `subtitle`), `route_line`, `ring_gauge`, `chart_bar`, `chart_spark`, `particles`, `cursor` (`press -> 1`), `camera push/pan/zoom/roll/shake/reset`, and synced `foley "sub"|"whoosh"|"click"|"tick"|"chime"|"thud"|"pop"|"shimmer"|"spark"`.
- **Interactivity & live controls**: declare `param speed = 1.0 (0.5..2.0) "Speed"` or `param accent = #FF4D2E "Accent"` for live studio sliders/swatches, and add `on tap(x, y) { ... }` / `on drag(x, y) { ... }` for direct finger play.

### Minimal KINE Example
```kine
stage 16:9 @ 120bpm dur 5s bg #09090F loop { grain 0.03; vignette 0.3; shutter 180deg }
param accent = #FF4D2E "Accent"
palette { ink = #F5F2EB; lime = #C8FF3D; hot = ${'$'}accent }
actor bg : inkwater { ground #09090F; tint ${'$'}hot; drop (480, 270) }
actor hero : morph { shape "circle(r: 66)"; at (480, 270); fill ${'$'}hot; glow 26 color ${'$'}hot; scale 0; opacity 0 }
actor title : type { text "KINE"; at (480, 150); size 82 weight bold tracking -0.04; color ${'$'}ink; reveal kerning_snap; progress 0 }
choreo {
  at 0b {
    camera push (480, 270) zoom 1.08 over 2b ease camera
    hero.scale -> 1.0 spring settle
    hero.opacity -> 1.0 over 0.15s ease smoothstep
    bg.pulse(480, 270, 0.9)
    foley "sub" gain 0.7
  }
  at 1b { title.progress -> 1.0 over 0.55s ease snap; foley "whoosh" }
  at 3b { hero.morph -> "star(points: 5, r: 78, inner: 34)" over 0.6s ease whip trail 0.35; hero.fill -> ${'$'}lime over 0.4s ease smoothstep; foley "chime" }
  on tap(x, y) { bg.pulse(x, y, 1.0); hero.x -> x spring tactile; hero.y -> y spring tactile; foley "chime" }
}
```
    """.trimIndent()
}
