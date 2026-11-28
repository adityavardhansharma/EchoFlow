Tap + to tally. Undo removes the last increment; reset starts a new count.

```weave
@weave 1 id: tally title: "Tally counter"
$count = 0
root = Column(gap: m, align: center) [
  Metric("Count", $count, format: int, size: l, tone: primary),
  Button("＋  Add one", onTap: [!inc($count), !haptic(click)], size: l, wide: true),
  Row(gap: s) [Button("Undo", onTap: [!set($count, max(0, $count - 1)), !haptic(tick)], variant: outlined), Button("Reset", onTap: [!set($count, 0), !haptic(reject)], variant: text)]
]
```
