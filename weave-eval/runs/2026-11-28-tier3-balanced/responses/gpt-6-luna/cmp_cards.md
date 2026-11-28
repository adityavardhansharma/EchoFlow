Adjust monthly spend to compare the estimated cashback from each card.

```weave
@weave 1 id: cards_compare title: "Credit card cashback"
$spend = 25000
root = Card(gap: m) [
  Title("Compare card cashback", subtitle: "Monthly rewards estimate"),
  Slider($spend, min: 0, max: 100000, step: 1000, label: "Monthly spend", format: inr),
  Stat [
    Metric("Card A · 1%", $spend * 0.01, format: inr, tone: secondary),
    Metric("Card B · 2% (₹500 cap)", min($spend * 0.02, 500), format: inr, tone: primary),
    Metric("Card C · 1.5%", $spend * 0.015, format: inr, tone: tertiary)
  ]
]
```
