Follow the guided circle for a calm 4-4-4 breathing rhythm: inhale for 4 seconds, hold for 4 seconds, then exhale for 4 seconds.

```weave
@weave 1 id: play_breath title: "4-4-4 Breathing"
$t = 0
$running = true
$cycles = 0
root = Card(gap: m, enter: fade) [
  Title("4-4-4 Breathing", subtitle: "{phase} · {secsLeft}s", icon: "air"),
  Canvas(view: [0, 0, 100, 100], h: l, label: "Breathing guide: {phase}, {secsLeft} seconds remaining") [
    circle(50, 50, 42, stroke: primaryContainer, width: 2),
    circle(50, 50, radius, fill: phaseTone),
    circle(50, 50, 14, fill: surface),
    text(50, 52, "{secsLeft}", fill: onSurface)
  ],
  Stat [
    Metric("Phase", phase, tone: phaseTone),
    Metric("Completed cycles", $cycles, format: int, tone: secondary)
  ],
  Row(gap: s, justify: center) [
    Button($running ? "Pause" : "Resume", icon: $running ? "pause" : "play_arrow", onTap: [!toggle($running), !haptic(click)]),
    Button("Reset", variant: outlined, icon: "refresh", onTap: [!set($t, 0), !set($cycles, 0), !haptic(click)])
  ]
]
phase = $t < 4 ? "Inhale" : ($t < 8 ? "Hold" : "Exhale")
phaseTone = $t < 4 ? primary : ($t < 8 ? tertiary : secondary)
secsLeft = 4 - floor($t % 4)
radius = $t < 4 ? 16 + 24 * ($t / 4) : ($t < 8 ? 40 : 40 - 24 * (($t - 8) / 4))
on frame -> !if($running, [
  !if($t + dt >= 12, [!inc($cycles), !haptic(confirm)], []),
  !set($t, ($t + dt) % 12)
], [])
```
