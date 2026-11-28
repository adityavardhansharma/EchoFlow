Here is your ₹10,00,000 portfolio allocation shown as a chart and a table with the rupee amount in each asset class.

```weave
@weave 1 id: data_portfolio title: "Portfolio Allocation"
$total = 1000000
root = Card(gap: m) [
  Title("Portfolio Allocation", subtitle: "Total value: {$total | inr}", icon: "pie_chart"),
  Slider($total, min: 100000, max: 5000000, step: 50000, label: "Portfolio value", format: inrCompact),
  DonutChart(rows, value: "amount_inr", label: "asset", h: m),
  Table(rows, sort: true)
]
alloc = [
  {asset: "Equity", pct: 60},
  {asset: "Debt", pct: 25},
  {asset: "Gold", pct: 10},
  {asset: "Cash", pct: 5}
]
rows = map(alloc, a => {asset: a.asset, allocation_pct: a.pct, amount_inr: round($total * a.pct / 100, 0)})
on change($total) -> !haptic(tick)
```
