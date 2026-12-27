package com.echoflow.weave.runtime

import com.echoflow.weave.core.widget.WidgetStyle

/**
 * Curated flagship Weave apps, 120fps motion labs, and non-M3 modern widgets bundled in
 * EchoFlow's "Made for you" Studio so users can explore, interact, remix, and pin them in 1 tap.
 */
data class WeaveStudioTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val icon: String,
    val defaultWidgetStyle: WidgetStyle,
    val source: String,
)

object WeaveStudioTemplates {

    val all: List<WeaveStudioTemplate> = listOf(
        WeaveStudioTemplate(
            id = "studio_unit_circle",
            title = "Unit Circle & Sine Lab",
            subtitle = "Finger-draggable orbit with 15° haptic detents & live plot",
            category = "Interactive Motion",
            icon = "timeline",
            defaultWidgetStyle = WidgetStyle.GLASS,
            source = """
                @weave 1 id: studio_unit_circle title: "Unit Circle & Sine Lab" icon: timeline widgetStyle: glass
                ${'$'}cw = 325
                rad = ${'$'}cw * 3.14159 / 180
                deg = (360 - round(${'$'}cw)) % 360
                px = 26 + cos(rad) * 16
                py = 30 + sin(rad) * 16
                root = Card(gap: s) [
                  Title("Unit Circle & Sine", subtitle: "Drag the dot around the circle"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Interactive unit circle", playing: true) [
                    axes(x: [48, 94], y: [10, 50], origin: [48, 30], grid: true, xLabel: "θ", yLabel: "sin"),
                    circle(26, 30, 16, stroke: outline, width: 1.5),
                    line(26, 30, px, py, stroke: primary, width: 2),
                    line(px, py, 48, py, stroke: tertiary, dashed: true, width: 1.5),
                    plot(fn: x => 30 - sin((x - 48) * 0.14) * 16, domain: [48, 94], samples: 40, stroke: primary, fill: primary, width: 2),
                    handle("theta", value: ${'$'}cw, x: px, y: py, constraint: orbit, bounds: [26, 30, 16], snap: 15, autoSpin: -28, tone: primary, label: "{deg}°")
                  ],
                  Row(gap: m) [
                    Metric("Angle", deg, suffix: "°", format: int),
                    Metric("sin(θ)", -sin(rad), format: "dec(2)", tone: primary),
                    Metric("cos(θ)", cos(rad), format: "dec(2)", tone: secondary)
                  ]
                ]
            """.trimIndent(),
        ),
        WeaveStudioTemplate(
            id = "studio_spring_sandbox",
            title = "Spring & Gravity Lab",
            subtitle = "Grab & fling 120Hz rigid bodies with collision shockwaves",
            category = "2D Physics",
            icon = "science",
            defaultWidgetStyle = WidgetStyle.OLED,
            source = """
                @weave 1 id: studio_spring_sandbox title: "Spring & Gravity Lab" icon: science widgetStyle: oled
                ${'$'}k = 150
                ${'$'}g = 80
                root = Card(gap: s) [
                  Title("Physics Sandbox", subtitle: "Grab & fling any sphere"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Spring mass & bouncing spheres", physics: true, gravity: ${'$'}g) [
                    body(id: "anchor", x: 50, y: 8, r: 3, fixed: true, fill: muted),
                    body(id: "bob", x: 64, y: 34, r: 6, mass: 1.2, bounce: 0.88, fill: primary, label: "m", trail: 18),
                    body(id: "orb", x: 24, y: 20, r: 5.5, vx: 26, vy: 0, mass: 1.0, bounce: 0.92, fill: tertiary, label: "b", trail: 14),
                    springLink(from: "anchor", to: "bob", rest: 22, stiffness: ${'$'}k, damping: 5, stroke: secondary)
                  ],
                  Slider(${'$'}k, min: 40, max: 280, step: 10, label: "Spring stiffness"),
                  Slider(${'$'}g, min: 0, max: 160, step: 10, label: "Gravity")
                ]
            """.trimIndent(),
        ),
        WeaveStudioTemplate(
            id = "studio_binary_search",
            title = "Binary Search Explainer",
            subtitle = "3-beat Magic Move algorithm animation with auto-camera",
            category = "Visual Explainer",
            icon = "school",
            defaultWidgetStyle = WidgetStyle.EDITORIAL,
            source = """
                @weave 1 id: studio_binary_search title: "Binary Search Explainer" icon: school widgetStyle: editorial
                root = Card(gap: s) [
                  Title("Binary Search", subtitle: "Target: 23 in O(log n)"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Binary search Magic Move", playing: true, controls: true) [
                    beat("Start with the sorted array [4, 11, 16, 23, 31]", dur: 2s) [
                      box(6, 22, 16, 16, id: "n0", label: "4", tone: neutral),
                      box(24, 22, 16, 16, id: "n1", label: "11", tone: neutral),
                      box(42, 22, 16, 16, id: "n2", label: "16", tone: primary),
                      box(60, 22, 16, 16, id: "n3", label: "23", tone: neutral),
                      box(78, 22, 16, 16, id: "n4", label: "31", tone: neutral),
                      pointer(to: "n2", label: "mid = 16", side: top, tone: primary),
                      bracket(from: "n0", to: "n4", label: "search range", side: bottom, tone: secondary)
                    ],
                    beat("23 > 16 — discard left half and zoom into right", dur: 2s) [
                      box(6, 22, 16, 16, id: "n0", label: "4", tone: neutral, opacity: 0.25),
                      box(24, 22, 16, 16, id: "n1", label: "11", tone: neutral, opacity: 0.25),
                      box(42, 22, 16, 16, id: "n2", label: "16", tone: neutral, opacity: 0.25),
                      box(60, 22, 16, 16, id: "n3", label: "23", tone: primary),
                      box(78, 22, 16, 16, id: "n4", label: "31", tone: neutral),
                      bracket(from: "n3", to: "n4", label: "right half", side: bottom, tone: primary),
                      camera(focus: ["n3", "n4"], pad: 12)
                    ],
                    beat("Exact match at index 3 in just 2 steps!", dur: 2s) [
                      box(6, 22, 16, 16, id: "n0", label: "4", tone: neutral, opacity: 0.2),
                      box(24, 22, 16, 16, id: "n1", label: "11", tone: neutral, opacity: 0.2),
                      box(42, 22, 16, 16, id: "n2", label: "16", tone: neutral, opacity: 0.2),
                      box(60, 22, 16, 16, id: "n3", label: "23", tone: positive),
                      box(78, 22, 16, 16, id: "n4", label: "31", tone: neutral, opacity: 0.2),
                      spotlight(target: "n3", pad: 3, tone: positive, pulse: true),
                      camera(focus: ["n3"], pad: 16)
                    ]
                  ]
                ]
            """.trimIndent(),
        ),
        WeaveStudioTemplate(
            id = "studio_particle_vortex",
            title = "Particle Vortex Field",
            subtitle = "Steer 120fps swirling, attracting & repelling particles by touch",
            category = "Touch Motion",
            icon = "auto_awesome",
            defaultWidgetStyle = WidgetStyle.DOT,
            source = """
                @weave 1 id: studio_particle_vortex title: "Particle Vortex Field" icon: auto_awesome widgetStyle: dot
                ${'$'}mode = "swirl"
                root = Card(gap: s) [
                  Title("Touch Particle Field", subtitle: "Hold & drag anywhere on the stage"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Touch particle vortex", playing: true) [
                    particles(50, 30, rate: 38, spread: 360, speed: 22, gravity: 0, life: 1.6, tone: primary, r: 1.6),
                    field(x: 50, y: 30, mode: ${'$'}mode, strength: 68, radius: 42, touch: true)
                  ],
                  Segmented(${'$'}mode, options: ["swirl", "attract", "repel"])
                ]
            """.trimIndent(),
        ),
        WeaveStudioTemplate(
            id = "studio_ai_translator",
            title = "Pocket AI Translator",
            subtitle = "Self-contained Cloud + On-Device LiteRT translator with voice & TTS",
            category = "AI Mini-App",
            icon = "translate",
            defaultWidgetStyle = WidgetStyle.GLASS,
            source = """
                @weave 1 id: studio_ai_translator title: "Pocket AI Translator" icon: translate widgetStyle: glass
                ${'$'}phrase = ""
                ${'$'}lang = "Japanese"
                ${'$'}engine = "auto"
                ${'$'}res = {value: "", text: "", loading: false, error: null}
                root = Card(gap: s) [
                  Title("Pocket Translator", subtitle: "Runs inside this card — Cloud or On-device"),
                  Segmented(${'$'}lang, options: ["Japanese", "Spanish", "French", "Hindi"]),
                  TextField(${'$'}phrase, label: "Phrase to translate", placeholder: "Type anything…"),
                  Row(gap: s) [
                    VoiceInput(${'$'}phrase, label: "Speak"),
                    Button("Translate", tone: primary, onTap: !ai("Translate cleanly into {${'$'}lang} with brief pronunciation: {${'$'}phrase}", into: ${'$'}res, stream: true, engine: ${'$'}engine))
                  ],
                  when(${'$'}res.loading, Text("Translating…", tone: muted)),
                  when(${'$'}res.error != null, Card(gap: xs) [
                    Text("Translation unavailable", tone: error),
                    Text(${'$'}res.error, tone: error),
                    Text("Tip: choose a Cloud or Local model in Settings → Echo UI.", tone: muted)
                  ]),
                  when(${'$'}res.text != "", Card(gap: xs) [
                    Text(${'$'}res.text),
                    Row(gap: s) [
                      Button("Speak", onTap: !speak(${'$'}res.text)),
                      Button("Copy", onTap: !copy(${'$'}res.text))
                    ]
                  ])
                ]
                widget = Column [
                  Title("Translate → {${'$'}lang}"),
                  TextField(${'$'}phrase, label: "Translate", placeholder: "Tap to speak or type…", onSubmit: !ai("Translate cleanly into {${'$'}lang} with brief pronunciation: {${'$'}phrase}", into: ${'$'}res, stream: true, engine: ${'$'}engine)),
                  when(${'$'}res.error != null, Text(${'$'}res.error, tone: error, maxLines: 2)),
                  when(${'$'}res.text != "", Text(${'$'}res.text, maxLines: 2))
                ]
            """.trimIndent(),
        ),
        WeaveStudioTemplate(
            id = "studio_oled_habits",
            title = "OLED Hydration & Habits",
            subtitle = "Responsive 2×2 / 4×2 / 4×4 Bento widget with Gauge & Heatcal",
            category = "Modern Widget",
            icon = "water_drop",
            defaultWidgetStyle = WidgetStyle.OLED,
            source = """
                @weave 1 id: studio_oled_habits title: "Hydration & Habits" icon: water_drop widgetStyle: oled
                ${'$'}cups = 5
                ${'$'}goal = 8
                ${'$'}stretch = true
                history = [{date: today(), value: ${'$'}cups}, {date: today() - 1d, value: 8}, {date: today() - 2d, value: 6}, {date: today() - 3d, value: 7}, {date: today() - 5d, value: 8}]
                root = Card(gap: s) [
                  Title("Daily Hydration", subtitle: "Pin in OLED Bento or Dot Matrix style"),
                  Row(gap: m) [
                    Metric("Today", ${'$'}cups, suffix: "/{${'$'}goal}", tone: primary),
                    Gauge(${'$'}cups, min: 0, max: ${'$'}goal, label: "Goal")
                  ],
                  Stepper(${'$'}cups, min: 0, max: 16, step: 1, label: "Cups"),
                  Check(${'$'}stretch, label: "Morning mobility"),
                  Heatcal(history, tone: positive)
                ]
                widget = Column [
                  device.widgetSize == "small"
                    ? Row [
                        Gauge(${'$'}cups, min: 0, max: ${'$'}goal, label: "Cups"),
                        Stepper(${'$'}cups, min: 0, max: 16, step: 1, label: "")
                      ]
                    : Column [
                        Row [
                          Metric("Hydration", ${'$'}cups, suffix: "/{${'$'}goal}", tone: primary),
                          Gauge(${'$'}cups, min: 0, max: ${'$'}goal, label: "Goal")
                        ],
                        Stepper(${'$'}cups, min: 0, max: 16, step: 1, label: "Cups"),
                        Check(${'$'}stretch, label: "Morning mobility"),
                        Heatcal(history, tone: positive)
                      ]
                ]
            """.trimIndent(),
        ),
    )
}
