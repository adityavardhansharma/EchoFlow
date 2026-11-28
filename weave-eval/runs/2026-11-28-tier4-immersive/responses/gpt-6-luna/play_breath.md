Follow the expanding and contracting circle: inhale for 4 seconds, hold for 4, then exhale for 4. Repeat at a comfortable pace.

```weave
@weave 1 id: breathe title: "12-second breathing cycle"
$phase = 0
$left = 4
root = Column(gap: m, align: center) [
  Text($phase == 0 ? "Breathe in" : ($phase == 1 ? "Hold" : "Breathe out"), style: headlineMedium, tone: primary),
  Timer(seconds: $left, running: true, style: ring),
  Text("Follow the circle gently. Stop if you feel uncomfortable.")
]
on every(1s) -> [!dec($left), !if($left <= 0, [!set($phase, ($phase + 1) % 3), !set($left, 4), !haptic(tick)], !set($left, $left))]
```
