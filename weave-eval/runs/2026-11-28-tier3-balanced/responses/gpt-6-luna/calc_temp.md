Adjust the Celsius temperature to see its Fahrenheit equivalent.

```weave
@weave 1 id: temp_convert title: "Celsius to Fahrenheit"
$celsius = 20
root = Card(gap: m) [
  Title("Temperature converter"),
  Slider($celsius, min: -50, max: 100, step: 1, label: "Celsius", suffix: "°C"),
  Stat [Metric("Fahrenheit", $celsius * 9 / 5 + 32, format: num(1), tone: primary)]
]
```
