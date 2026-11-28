Tap the canvas to reset the ball. Change gravity to make the bounce more or less lively.

```weave
@weave 1 id: bounce_sim title: "Gravity bounce"
$y = 10
$v = 0
$gravity = 120
root = Column(gap: m) [
  Slider($gravity, min: 20, max: 250, step: 10, label: "Gravity", suffix: " units/s²"),
  Canvas(view: [0, 0, 100, 100], h: l, label: "Bouncing ball", onTap: p => [!set($y, 10), !set($v, 0)]) [rect(0, 94, 100, 6, fill: surfaceVariant), circle(50, $y, 5, fill: primary)],
  Text("Gravity: {$gravity} units/s²")
]
on frame -> [!set($v, $y >= 89 and $v > 0 ? -$v * 0.82 : $v + $gravity * dt), !set($y, clamp($y + $v * dt, 5, 89))]
```
