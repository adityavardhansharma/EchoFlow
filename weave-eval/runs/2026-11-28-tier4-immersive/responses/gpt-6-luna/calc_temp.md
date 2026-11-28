Move the slider to convert Celsius to Fahrenheit.
```weave
@weave 1 id: temp title: "Temperature converter"
$c = 20
root = Card(gap: m) [
  Slider($c, min: -40, max: 100, step: 1, label: "Celsius", suffix: " °C"),
  Metric("Fahrenheit", $c * 9 / 5 + 32, format: dec(1), suffix: " °F", size: l)
]
```
