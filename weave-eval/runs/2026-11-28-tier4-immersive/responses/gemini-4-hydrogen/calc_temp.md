Here is a Celsius to Fahrenheit converter—move the slider or pick a reference temperature to convert right away.

```weave
@weave 1 id: temp_calc title: "Celsius to Fahrenheit"
$c = 25
root = Card(gap: m, enter: fade) [
  Title("Temperature converter", icon: "thermostat"),
  Slider($c, min: -40, max: 120, step: 0.5, label: "Celsius", suffix: " °C", format: dec(1)),
  Flow(gap: xs) [
    Chip("Freezing (0°C)", selected: $c == 0, onTap: !set($c, 0)),
    Chip("Room (22°C)", selected: $c == 22, onTap: !set($c, 22)),
    Chip("Body (37°C)", selected: $c == 37, onTap: !set($c, 37)),
    Chip("Boiling (100°C)", selected: $c == 100, onTap: !set($c, 100))
  ],
  Stat [
    Metric("Fahrenheit", fahrenheit, format: dec(1), suffix: " °F", tone: primary, size: l),
    Metric("Kelvin", kelvin, format: dec(1), suffix: " K", tone: muted)
  ],
  Gauge($c, min: -40, max: 120, label: "Celsius scale", format: dec(1))
]
fahrenheit = $c * 9 / 5 + 32
kelvin = $c + 273.15
on change($c) -> !haptic(tick)
```
