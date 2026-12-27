package com.echoflow.weave.eval

/** One golden motion showcase + eval task verifying mobile-first Weave motion quality. */
data class MotionShowcase(
    val task: EvalTask,
    val referenceSource: String,
)

/**
 * 8 golden motion showcase & eval tasks spanning continuous loops, finger-interactive handles,
 * 2D rigid-body/spring physics, touch-reactive particle fields, animated math plots, and Magic Move
 * beat explainers — all sized and linted for 360dp & 412dp mobile portrait screens.
 */
object MotionTasks {

    val showcases: List<MotionShowcase> = listOf(
        MotionShowcase(
            task = EvalTask(
                id = "motion_unit_circle",
                category = "motion",
                tier = 4,
                prompt = "Visualize the unit circle and its sine wave so I can drag the angle with my finger.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 0, requireAdvanced = true, requiredMarks = setOf("handle", "plot"), requireHandleBinding = true),
                    Check.Text("angle|sin|cos"),
                ),
            ),
            referenceSource = """
                @weave 1 id: unit_circle title: "Unit circle & sine"
                ${'$'}deg = 30
                rad = ${'$'}deg * 3.14159 / 180
                px = 26 + cos(rad) * 16
                py = 30 - sin(rad) * 16
                root = Card(gap: s) [
                  Title("Unit circle", subtitle: "Drag the dot around the circle"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Interactive unit circle", playing: true) [
                    axes(x: [48, 94], y: [10, 50], origin: [48, 30], grid: true, xLabel: "θ", yLabel: "sin"),
                    circle(26, 30, 16, stroke: outline, width: 1.5),
                    line(26, 30, px, py, stroke: primary, width: 2),
                    line(px, py, 48, py, stroke: tertiary, dashed: true, width: 1.5),
                    plot(fn: x => 30 - sin((x - 48) * 0.14) * 16, domain: [48, 94], samples: 40, stroke: primary, width: 2),
                    handle("theta", value: ${'$'}deg, x: px, y: py, constraint: orbit, bounds: [26, 30, 16], snap: 15, autoSpin: 36, tone: primary, label: "{round(${'$'}deg)}°")
                  ],
                  Row(gap: m) [
                    Metric("Angle", ${'$'}deg, suffix: "°", format: int),
                    Metric("sin(θ)", sin(rad), format: "dec(2)", tone: primary),
                    Metric("cos(θ)", cos(rad), format: "dec(2)", tone: secondary)
                  ]
                ]
            """.trimIndent(),
        ),
        MotionShowcase(
            task = EvalTask(
                id = "motion_binary_search",
                category = "motion",
                tier = 4,
                prompt = "Animate how binary search finds 23 in a sorted array step by step.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 3, requireAdvanced = true, requiredMarks = setOf("box")),
                ),
            ),
            referenceSource = """
                @weave 1 id: bin_search title: "Binary search"
                root = Card(gap: s) [
                  Title("Binary search", subtitle: "Target: 23"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Binary search explainer", playing: true, controls: true) [
                    beat("Start with the full sorted array [4, 11, 16, 23, 31]", dur: 2s) [
                      box(6, 22, 16, 16, id: "n0", label: "4", tone: neutral),
                      box(24, 22, 16, 16, id: "n1", label: "11", tone: neutral),
                      box(42, 22, 16, 16, id: "n2", label: "16", tone: primary),
                      box(60, 22, 16, 16, id: "n3", label: "23", tone: neutral),
                      box(78, 22, 16, 16, id: "n4", label: "31", tone: neutral),
                      pointer(to: "n2", label: "mid = 16", side: top, tone: primary),
                      bracket(from: "n0", to: "n4", label: "search range", side: bottom, tone: secondary)
                    ],
                    beat("23 > 16, so discard the left half and focus right", dur: 2s) [
                      box(6, 22, 16, 16, id: "n0", label: "4", tone: neutral, opacity: 0.25),
                      box(24, 22, 16, 16, id: "n1", label: "11", tone: neutral, opacity: 0.25),
                      box(42, 22, 16, 16, id: "n2", label: "16", tone: neutral, opacity: 0.25),
                      box(60, 22, 16, 16, id: "n3", label: "23", tone: primary),
                      box(78, 22, 16, 16, id: "n4", label: "31", tone: neutral),
                      bracket(from: "n3", to: "n4", label: "right half", side: bottom, tone: primary),
                      camera(focus: ["n3", "n4"], pad: 12)
                    ],
                    beat("Check mid = 23 — exact match in O(log n)!", dur: 2s) [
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
        MotionShowcase(
            task = EvalTask(
                id = "motion_spring_mass",
                category = "motion",
                tier = 4,
                prompt = "Create an interactive spring-mass oscillator where I can grab and fling the mass.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 0, requireAdvanced = true, requiredMarks = setOf("body", "springLink"), requirePhysics = true),
                ),
            ),
            referenceSource = """
                @weave 1 id: spring_mass title: "Spring-mass oscillator"
                ${'$'}k = 140
                root = Card(gap: s) [
                  Title("Spring-mass physics", subtitle: "Grab & fling the bob"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Interactive spring mass", physics: true, gravity: 75) [
                    body(id: "anchor", x: 50, y: 8, r: 3, fixed: true, fill: muted),
                    body(id: "bob", x: 64, y: 36, r: 6, mass: 1.2, bounce: 0.85, fill: primary, label: "m", trail: 18),
                    springLink(from: "anchor", to: "bob", rest: 22, stiffness: ${'$'}k, damping: 6, stroke: secondary)
                  ],
                  Slider(${'$'}k, min: 40, max: 280, step: 10, label: "Stiffness k")
                ]
            """.trimIndent(),
        ),
        MotionShowcase(
            task = EvalTask(
                id = "motion_snells_law",
                category = "motion",
                tier = 4,
                prompt = "Build an interactive Snell's Law light refraction visualizer with a draggable ray.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 0, requireAdvanced = true, requiredMarks = setOf("handle", "arrow"), requireHandleBinding = true),
                    Check.Text("glass|air|refract"),
                ),
            ),
            referenceSource = """
                @weave 1 id: snell_lab title: "Snell's Law refraction"
                ${'$'}pos = 0.35
                ${'$'}n2 = 1.5
                sx = 12 + ${'$'}pos * 34
                dx = 50 - sx
                incRad = clamp(dx / 38, 0.05, 0.95)
                refSin = clamp(incRad / ${'$'}n2, 0.02, 0.95)
                ex = 50 + refSin * 36
                root = Card(gap: s) [
                  Title("Snell's Law", subtitle: "Drag the beam source across air & glass"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Refraction ray diagram", playing: true) [
                    rect(0, 30, 100, 30, fill: secondaryContainer, opacity: 0.35),
                    line(0, 30, 100, 30, stroke: outline, width: 1.5),
                    line(50, 4, 50, 56, stroke: muted, dashed: true, width: 1),
                    label(86, 10, "Air (n=1.0)", style: labelSmall, tone: muted),
                    label(86, 52, "Glass (n={${'$'}n2})", style: labelSmall, tone: secondary),
                    arrow(sx, 8, 50, 30, stroke: warning, width: 2.5),
                    arrow(50, 30, ex, 54, stroke: primary, width: 2.5),
                    handle("src", value: ${'$'}pos, x: sx, y: 8, constraint: line, bounds: [12, 8, 46, 8], tone: warning, label: "Beam")
                  ],
                  Slider(${'$'}n2, min: 1.0, max: 2.4, step: 0.05, label: "Refractive index n2")
                ]
            """.trimIndent(),
        ),
        MotionShowcase(
            task = EvalTask(
                id = "motion_tcp_handshake",
                category = "motion",
                tier = 4,
                prompt = "Explain the TCP 3-way handshake with animated packet flows.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 3, requireAdvanced = true, requiredMarks = setOf("box", "connect")),
                ),
            ),
            referenceSource = """
                @weave 1 id: tcp_flow title: "TCP 3-way handshake"
                root = Card(gap: s) [
                  Title("TCP 3-way handshake", subtitle: "SYN → SYN-ACK → ACK"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "TCP handshake animation", playing: true, controls: true) [
                    beat("1. Client initiates connection by sending SYN", dur: 2s) [
                      box(8, 20, 26, 18, id: "client", label: "Client", sublabel: "SYN_SENT", tone: primary),
                      box(66, 20, 26, 18, id: "server", label: "Server", sublabel: "LISTEN", tone: neutral),
                      connect(from: "client", to: "server", curve: -8, flow: true, stroke: primary, label: "SYN"),
                      spotlight(target: "client", pad: 2, tone: primary)
                    ],
                    beat("2. Server acknowledges and replies with SYN-ACK", dur: 2s) [
                      box(8, 20, 26, 18, id: "client", label: "Client", sublabel: "SYN_SENT", tone: neutral),
                      box(66, 20, 26, 18, id: "server", label: "Server", sublabel: "SYN_RCVD", tone: secondary),
                      connect(from: "server", to: "client", curve: -8, flow: true, stroke: secondary, label: "SYN-ACK"),
                      spotlight(target: "server", pad: 2, tone: secondary)
                    ],
                    beat("3. Client sends ACK — full-duplex session established!", dur: 2s) [
                      box(8, 20, 26, 18, id: "client", label: "Client", sublabel: "CONNECTED", tone: positive),
                      box(66, 20, 26, 18, id: "server", label: "Server", sublabel: "CONNECTED", tone: positive),
                      connect(from: "client", to: "server", curve: 0, flow: true, stroke: positive, label: "ACK")
                    ]
                  ]
                ]
            """.trimIndent(),
        ),
        MotionShowcase(
            task = EvalTask(
                id = "motion_particle_swirl",
                category = "motion",
                tier = 4,
                prompt = "Make a touch-reactive swirling particle vortex I can steer with my finger.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 0, requireAdvanced = true, requiredMarks = setOf("particles", "field")),
                ),
            ),
            referenceSource = """
                @weave 1 id: swirl_field title: "Particle vortex"
                ${'$'}mode = "swirl"
                root = Card(gap: s) [
                  Title("Touch particle field", subtitle: "Hold & drag anywhere on the canvas"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Touch-reactive particle vortex", playing: true) [
                    particles(50, 30, rate: 36, spread: 360, speed: 22, gravity: 0, life: 1.6, tone: primary, r: 1.6),
                    field(x: 50, y: 30, mode: ${'$'}mode, strength: 65, radius: 42, touch: true)
                  ],
                  Segmented(${'$'}mode, options: ["swirl", "attract", "repel"])
                ]
            """.trimIndent(),
        ),
        MotionShowcase(
            task = EvalTask(
                id = "motion_bouncing_sandbox",
                category = "motion",
                tier = 4,
                prompt = "Build a 2D elastic bouncing balls sandbox with adjustable gravity.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 0, requireAdvanced = true, requiredMarks = setOf("body"), requirePhysics = true),
                ),
            ),
            referenceSource = """
                @weave 1 id: bounce_box title: "Elastic physics sandbox"
                ${'$'}g = 90
                root = Card(gap: s) [
                  Title("Physics sandbox", subtitle: "Grab & fling any sphere"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Bouncing physics sandbox", physics: true, gravity: ${'$'}g) [
                    body(id: "b1", x: 24, y: 18, r: 6, vx: 22, vy: 0, mass: 1.0, bounce: 0.9, fill: primary, label: "1", trail: 12),
                    body(id: "b2", x: 52, y: 14, r: 7, vx: -16, vy: 5, mass: 1.4, bounce: 0.88, fill: secondary, label: "2", trail: 12),
                    body(id: "b3", x: 76, y: 22, r: 5, vx: -28, vy: -8, mass: 0.8, bounce: 0.92, fill: tertiary, label: "3", trail: 12)
                  ],
                  Slider(${'$'}g, min: 0, max: 180, step: 10, label: "Gravity")
                ]
            """.trimIndent(),
        ),
        MotionShowcase(
            task = EvalTask(
                id = "motion_compound_growth",
                category = "motion",
                tier = 4,
                prompt = "Show an animated compound growth curve comparing linear vs exponential growth.",
                checks = listOf(
                    Check.Has(setOf("Canvas")),
                    Check.MotionValid(minBeats = 2, requireAdvanced = true, requiredMarks = setOf("axes", "plot")),
                ),
            ),
            referenceSource = """
                @weave 1 id: growth_curve title: "Compound growth"
                ${'$'}rate = 0.12
                root = Card(gap: s) [
                  Title("Compound vs linear", subtitle: "Adjust annual return rate"),
                  Canvas(view: [0, 0, 100, 60], h: l, label: "Compound growth curve", playing: true, controls: true) [
                    beat("Linear savings grows at a steady flat slope", dur: 2s) [
                      axes(x: [10, 92], y: [8, 52], origin: [10, 52], grid: true, xLabel: "Years", yLabel: "Value"),
                      plot(fn: x => 52 - (x - 10) * 0.28, domain: [10, 92], samples: 32, stroke: muted, width: 2, id: "lin")
                    ],
                    beat("Compounding accelerates exponentially over time", dur: 2s) [
                      axes(x: [10, 92], y: [8, 52], origin: [10, 52], grid: true, xLabel: "Years", yLabel: "Value"),
                      plot(fn: x => 52 - (x - 10) * 0.28, domain: [10, 92], samples: 32, stroke: muted, width: 2, id: "lin"),
                      plot(fn: x => clamp(52 - pow(1 + ${'$'}rate, (x - 10) * 0.28) * 3.5, 10, 52), domain: [10, 92], samples: 40, stroke: primary, fill: primary, width: 2.5, id: "exp")
                    ]
                  ],
                  Slider(${'$'}rate, min: 0.04, max: 0.20, step: 0.01, label: "Annual rate", format: percent)
                ]
            """.trimIndent(),
        ),
    )

    val all: List<EvalTask> = showcases.map { it.task }
}
