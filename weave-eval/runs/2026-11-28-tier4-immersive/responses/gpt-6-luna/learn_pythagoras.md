Adjust the two legs of a right triangle and see how the hypotenuse changes. The theorem is *c² = a² + b²*.

```weave
@weave 1 id: pythagoras title: "Right triangle"
$base = 3
$height = 4
root = Column(gap: m) [
  Slider($base, min: 1, max: 20, step: 0.5, label: "Base", suffix: " units"),
  Slider($height, min: 1, max: 20, step: 0.5, label: "Height", suffix: " units"),
  Metric("Hypotenuse", sqrt($base * $base + $height * $height), format: dec(2), tone: primary),
  Text("c² = {$base * $base} + {$height * $height} = {$base * $base + $height * $height}")
]
```
