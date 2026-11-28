Here is a kilometres to miles converter—slide the distance or tap a preset to convert instantly.

```weave
@weave 1 id: km_mi_calc title: "Kilometres to miles"
$km = 10
root = Card(gap: m, enter: fade) [
  Title("Kilometres to miles", icon: "straighten"),
  Slider($km, min: 0, max: 500, step: 1, label: "Kilometres", suffix: " km", format: int),
  Flow(gap: xs) [
    Chip("5 km", selected: $km == 5, onTap: !set($km, 5)),
    Chip("10 km", selected: $km == 10, onTap: !set($km, 10)),
    Chip("Half marathon", selected: $km == 21, onTap: !set($km, 21)),
    Chip("Marathon", selected: $km == 42, onTap: !set($km, 42)),
    Chip("100 km", selected: $km == 100, onTap: !set($km, 100))
  ],
  Stat [
    Metric("Kilometres", $km, format: dec(1), suffix: " km", tone: secondary),
    Metric("Miles", convert($km, "km", "mi"), format: dec(2), suffix: " mi", tone: primary, size: l)
  ]
]
on change($km) -> !haptic(tick)
```
