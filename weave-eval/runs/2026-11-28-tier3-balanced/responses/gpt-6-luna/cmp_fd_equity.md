Adjust the investment period to compare the projected values at the stated annual rates.

```weave
@weave 1 id: fd_equity_compare title: "FD vs equity"
$years = 10
root = Card(gap: m) [
  Title("FD vs equity", subtitle: "₹1,00,000 invested, compounded yearly"),
  Slider($years, min: 1, max: 30, step: 1, label: "Investment period", suffix: " years"),
  Stat [
    Metric("Fixed deposit · 7%", compound(100000, 0.07, $years), format: inr, tone: secondary),
    Metric("Equity · 12%", compound(100000, 0.12, $years), format: inr, tone: primary)
  ]
]
```
