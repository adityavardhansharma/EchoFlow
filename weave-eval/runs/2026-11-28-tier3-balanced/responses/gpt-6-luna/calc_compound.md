Adjust the investment period to see the projected value.

```weave
@weave 1 id: compound_calc title: "Compound interest"
$years = 10
root = Card(gap: m) [
  Title("Compound interest", subtitle: "₹1,00,000 at 7% a year, compounded yearly"),
  Slider($years, min: 1, max: 30, step: 1, label: "Investment period", suffix: " years"),
  Stat [
    Metric("Projected value", compound(100000, 0.07, $years), format: inr, tone: primary),
    Metric("Interest earned", compound(100000, 0.07, $years) - 100000, format: inr, tone: tertiary)
  ]
]
```
