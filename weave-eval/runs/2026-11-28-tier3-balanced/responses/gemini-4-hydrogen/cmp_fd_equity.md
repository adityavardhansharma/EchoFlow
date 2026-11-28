Here is a comparison of ₹1,00,000 invested in a 7% FD versus 12% equity over time.

```weave
@weave 1 id: cmp_fd_equity title: "FD vs Equity Growth"
$principal = 100000
$years = 10
root = Card(gap: m) [
  Title("FD (7%) vs Equity (12%)", subtitle: "{$principal | inr} compounded annually", icon: "trending_up"),
  Slider($years, min: 1, max: 30, step: 1, label: "Investment horizon", suffix: " yrs"),
  Stat [
    Metric("FD (7%)", fdValue, format: inr, tone: secondary),
    Metric("Equity (12%)", eqValue, format: inr, tone: primary),
    Metric("Difference", diff, format: inr, tone: success)
  ],
  BarChart(bars, x: "option", y: "value", h: m),
  Callout("FD returns are fixed, while equity returns fluctuate year to year around a long-term average.", kind: info)
]
fdValue = $principal * pow(1.07, $years)
eqValue = $principal * pow(1.12, $years)
diff = eqValue - fdValue
bars = [
  {option: "FD (7%)", value: round(fdValue, 0)},
  {option: "Equity (12%)", value: round(eqValue, 0)}
]
on change($years) -> !haptic(tick)
```
