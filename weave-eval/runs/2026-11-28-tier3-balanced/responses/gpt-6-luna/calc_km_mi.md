Move the slider to convert kilometres to miles.

```weave
@weave 1 id: km_mi title: "Kilometres to miles"
$km = 10
root = Card(gap: m) [
  Title("Distance converter"),
  Slider($km, min: 0, max: 1000, step: 1, label: "Kilometres", suffix: "km"),
  Stat [Metric("Miles", convert($km, "km", "mi"), format: num(2), tone: primary)]
]
```
