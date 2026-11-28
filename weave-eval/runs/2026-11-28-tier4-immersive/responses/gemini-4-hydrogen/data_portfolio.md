Here is your ₹10,00,000 portfolio allocation shown as a chart and a table with exact rupee amounts in each asset class.

```weave
@weave 1 id: portfolio_split title: "Portfolio allocation"
$total = 1000000
weights = [
  {Asset: "Equity", Pct: 60},
  {Asset: "Debt", Pct: 25},
  {Asset: "Gold", Pct: 10},
  {Asset: "Cash", Pct: 5}
]
root = Card(gap: m, enter: fade) [
  Title("Portfolio breakdown", subtitle: "Total value: {$total | inr}", icon: "pie_chart"),
  Slider($total, min: 100000, max: 5000000, step: 100000, label: "Portfolio size", format: inrCompact),
  DonutChart(rows, value: "Amount_INR", label: "Asset", h: m),
  Table(rows, sort: true)
]
rows = map(weights, w => {Asset: w.Asset, Share_pct: w.Pct, Amount_INR: round($total * w.Pct / 100, 0)})
on change($total) -> !haptic(tick)
```
