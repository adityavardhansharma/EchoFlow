See how your investment may grow with annual compounding.
```weave
@weave 1 id: compound title: "Compound interest"
$years = 10
root = Card(gap: m) [
  Metric("Future value", 100000 * pow(1.07, $years), format: inr, size: l),
  Metric("Interest earned", 100000 * pow(1.07, $years) - 100000, format: inr),
  Slider($years, min: 1, max: 30, step: 1, label: "Years", suffix: " years"),
  Chart(range(1, $years + 1), h: m) [line(x: x, y: 100000 * pow(1.07, x), points: true)]
]
```
