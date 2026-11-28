Here is an interactive Pythagoras' theorem explorer where you can adjust the base and height of a right triangle.

```weave
@weave 1 id: learn_pythagoras title: "Pythagoras' Theorem"
$base = 3
$height = 4
root = Card(gap: m) [
  Title("Pythagoras' Theorem", subtitle: "a² + b² = c² for any right triangle", icon: "change_history"),
  Slider($base, min: 1, max: 20, step: 0.5, label: "Base (a)"),
  Slider($height, min: 1, max: 20, step: 0.5, label: "Height (b)"),
  Stat [
    Metric("Hypotenuse (c)", hyp, format: num(2), tone: primary),
    Metric("Area (½ab)", area, format: num(2), tone: secondary),
    Metric("Perimeter", $base + $height + hyp, format: num(2), tone: neutral)
  ],
  Surface(tone: primary, emphasis: low, pad: m, shape: m) [
    Column(gap: xs) [
      Text("**Step-by-step:**", style: labelMedium, tone: primary),
      Text("a² + b² = {round($base * $base, 2)} + {round($height * $height, 2)} = **{round(sqSum, 2)}**", style: bodyMedium),
      Text("c = √{round(sqSum, 2)} = **{round(hyp, 3)}**", style: titleSmall, tone: primary)
    ]
  ],
  Row(gap: xs) [
    Button("3–4–5", variant: tonal, size: s, onTap: [!set($base, 3), !set($height, 4)]),
    Button("5–12–13", variant: tonal, size: s, onTap: [!set($base, 5), !set($height, 12)]),
    Button("8–15–17", variant: tonal, size: s, onTap: [!set($base, 8), !set($height, 15)])
  ]
]
sqSum = $base * $base + $height * $height
hyp = sqrt(sqSum)
area = ($base * $height) / 2
on change($base) -> !haptic(tick)
on change($height) -> !haptic(tick)
```
