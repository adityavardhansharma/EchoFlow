Change the pendulum length and watch its swing. A longer pendulum swings more slowly.

```weave
@weave 1 id: pendulum title: "Pendulum"
$length = 1
$angle = 0
root = Column(gap: m) [
  Slider($length, min: 0.5, max: 3, step: 0.1, label: "Length", suffix: " m"),
  Canvas(view: [0, 0, 100, 80], h: l, label: "Pendulum swing") [line(50, 8, 50 + 30 * sin($angle), 8 + 30 * cos($angle), tone: primary, width: l), circle(50 + 30 * sin($angle), 8 + 30 * cos($angle), 5, fill: tertiary)],
  Text("Length: {$length} m · Approximate period: {2 * 3.14 * sqrt($length / 9.81) | dec(2)} s")
]
on frame -> !set($angle, 0.55 * sin(dt * 2 / sqrt($length)))
```
