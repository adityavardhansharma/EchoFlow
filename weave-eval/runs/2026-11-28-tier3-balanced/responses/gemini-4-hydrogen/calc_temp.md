Here is a Celsius to Fahrenheit converter with a temperature slider.

```weave
@weave 1 id: temp_calc title: "Temperature Converter"
$celsius = 25
root = Card(gap: m) [
  Title("Celsius to Fahrenheit", subtitle: "°F = (°C × 9/5) + 32", icon: "thermostat"),
  Slider($celsius, min: -40, max: 120, step: 1, label: "Temperature (°C)", suffix: " °C"),
  Stat [
    Metric("Celsius", $celsius, format: dec(1), suffix: " °C", tone: neutral),
    Metric("Fahrenheit", fahrenheit, format: dec(1), suffix: " °F", tone: primary),
    Metric("Kelvin", kelvin, format: dec(1), suffix: " K", tone: secondary)
  ],
  Chips($celsius, options: [0, 22, 37, 100], labels: ["Freezing (0°)", "Room (22°)", "Body (37°)", "Boiling (100°)"], scroll: true)
]
fahrenheit = $celsius * 9 / 5 + 32
kelvin = $celsius + 273.15
on change($celsius) -> !haptic(tick)
```
