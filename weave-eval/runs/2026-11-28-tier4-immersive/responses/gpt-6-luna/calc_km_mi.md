Move the slider to convert kilometres to miles.
```weave
@weave 1 id: kmmi title: "Kilometres to miles"
$km = 100
root = Card(gap: m) [
  Slider($km, min: 0, max: 1000, step: 1, label: "Kilometres", suffix: " km"),
  Metric("Miles", convert($km, "km", "mi"), format: dec(2), suffix: " mi", size: l)
]
```
