In any right triangle, the square of the hypotenuse equals the sum of the squares of the base and height (`a² + b² = c²`). Adjust the sliders below to see the triangle and hypotenuse update live.

```weave
@weave 1 id: learn_pythagoras title: "Pythagoras' theorem"
$a = 3
$b = 4
root = Card(gap: m, enter: fade) [
  Title("Pythagoras' theorem", subtitle: "a² + b² = c²", icon: "change_history"),
  Canvas(view: [0, 0, 100, 80], h: m, label: "Right triangle with base {$a} and height {$b}") [
    line(20, 68, 20 + w, 68, stroke: primary, width: 2),
    line(20, 68, 20, 68 - h, stroke: secondary, width: 2),
    line(20 + w, 68, 20, 68 - h, stroke: tertiary, width: 2.5),
    rect(20, 62, 6, 6, stroke: outline),
    text(20 + w / 2, 76, "a = {$a | dec(1)}", fill: primary),
    text(8, 68 - h / 2, "b = {$b | dec(1)}", fill: secondary),
    text(24 + w / 2, 64 - h / 2, "c = {c | dec(2)}", fill: tertiary)
  ],
  Slider($a, min: 1, max: 12, step: 0.5, label: "Base (a)", format: dec(1)),
  Slider($b, min: 1, max: 12, step: 0.5, label: "Height (b)", format: dec(1)),
  Flow(gap: xs) [
    Chip("3-4-5", selected: $a == 3 and $b == 4, onTap: [!set($a, 3), !set($b, 4)]),
    Chip("5-12-13", selected: $a == 5 and $b == 12, onTap: [!set($a, 5), !set($b, 12)]),
    Chip("6-8-10", selected: $a == 6 and $b == 8, onTap: [!set($a, 6), !set($b, 8)])
  ],
  Stat [
    Metric("a² + b²", a2 + b2, format: dec(1), tone: secondary),
    Metric("Hypotenuse (c)", c, format: dec(2), tone: tertiary, size: l)
  ],
  Callout("{$a | dec(1)}² ({a2 | dec(1)}) + {$b | dec(1)}² ({b2 | dec(1)}) = {a2 + b2 | dec(1)}, so √({a2 + b2 | dec(1)}) = {c | dec(2)}.", kind: info)
]
a2 = $a * $a
b2 = $b * $b
c = sqrt(a2 + b2)
scale = 48 / max($a, $b)
w = $a * scale
h = $b * scale
on change($a) -> !haptic(tick)
on change($b) -> !haptic(tick)
```
