Set the term to estimate your fixed deposit maturity value.

```weave
@weave 1 id: fd_calc title: "Fixed deposit"
$years = 5
root = Card(gap: m) [
  Title("Fixed deposit", subtitle: "₹5,00,000 at 6.5%, compounded quarterly"),
  Slider($years, min: 1, max: 30, step: 1, label: "Term", suffix: " years"),
  Stat [Metric("Estimated maturity amount", 500000 * pow(1 + 0.065 / 4, 4 * $years), format: inr, tone: primary)]
]
```
