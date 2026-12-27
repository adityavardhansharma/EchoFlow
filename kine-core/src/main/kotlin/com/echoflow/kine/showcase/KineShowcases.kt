package com.echoflow.kine.showcase

/**
 * Six cinema-grade flagship KINE motion compositions bundled with EchoFlow.
 *
 * Every composition is crafted with intentional motion direction:
 * BeatGrid tempo clock, analytic snap/whip/spring choreography, arc-length routes,
 * contour-aligned morphing with vertex trail lag, kinetic typography reveals,
 * ink-water fluid ripples, optical beams, 180° shutter motion blur, synced foley,
 * live `FilmParams`, and direct touch interactivity.
 */
data class KineShowcase(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: String,
    val source: String,
)

object KineShowcases {

    val SIGNAL_RELAY = KineShowcase(
        id = "kine_signal_relay",
        title = "Signal Relay",
        subtitle = "Optical strike, ink-water shockwave, kerning snap & rolling odometer",
        icon = "bolt",
        source = """
stage 16:9 @ 120bpm dur 6s bg #08080E loop {
  grain 0.035
  vignette 0.36
  shutter 180deg
}

param accent = #FF4D2E "Signal Hue"
param boost = 1.0 (0.6..1.6) "Glow Boost"

palette {
  ink = #F5F2EB
  muted = #8E8D9E
  card = #131320
  edge = #292940
  hot = ${'$'}accent
  lime = #C8FF3D
}

route pin_strike {
  from (140, 270) -> (340, 240) -> (480, 270) smooth
}

actor water : inkwater {
  ground #08080E
  tint ${'$'}hot
  drop (480, 270)
}

actor studio_grid : grid {
  radius 64
  fill #16FFFFFF
  opacity 0.55
}

actor beam : beam {
  from (480, -30) to (480, 270) width 240 color ${'$'}hot intensity 0.0
  blend add
}

actor socket : morph {
  shape "polygon(sides: 6, r: 58)"
  at (480, 270)
  fill #121220
  stroke #383858 width 2.2
  glow 0 color ${'$'}hot
}

actor pin : morph {
  shape "diamond(w: 44, h: 44)"
  at (140, 270)
  fill ${'$'}hot
  glow 22 color ${'$'}hot
  opacity 0
}

actor headline : type {
  text "SIGNAL RELAY"
  at (480, 118) anchor center
  size 68 weight bold tracking -0.04
  color ${'$'}ink
  reveal kerning_snap
  progress 0
}

actor latency : odometer {
  value 0 format "%.1f ms"
  at (480, 378) anchor center
  size 38 weight bold
  color ${'$'}lime
  opacity 0
}

actor pills : group {
  at (480, 456)
  for i in 0..2 {
    actor "node_${'$'}i" : surface {
      at (-180 + i * 180, 18) size (148, 42) radius 21
      fill ${'$'}card stroke ${'$'}edge width 1.2
      title "CH 0${'$'}{i + 1}"
      opacity 0 scale 0.88
    }
  }
}

choreo {
  at 0b {
    camera push (480, 270) zoom 1.06 over 2b ease camera
    pin.opacity -> 1.0 over 0.14s ease smoothstep
    pin.follow pin_strike over 1.6b ease whip orient auto
    foley "whoosh" gain 0.65
  }

  at 1.6b {
    water.pulse(480, 270, 1.0)
    beam.intensity -> 0.92 * ${'$'}boost over 0.35s ease expo_out
    socket.stroke -> ${'$'}hot over 0.2s ease smoothstep
    socket.glow -> 32 * ${'$'}boost over 0.3s ease expo_out
    socket.scale -> 1.12 spring settle
    pin.morph -> "spark(points: 4, r: 34, inner: 10)" over 0.35s ease snap trail 0.25
    pin.fill -> #FFFFFF over 0.2s ease smoothstep
    camera shake 7 over 0.24s
    foley "sub" gain 0.85
    foley "chime" pitch 1.15
  }

  at 2.2b {
    headline.progress -> 1.0 over 0.58s ease snap
    latency.opacity -> 1.0 over 0.22s ease smoothstep
    latency.value -> 14.2 over 0.9s ease expo_out
  }

  at 3.4b {
    stagger "node_*" by 85ms {
      opacity -> 1.0 over 0.22s ease smoothstep
      y -> -18 relative spring snappy
      scale -> 1.0 spring settle
    }
    foley "click" gain 0.55
  }

  at 7.5b {
    camera zoom 1.0 over 2b ease camera
    beam.intensity -> 0.18 over 0.9s ease smoothstep
  }

  on tap(x, y) {
    water.pulse(x, y, 1.0)
    foley "chime" pitch 1.25
  }
}
        """.trimIndent(),
    )

    val MORPH_ENGINE = KineShowcase(
        id = "kine_morph_engine",
        title = "Morph Engine",
        subtitle = "128 BPM contour-aligned shape morphing with liquid vertex trail lag",
        icon = "auto_awesome",
        source = """
stage 16:9 @ 128bpm dur 6.5s bg #090910 loop {
  grain 0.03
  vignette 0.32
  shutter 180deg
}

param accent = #FF4D2E "Primary Hue"

palette {
  ink = #F5F2EB
  coral = ${'$'}accent
  lime = #C8FF3D
  cyan = #38BDF8
  violet = #A78BFA
  amber = #FBBF24
}

actor backdrop : aurora {
  fill ${'$'}coral
  secondary #1E1B4B
  opacity 0.55
}

actor dust : particles {
  count 42
  seed 19
  speed 0.8
  fill ${'$'}ink
  secondary ${'$'}lime
  opacity 0.55
}

actor outer_ring : morph {
  shape "circle(r: 132)"
  at (480, 270)
  fill transparent
  stroke #38FFFFFF width 1.6
  trim 0.0, 0.0
}

actor hero : morph {
  shape "circle(r: 82)"
  at (480, 270)
  fill ${'$'}coral
  stroke #FFFFFF55 width 2.0
  glow 30 color ${'$'}coral
  shadow blur 28 dy 16 color #77000000
  scale 0.0
  opacity 0
}

actor caption : type {
  text "MORPH ENGINE"
  at (480, 444) anchor center
  size 42 weight bold tracking 0.08
  color ${'$'}ink
  reveal letter_rise
  progress 0
}

choreo {
  at 0b {
    hero.opacity -> 1.0 over 0.14s ease smoothstep
    hero.scale -> 1.0 spring settle
    outer_ring.trimEnd -> 1.0 over 1.2b ease whip
    caption.progress -> 1.0 over 0.7s ease snap
    foley "sub" gain 0.7
  }

  at 2b {
    hero.morph -> "star(points: 5, r: 94, inner: 42)" over 0.55s ease whip trail 0.38
    hero.fill -> ${'$'}lime over 0.4s ease smoothstep
    hero.glowColor -> ${'$'}lime over 0.4s ease smoothstep
    hero.rotate -> 72 spring snappy
    camera zoom 1.12 over 0.6s ease whip
    foley "whoosh"
  }

  at 4.5b {
    hero.morph -> "shield(r: 88)" over 0.52s ease whip trail 0.35
    hero.fill -> ${'$'}cyan over 0.38s ease smoothstep
    hero.glowColor -> ${'$'}cyan over 0.38s ease smoothstep
    hero.rotate -> 0 spring settle
    camera shake 5 over 0.2s
    foley "chime" pitch 1.1
  }

  at 7b {
    hero.morph -> "bolt(r: 92)" over 0.5s ease whip trail 0.42
    hero.fill -> ${'$'}amber over 0.35s ease smoothstep
    hero.glowColor -> ${'$'}amber over 0.35s ease smoothstep
    camera zoom 1.18 over 0.5s ease snap
    foley "spark"
  }

  at 9.5b {
    hero.morph -> "heart(r: 86)" over 0.55s ease whip trail 0.35
    hero.fill -> ${'$'}violet over 0.4s ease smoothstep
    hero.glowColor -> ${'$'}violet over 0.4s ease smoothstep
    camera zoom 1.0 over 0.8s ease camera
    foley "shimmer"
  }

  at 12b {
    hero.morph -> "circle(r: 82)" over 0.55s ease whip trail 0.3
    hero.fill -> ${'$'}coral over 0.4s ease smoothstep
    hero.glowColor -> ${'$'}coral over 0.4s ease smoothstep
  }

  on drag(x, y) {
    hero.x -> x spring quick
    hero.y -> y spring quick
  }
}
        """.trimIndent(),
    )

    val NEURAL_PIPELINE = KineShowcase(
        id = "kine_neural_pipeline",
        title = "Neural Pipeline",
        subtitle = "Arc-length glowing packet routes, staggered stages & live latency bars",
        icon = "hub",
        source = """
stage 16:9 @ 120bpm dur 6s bg #070A12 loop {
  grain 0.025
  vignette 0.34
  shutter 180deg
}

palette {
  ink = #F1F5F9
  cyan = #38BDF8
  violet = #A78BFA
  emerald = #34D399
  card = #111827
  edge = #26334D
}

route bus_a {
  from (165, 220) -> (320, 140) -> (480, 220) smooth
}

route bus_b {
  from (480, 220) -> (640, 300) -> (795, 220) smooth
}

actor bg_grid : grid {
  radius 56
  fill #1438BDF8
  opacity 0.65
}

actor heading : type {
  text "INFERENCE PIPELINE"
  at (480, 68) anchor center
  size 34 weight bold tracking 0.1
  color ${'$'}ink
  reveal ink_sweep
  progress 0
}

actor wire_a : route_line {
  route bus_a
  stroke ${'$'}cyan width 3.2
  glow 16
  trim 0.0, 0.0
}

actor wire_b : route_line {
  route bus_b
  stroke ${'$'}emerald width 3.2
  glow 16
  trim 0.0, 0.0
}

actor stage_0 : surface {
  at (165, 220) size (164, 78) radius 16
  fill ${'$'}card stroke ${'$'}edge width 1.4
  title "TOKENIZE" subtitle "0.4 ms"
  opacity 0 scale 0.85
}

actor stage_1 : surface {
  at (480, 220) size (176, 82) radius 16
  fill ${'$'}card stroke ${'$'}violet width 1.6
  title "ATTENTION" subtitle "6.8 ms"
  glow 18 color ${'$'}violet
  opacity 0 scale 0.85
}

actor stage_2 : surface {
  at (795, 220) size (164, 78) radius 16
  fill ${'$'}card stroke ${'$'}emerald width 1.5
  title "DECODE" subtitle "1.9 ms"
  opacity 0 scale 0.85
}

actor packet_a : morph {
  shape "pill(w: 24, h: 10)"
  at (165, 220)
  fill #FFFFFF
  glow 18 color ${'$'}cyan
  opacity 0
}

actor packet_b : morph {
  shape "pill(w: 24, h: 10)"
  at (480, 220)
  fill #FFFFFF
  glow 18 color ${'$'}emerald
  opacity 0
}

actor metrics : chart_bar {
  at (480, 412) size (520, 148)
  fill ${'$'}cyan
  secondary ${'$'}emerald
  values [18, 42, 68, 54, 86, 94]
  labels ["L1", "L2", "L3", "L4", "L5", "OUT"]
  progress 0
  opacity 0
}

choreo {
  at 0b {
    heading.progress -> 1.0 over 0.6s ease whip
    stagger "stage_*" by 110ms {
      opacity -> 1.0 over 0.22s ease smoothstep
      scale -> 1.0 spring settle
    }
    foley "click" gain 0.5
  }

  at 1.5b {
    wire_a.trimEnd -> 1.0 over 0.7s ease whip
    packet_a.opacity -> 1.0 over 0.1s ease smoothstep
    packet_a.follow bus_a over 0.85s ease whip orient auto
    camera push (420, 220) zoom 1.09 over 0.85s ease camera
    foley "whoosh" pitch 1.15
  }

  at 3.2b {
    stage_1.scale -> 1.08 spring tactile
    wire_b.trimEnd -> 1.0 over 0.7s ease whip
    packet_b.opacity -> 1.0 over 0.1s ease smoothstep
    packet_b.follow bus_b over 0.85s ease whip orient auto
    camera push (540, 230) zoom 1.08 over 0.85s ease camera
    foley "spark" gain 0.65
  }

  at 5b {
    camera reset over 0.75s ease camera
    stage_1.scale -> 1.0 spring settle
    metrics.opacity -> 1.0 over 0.22s ease smoothstep
    metrics.progress -> 1.0 over 0.9s ease expo_out
    foley "chime" pitch 1.05
  }
}
        """.trimIndent(),
    )

    val KINETIC_POSTER = KineShowcase(
        id = "kine_kinetic_poster",
        title = "Kinetic Editorial Poster",
        subtitle = "Swiss typography: kerning snap, baseline roll-up, slit mask & odometers",
        icon = "text_fields",
        source = """
stage 16:9 @ 120bpm dur 6s bg #0B0B11 loop {
  grain 0.045
  vignette 0.38
  letterbox 0.04
  shutter 180deg
}

param accent = #FF4D2E "Editorial Accent"

palette {
  paper = #F4F1EA
  muted = #9A98A8
  hot = ${'$'}accent
  lime = #C8FF3D
}

actor field : aurora {
  fill ${'$'}hot
  secondary #18182C
  opacity 0.45
}

actor sweep_beam : beam {
  from (120, -40) to (840, 560) width 280 color ${'$'}hot intensity 0.0
  blend add
}

actor kicker : type {
  text "ECHOFLOW MOTION LANGUAGE"
  at (480, 128) anchor center
  size 18 weight bold tracking 0.24
  color ${'$'}hot
  reveal split_mask
  progress 0
}

actor hero_title : type {
  text "PRECISION"
  at (480, 236) anchor center
  size 112 weight black tracking -0.045
  color ${'$'}paper
  reveal kerning_snap
  progress 0
}

actor sub_title : type {
  text "Choreographed at 120fps with exact derivatives"
  at (480, 316) anchor center
  size 26 weight medium tracking 0.0
  color ${'$'}muted
  reveal roll_up
  progress 0
}

actor rule : morph {
  shape "rect(w: 440, h: 2, r: 1)"
  at (480, 362)
  fill ${'$'}hot
  scaleX 0.0
}

actor stat_fps : odometer {
  value 0 format "%.0f FPS"
  at (340, 424) anchor center
  size 34 weight bold
  color ${'$'}lime
  opacity 0
}

actor stat_shutter : odometer {
  value 0 format "%.0f° SHUTTER"
  at (620, 424) anchor center
  size 34 weight bold
  color ${'$'}paper
  opacity 0
}

choreo {
  at 0b {
    kicker.progress -> 1.0 over 0.45s ease whip
    sweep_beam.intensity -> 0.55 over 0.7s ease expo_out
    foley "whoosh" gain 0.55
  }

  at 0.8b {
    hero_title.progress -> 1.0 over 0.65s ease snap
    camera zoom 1.06 over 1.5b ease camera
    foley "sub" gain 0.75
  }

  at 2b {
    sub_title.progress -> 1.0 over 0.55s ease snap
    rule.scaleX -> 1.0 over 0.5s ease whip
  }

  at 3.2b {
    stat_fps.opacity -> 1.0 over 0.2s ease smoothstep
    stat_fps.value -> 120 over 0.85s ease expo_out
    stat_shutter.opacity -> 1.0 over 0.2s ease smoothstep
    stat_shutter.value -> 180 over 0.85s ease expo_out
    foley "chime" pitch 1.1
  }

  at 8b {
    camera zoom 1.0 over 1.2s ease camera
    sweep_beam.intensity -> 0.15 over 0.9s ease smoothstep
  }
}
        """.trimIndent(),
    )

    val TOUCH_RESONANCE = KineShowcase(
        id = "kine_touch_resonance",
        title = "Touch Resonance",
        subtitle = "Tap to launch ink-water waves & chimes; drag to bend the tactile core",
        icon = "touch_app",
        source = """
stage 16:9 @ 120bpm dur 6s bg #060912 loop {
  grain 0.025
  vignette 0.34
  shutter 180deg
}

param accent = #38BDF8 "Wave Hue"

palette {
  ink = #F5F2EB
  wave = ${'$'}accent
  volt = #C8FF3D
}

actor pool : inkwater {
  ground #060912
  tint ${'$'}wave
  drop (480, 270)
}

actor stars : particles {
  count 56
  seed 42
  speed 0.75
  fill ${'$'}wave
  secondary ${'$'}volt
  opacity 0.55
}

actor halo : ring_gauge {
  at (480, 270)
  radius 114
  fill ${'$'}wave
  strokeWidth 4
  glow 18
  progress 0.0
}

actor core : morph {
  shape "blob(r: 58, lobes: 5, seed: 9)"
  at (480, 270)
  fill ${'$'}wave
  stroke #FFFFFF66 width 2
  glow 32 color ${'$'}wave
  scale 0.0
}

actor label : type {
  text "TAP OR DRAG"
  at (480, 456) anchor center
  size 22 weight bold tracking 0.18
  color ${'$'}ink
  reveal word_wave
  progress 0
}

choreo {
  at 0b {
    core.scale -> 1.0 spring settle
    halo.progress -> 1.0 over 1.8b ease whip
    pool.pulse(480, 270, 0.95)
    label.progress -> 1.0 over 0.6s ease snap
    foley "chime" pitch 1.0
  }

  at 4b {
    core.morph -> "spark(points: 6, r: 68, inner: 32)" over 0.7s ease whip trail 0.35
    core.fill -> ${'$'}volt over 0.5s ease smoothstep
    pool.pulse(480, 270, 0.85)
    foley "shimmer"
  }

  at 8b {
    core.morph -> "blob(r: 58, lobes: 5, seed: 9)" over 0.7s ease whip trail 0.35
    core.fill -> ${'$'}wave over 0.5s ease smoothstep
  }

  on tap(x, y) {
    pool.pulse(x, y, 1.1)
    core.x -> x spring tactile
    core.y -> y spring tactile
    foley "chime" pitch 1.2
  }

  on drag(x, y) {
    core.x -> x spring quick
    core.y -> y spring quick
  }
}
        """.trimIndent(),
    )

    val PRODUCT_LAUNCH_REEL = KineShowcase(
        id = "kine_launch_reel",
        title = "Product Launch Reel",
        subtitle = "Keynote UI choreography: arc cursor click, spring compression & live charts",
        icon = "rocket_launch",
        source = """
stage 16:9 @ 128bpm dur 6.5s bg #090A10 loop {
  grain 0.03
  vignette 0.32
  shutter 180deg
}

param accent = #A78BFA "Brand Accent"

palette {
  ink = #F8FAFC
  card = #141626
  edge = #2C3154
  brand = ${'$'}accent
  mint = #34D399
}

route cursor_path {
  from (790, 440) -> (640, 350) -> (480, 270) smooth
}

actor bg : aurora {
  fill ${'$'}brand
  secondary #0F172A
  opacity 0.5
}

actor hero_card : surface {
  at (480, 270) size (340, 138) radius 24
  fill ${'$'}card stroke ${'$'}edge width 1.6
  title "DEPLOY TO EDGE" subtitle "Global 120fps runtime"
  glow 0 color ${'$'}brand
  scale 0.85 opacity 0
}

actor gauge : ring_gauge {
  at (210, 270) radius 62
  fill ${'$'}mint strokeWidth 10
  glow 16
  progress 0.0 opacity 0
}

actor spark : chart_spark {
  at (745, 270) size (250, 124)
  fill ${'$'}brand strokeWidth 3.5
  values [12, 18, 16, 29, 44, 62, 79, 96]
  progress 0.0 opacity 0
}

actor banner : type {
  text "SHIPPED IN 12ms"
  at (480, 108) anchor center
  size 46 weight bold tracking -0.03
  color ${'$'}ink
  reveal roll_up
  progress 0
}

actor pointer : cursor {
  at (790, 440)
  fill ${'$'}mint
  opacity 0
}

choreo {
  at 0b {
    hero_card.opacity -> 1.0 over 0.2s ease smoothstep
    hero_card.scale -> 1.0 spring settle
    pointer.opacity -> 1.0 over 0.2s ease smoothstep
    pointer.follow cursor_path over 2b ease whip
  }

  at 2.1b {
    // Contact & tactile press compression
    pointer.press -> 1.0 over 0.1s ease snap
    hero_card.scale -> 0.94 spring crisp
    foley "click" gain 0.8
  }

  at 2.5b {
    // Release & explosive launch consequence!
    pointer.press -> 0.0 over 0.16s ease snap
    hero_card.scale -> 1.04 spring settle
    hero_card.stroke -> ${'$'}mint over 0.25s ease smoothstep
    hero_card.glow -> 26 over 0.3s ease expo_out
    camera zoom 1.07 over 0.7s ease camera
    banner.progress -> 1.0 over 0.55s ease snap
    gauge.opacity -> 1.0 over 0.2s ease smoothstep
    gauge.progress -> 0.94 over 1.2s ease expo_out
    spark.opacity -> 1.0 over 0.2s ease smoothstep
    spark.progress -> 1.0 over 1.2s ease expo_out
    foley "sub" gain 0.7
    foley "chime" pitch 1.2
  }

  at 9b {
    camera reset over 0.9s ease camera
    hero_card.scale -> 1.0 spring settle
  }
}
        """.trimIndent(),
    )

    val all: List<KineShowcase> = listOf(
        SIGNAL_RELAY,
        MORPH_ENGINE,
        NEURAL_PIPELINE,
        KINETIC_POSTER,
        TOUCH_RESONANCE,
        PRODUCT_LAUNCH_REEL,
    )
}
