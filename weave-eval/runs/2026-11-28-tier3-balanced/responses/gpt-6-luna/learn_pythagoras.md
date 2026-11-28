For a right triangle, the Pythagorean theorem says **a² + b² = c²**, where *a* and *b* are the legs and *c* is the hypotenuse, opposite the right angle. So *c = √(a² + b²)*. Adjust the legs below to see how the hypotenuse changes.

```weave
@weave 1 id: pythagoras title: "Right triangle"
$a = 3
$b = 4
root = Column(gap: m) [
  Title("Pythagoras’ theorem", subtitle: "c = √(a² + b²)"),
  Slider($a, min: 1, max: 20, step: 1, label: "Base", showValue: true),
  Slider($b, min: 1, max: 20, step: 1, label: "Height", showValue: true),
  Metric("Hypotenuse", sqrt($a * $a + $b * $b), format: num(2), tone: primary),
  Text("The hypotenuse is always the longest side and lies opposite the 90° angle.")
]
```
