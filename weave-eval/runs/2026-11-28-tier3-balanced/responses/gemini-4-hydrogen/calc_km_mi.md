Here is a kilometres to miles converter with a slider.

```weave
@weave 1 id: km_mi_calc title: "Kilometres to Miles"
$km = 10
root = Card(gap: m) [
  Title("Kilometres to Miles", subtitle: "1 km ≈ 0.6214 miles", icon: "straighten"),
  Slider($km, min: 0, max: 500, step: 1, label: "Distance in km", suffix: " km"),
  Stat [
    Metric("Kilometres", $km, format: int, suffix: " km", tone: neutral),
    Metric("Miles", miles, format: num(2), suffix: " mi", tone: primary)
  ],
  Chips($km, options: [5, 10, 21, 42, 100], labels: ["5 km", "10 km", "Half marathon", "Marathon", "100 km"], scroll: true)
]
miles = convert($km, "km", "mi")
on change($km) -> !haptic(tick)
```
