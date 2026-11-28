Here is a tactile tally counter with haptic feedback on every tap, undo support, and quick reset.

```weave
@weave 1 id: play_counter title: "Tally counter"
$count = 0
$step = 1
root = Card(gap: m, enter: fade) [
  Title("Tally counter", icon: "exposure_plus_1"),
  Surface(tone: primary, emphasis: low, pad: xl, shape: l) [
    Column(align: center, gap: xs) [
      Metric("Current count", $count, format: int, tone: primary, size: l)
    ]
  ],
  Segmented($step, options: [1, 5, 10], prefix: "+"),
  Row(gap: s) [
    Button("-{$step}", variant: tonal, icon: "remove", w: 1/3, onTap: [!dec($count, by: $step), !haptic(tick)]),
    Button("+{$step}", variant: filled, icon: "add", w: 2/3, size: l, onTap: [!inc($count, by: $step), !haptic(click)])
  ],
  Row(gap: s) [
    Button("Undo", variant: outlined, icon: "undo", w: 1/2, onTap: [!undo, !haptic(tick)]),
    Button("Reset", variant: text, icon: "refresh", w: 1/2, tone: error, onTap: [!set($count, 0), !haptic(heavy)])
  ]
]
```
